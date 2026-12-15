package io.github.frankix20.cobbleverseplus.lock

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.properties.ChestType

/** Consultas sobre candados. Un cofre doble está bloqueado si CUALQUIERA de sus mitades tiene candado. */
object LockManager {

    @JvmStatic
    fun ownLock(be: BlockEntity?): LockData? = (be as? LockHolder)?.cvpLock

    /** Posición de la otra mitad de un cofre doble, o null si es simple. */
    @JvmStatic
    fun partnerPos(level: BlockGetter, pos: BlockPos): BlockPos? {
        val state = level.getBlockState(pos)
        if (state.block !is ChestBlock) return null
        if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null
        return pos.relative(ChestBlock.getConnectedDirection(state))
    }

    @JvmStatic
    fun lockAt(level: BlockGetter, pos: BlockPos): LockData? {
        val own = ownLock(level.getBlockEntity(pos))
        if (own != null) return own
        val partner = partnerPos(level, pos) ?: return null
        return ownLock(level.getBlockEntity(partner))
    }

    @JvmStatic
    fun isLocked(level: BlockGetter?, pos: BlockPos): Boolean = try {
        level != null && lockAt(level, pos) != null
    } catch (_: Throwable) {
        false
    }

    /** Solo el dueño puede formar un cofre doble pegándolo a uno con candado. */
    @JvmStatic
    fun canMerge(context: BlockPlaceContext, direction: Direction): Boolean {
        val lock = ownLock(context.level.getBlockEntity(context.clickedPos.relative(direction))) ?: return true
        val player = context.player ?: return false
        return player.uuid == lock.owner
    }

    /** Solo quien puso el candado. La llave no sirve para nadie más, ni siquiera para operadores. */
    fun isOwner(player: Player, lock: LockData): Boolean = player.uuid == lock.owner

    /**
     * Romper un cofre con candado: el dueño, o un operador en modo creativo
     * (para poder limpiar cofres abandonados sin que un op en supervivencia pueda saquear).
     */
    fun canBreak(player: Player, lock: LockData): Boolean =
        isOwner(player, lock) || (player.isCreative && player.hasPermissions(2))
}
