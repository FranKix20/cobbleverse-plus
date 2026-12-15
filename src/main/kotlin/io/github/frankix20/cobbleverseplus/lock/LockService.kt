package io.github.frankix20.cobbleverseplus.lock

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant
import net.fabricmc.fabric.api.transfer.v1.storage.Storage
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Container
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.ChestType
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import java.util.UUID

/**
 * Reglas del servidor para los candados. Todo se valida aquí: el cliente solo muestra el teclado.
 *
 * Casos cubiertos:
 * - Abrir: pide código siempre; tras acertar, 1 minuto de acceso libre para ESE jugador y ESE candado.
 * - Fuerza bruta: 5 intentos fallidos → 30 s de espera (por jugador y candado) + mínimo 250 ms entre intentos.
 * - Cofres dobles: el candado se guarda en ambas mitades; si solo una lo tiene, igual protege a las dos.
 * - Pegar un cofre ajeno al lado para formar uno doble: bloqueado (mixin en ChestBlock).
 * - Romper: solo el dueño o un operador. Explosiones y Wither no lo destruyen (mixins).
 * - Tolvas, vagonetas tolva y tuberías de otros mods (API de Fabric): sin acceso al inventario.
 * - Quitar: llave + agachado, solo dueño u operador. Devuelve el candado.
 * - Paquetes falsos: se comprueba distancia, que el bloque siga siendo un cofre, el estado del candado y el formato del código.
 */
object LockService {
    private const val GRACE_MS = 60_000L
    private const val MAX_FAILS = 5
    private const val COOLDOWN_MS = 30_000L
    private const val MIN_INTERVAL_MS = 250L
    private const val MAX_DIST_SQR = 8.0 * 8.0

    private val grace = HashMap<String, Long>()
    private val fails = HashMap<String, Int>()
    private val cooldown = HashMap<String, Long>()
    private val lastAttempt = HashMap<UUID, Long>()

    private fun key(player: Player, lock: LockData) = "${player.uuid}|${lock.id}"

    fun register() {
        UseBlockCallback.EVENT.register { player, level, hand, hit ->
            val result = onUse(player, level, hand, hit.blockPos)
            // En el cliente, Fabric solo envía el clic al servidor si el resultado es SUCCESS.
            // El cliente nunca decide: cualquier caso que no sea PASS se manda al servidor, que es quien valida
            // (si el cliente tuviera un dato atrasado, el servidor nunca se enteraría del clic).
            if (level.isClientSide && result != InteractionResult.PASS) InteractionResult.SUCCESS else result
        }

        PlayerBlockBreakEvents.BEFORE.register { level, player, pos, state, _ ->
            if (state.block !is ChestBlock) return@register true
            val lock = LockManager.lockAt(level, pos) ?: return@register true
            if (LockManager.isOwnerOrAdmin(player, lock)) return@register true
            player.displayClientMessage(
                Component.translatable("cobbleverseplus.lock.cant_break", lock.ownerName).withStyle(ChatFormatting.RED), true,
            )
            fx(level, pos, 1)
            false
        }

        PlayerBlockBreakEvents.AFTER.register { level, _, pos, state, be ->
            val own = LockManager.ownLock(be) ?: return@register
            // Si la otra mitad conserva el mismo candado, el candado sigue puesto: no se devuelve.
            if (state.block is ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                val other = pos.relative(ChestBlock.getConnectedDirection(state))
                if (LockManager.ownLock(level.getBlockEntity(other))?.id == own.id) return@register
            }
            Block.popResource(level, pos, LockItems.stackFor(own.color))
        }

        ServerPlayNetworking.registerGlobalReceiver(SubmitCodePayload.TYPE) { payload, context ->
            handleSubmit(context.player(), payload)
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            val prefix = handler.player.uuid.toString() + "|"
            grace.keys.removeIf { it.startsWith(prefix) }
            fails.keys.removeIf { it.startsWith(prefix) }
            lastAttempt.remove(handler.player.uuid)
        }

        // Tuberías/conectores de otros mods que usan la API de almacenamiento de Fabric
        ItemStorage.SIDED.registerForBlockEntities({ be, direction ->
            val level = be.level
            when {
                level == null -> null
                LockManager.isLocked(level, be.blockPos) -> Storage.empty<ItemVariant>()
                else -> {
                    val state = be.blockState
                    val chest = state.block as? ChestBlock
                    val container: Container? = chest?.let { ChestBlock.getContainer(it, state, level, be.blockPos, true) }
                        ?: (be as? Container)
                    container?.let { InventoryStorage.of(it, direction) }
                }
            }
        }, BlockEntityType.CHEST, BlockEntityType.TRAPPED_CHEST)
    }

    // ---------------------------------------------------------------- Interacción

    private fun onUse(player: Player, level: Level, hand: InteractionHand, pos: BlockPos): InteractionResult {
        if (player.isSpectator) return InteractionResult.PASS
        val state = level.getBlockState(pos)
        if (state.block !is ChestBlock) return InteractionResult.PASS
        val stack = player.getItemInHand(hand)
        val item = stack.item
        val lock = LockManager.lockAt(level, pos)
        val server = player as? ServerPlayer

        return when {
            // Quitar candado: llave + agachado
            item is LockKeyItem && player.isShiftKeyDown -> {
                if (lock == null) {
                    server?.displayClientMessage(Component.translatable("cobbleverseplus.lock.no_lock").withStyle(ChatFormatting.GRAY), true)
                    return InteractionResult.SUCCESS
                }
                if (server != null) remove(server, level, pos, lock)
                InteractionResult.SUCCESS
            }
            // Poner candado
            item is LockItem -> {
                if (lock != null) {
                    if (server != null) {
                        server.displayClientMessage(Component.translatable("cobbleverseplus.lock.already").withStyle(ChatFormatting.YELLOW), true)
                        level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.8f, 1.2f)
                        fx(level, pos, 1)
                    }
                    InteractionResult.FAIL
                } else {
                    server?.let { ServerPlayNetworking.send(it, OpenLockPayload(pos, 0, item.color, it.gameProfile.name)) }
                    InteractionResult.SUCCESS
                }
            }
            lock == null -> InteractionResult.PASS
            // Agachado con un bloque en la mano: se permite colocar bloques contra el cofre
            player.isShiftKeyDown && !stack.isEmpty -> InteractionResult.PASS
            else -> {
                if (server != null) requestOpen(server, level, pos, state, lock)
                InteractionResult.SUCCESS
            }
        }
    }

    private fun requestOpen(player: ServerPlayer, level: Level, pos: BlockPos, state: BlockState, lock: LockData) {
        val k = key(player, lock)
        if ((grace[k] ?: 0L) > System.currentTimeMillis()) {
            fx(level, pos, 2)
            openChest(player, level, pos, state)
            return
        }
        ServerPlayNetworking.send(player, OpenLockPayload(pos, 1, lock.color, lock.ownerName))
    }

    private fun openChest(player: ServerPlayer, level: Level, pos: BlockPos, state: BlockState) {
        val provider = state.getMenuProvider(level, pos)
        if (provider == null) {
            // Gato sentado o bloque encima: el cofre vanilla tampoco se abriría
            player.displayClientMessage(Component.translatable("cobbleverseplus.lock.blocked").withStyle(ChatFormatting.YELLOW), true)
            return
        }
        player.openMenu(provider)
    }

    // ---------------------------------------------------------------- Código

    private fun handleSubmit(player: ServerPlayer, p: SubmitCodePayload) {
        val now = System.currentTimeMillis()
        if (now - (lastAttempt[player.uuid] ?: 0L) < MIN_INTERVAL_MS) return
        lastAttempt[player.uuid] = now

        val level = player.serverLevel()
        val pos = p.pos
        fun error(key: String) = ServerPlayNetworking.send(player, LockResultPayload(pos, 3, 0, key))

        if (!level.isLoaded(pos)) return error("cobbleverseplus.lock.err.far")
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_DIST_SQR) return error("cobbleverseplus.lock.err.far")
        val state = level.getBlockState(pos)
        if (state.block !is ChestBlock) return error("cobbleverseplus.lock.err.gone")
        if (!LockData.CODE_REGEX.matches(p.code)) return error("cobbleverseplus.lock.err.format")

        when (p.mode) {
            0 -> setLock(player, level, pos, p.code, ::error)
            1 -> tryCode(player, level, pos, state, p.code, now, ::error)
            else -> error("cobbleverseplus.lock.err.gone")
        }
    }

    private fun setLock(player: ServerPlayer, level: ServerLevel, pos: BlockPos, code: String, error: (String) -> Unit) {
        if (LockManager.lockAt(level, pos) != null) return error("cobbleverseplus.lock.already")
        val hand = when {
            player.mainHandItem.item is LockItem -> InteractionHand.MAIN_HAND
            player.offhandItem.item is LockItem -> InteractionHand.OFF_HAND
            else -> return error("cobbleverseplus.lock.err.no_item")
        }
        val stack = player.getItemInHand(hand)
        val color = (stack.item as LockItem).color
        val lock = LockData.create(player.uuid, player.gameProfile.name, color, code)

        val targets = listOfNotNull(pos, LockManager.partnerPos(level, pos))
        var applied = 0
        for (t in targets) {
            val holder = level.getBlockEntity(t) as? LockHolder ?: continue
            holder.cvpLock = lock
            sync(level, t)
            applied++
        }
        if (applied == 0) return error("cobbleverseplus.lock.err.gone")
        if (!player.abilities.instabuild) stack.shrink(1)

        grace[key(player, lock)] = System.currentTimeMillis() + GRACE_MS
        effects(level, pos, LockItems.colorOf(color))
        fx(level, pos, 0)
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1f, 0.9f)
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1.4f)
        ServerPlayNetworking.send(player, LockResultPayload(pos, 0, 0, "cobbleverseplus.lock.set_ok"))
    }

    private fun tryCode(
        player: ServerPlayer, level: ServerLevel, pos: BlockPos, state: BlockState, code: String, now: Long,
        error: (String) -> Unit,
    ) {
        val lock = LockManager.lockAt(level, pos) ?: return error("cobbleverseplus.lock.err.gone")
        val k = key(player, lock)
        val until = cooldown[k] ?: 0L
        if (until > now) {
            ServerPlayNetworking.send(player, LockResultPayload(pos, 2, ((until - now + 999) / 1000).toInt(), ""))
            return
        }
        if (lock.matches(code)) {
            fails.remove(k)
            grace[k] = now + GRACE_MS
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8f, 1.3f)
            fx(level, pos, 2)
            ServerPlayNetworking.send(player, LockResultPayload(pos, 0, 0, "cobbleverseplus.lock.open_ok"))
            openChest(player, level, pos, state)
            return
        }
        val count = (fails[k] ?: 0) + 1
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.8f, 0.6f)
        fx(level, pos, 1)
        if (count >= MAX_FAILS) {
            fails.remove(k)
            cooldown[k] = now + COOLDOWN_MS
            ServerPlayNetworking.send(player, LockResultPayload(pos, 2, (COOLDOWN_MS / 1000).toInt(), ""))
        } else {
            fails[k] = count
            ServerPlayNetworking.send(player, LockResultPayload(pos, 1, MAX_FAILS - count, ""))
        }
    }

    // ---------------------------------------------------------------- Quitar

    private fun remove(player: ServerPlayer, level: Level, pos: BlockPos, lock: LockData) {
        if (!LockManager.isOwnerOrAdmin(player, lock)) {
            player.displayClientMessage(
                Component.translatable("cobbleverseplus.lock.not_owner", lock.ownerName).withStyle(ChatFormatting.RED), true,
            )
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.8f, 0.6f)
            fx(level, pos, 1)
            return
        }
        // Primero la animación (el cliente aún tiene el candado para dibujar cómo cae), luego se quita
        fx(level, pos, 3)
        for (t in listOfNotNull(pos, LockManager.partnerPos(level, pos))) {
            val holder = level.getBlockEntity(t) as? LockHolder ?: continue
            if (holder.cvpLock?.id == lock.id) {
                holder.cvpLock = null
                sync(level, t)
            }
        }
        grace.keys.removeIf { it.endsWith("|${lock.id}") }
        cooldown.keys.removeIf { it.endsWith("|${lock.id}") }
        Block.popResource(level, pos.above(), LockItems.stackFor(lock.color))
        level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 1.1f)
        player.displayClientMessage(Component.translatable("cobbleverseplus.lock.removed").withStyle(ChatFormatting.GREEN), true)
    }

    // ---------------------------------------------------------------- Utilidades

    private fun fx(level: Level, pos: BlockPos, kind: Int) {
        val server = level as? ServerLevel ?: return
        val payload = LockFxPayload(pos, kind)
        for (p in PlayerLookup.tracking(server, pos)) ServerPlayNetworking.send(p, payload)
    }

    private fun sync(level: Level, pos: BlockPos) {
        val state = level.getBlockState(pos)
        level.getBlockEntity(pos)?.setChanged()
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL)
    }

    private fun effects(level: ServerLevel, pos: BlockPos, color: Int) {
        val dust = DustParticleOptions(
            Vector3f(((color shr 16) and 0xFF) / 255f, ((color shr 8) and 0xFF) / 255f, (color and 0xFF) / 255f), 1.2f,
        )
        level.sendParticles(dust, pos.x + 0.5, pos.y + 0.6, pos.z + 0.5, 24, 0.4, 0.3, 0.4, 0.02)
    }
}
