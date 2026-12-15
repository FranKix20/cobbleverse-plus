package io.github.frankix20.cobbleverseplus.lock.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import io.github.frankix20.cobbleverseplus.lock.LockData
import io.github.frankix20.cobbleverseplus.lock.LockFxPayload
import io.github.frankix20.cobbleverseplus.lock.LockHolder
import io.github.frankix20.cobbleverseplus.lock.LockHooks
import io.github.frankix20.cobbleverseplus.lock.LockItems
import io.github.frankix20.cobbleverseplus.lock.LockManager
import io.github.frankix20.cobbleverseplus.lock.LockResultPayload
import io.github.frankix20.cobbleverseplus.lock.OpenLockPayload
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.util.Mth
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.properties.ChestType
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Parte de cliente de los candados: teclado, candado dibujado en el cofre y sus animaciones. */
object LockClient {
    private const val PIVOT = 0.17f // distancia del centro del candado al punto de donde cuelga

    /** Dónde y cómo se dibuja un candado. */
    private data class Anchor(val x: Double, val y: Double, val z: Double, val yaw: Float, val color: String, val id: String, val light: BlockPos)

    private data class Fx(val kind: Int, val start: Long)
    private data class Ghost(val anchor: Anchor, val start: Long)

    private val effects = HashMap<String, Fx>()
    private val ghosts = ArrayList<Ghost>()

    fun register() {
        ClientPlayNetworking.registerGlobalReceiver(OpenLockPayload.TYPE) { p, ctx ->
            ctx.client().setScreen(LockScreen(p.pos, p.mode, p.color, p.owner))
        }
        ClientPlayNetworking.registerGlobalReceiver(LockResultPayload.TYPE) { p, ctx ->
            (ctx.client().screen as? LockScreen)?.onResult(p)
        }
        ClientPlayNetworking.registerGlobalReceiver(LockFxPayload.TYPE) { p, ctx ->
            try {
                onFx(ctx.client(), p)
            } catch (_: Throwable) {
            }
        }
        WorldRenderEvents.AFTER_ENTITIES.register { ctx ->
            try {
                renderLocks(ctx)
            } catch (_: Throwable) {
            }
        }
    }

    private fun now() = System.currentTimeMillis()

    private fun animsOn(): Boolean = try {
        ConfigManager.config.animations
    } catch (_: Throwable) {
        true
    }

    // ---------------------------------------------------------------- Eventos

    private fun onFx(mc: Minecraft, p: LockFxPayload) {
        val level = mc.level ?: return
        val anchor = anchorAt(level, p.pos) ?: return
        val t = now()
        if (p.kind == 3) {
            // El servidor manda la animación antes de quitar el candado: se guarda una copia que cae
            ghosts.add(Ghost(anchor, t))
            effects.remove(anchor.id)
            sparkle(level, anchor, 10, false)
            return
        }
        effects[anchor.id] = Fx(p.kind, t)
        when (p.kind) {
            0 -> sparkle(level, anchor, 14, false)
            1 -> sparkle(level, anchor, 6, true)
            2 -> sparkle(level, anchor, 8, false)
        }
    }

    private fun sparkle(level: ClientLevel, a: Anchor, count: Int, angry: Boolean) {
        val c = LockItems.colorOf(a.color)
        val dust = DustParticleOptions(
            Vector3f(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f), 0.8f,
        )
        val r = level.random
        repeat(count) {
            val dx = (r.nextDouble() - 0.5) * 0.4
            val dy = (r.nextDouble() - 0.3) * 0.4
            val dz = (r.nextDouble() - 0.5) * 0.4
            if (angry && it == 0) {
                level.addParticle(ParticleTypes.SMOKE, a.x, a.y + 0.1, a.z, 0.0, 0.04, 0.0)
            }
            level.addParticle(if (angry) ParticleTypes.SMOKE else dust, a.x + dx, a.y + dy, a.z + dz, 0.0, 0.02, 0.0)
        }
        if (!angry) level.addParticle(ParticleTypes.END_ROD, a.x, a.y + 0.15, a.z, 0.0, 0.03, 0.0)
    }

    // ---------------------------------------------------------------- Posición

    private fun anchorAt(level: ClientLevel, pos: BlockPos): Anchor? {
        val be = level.getBlockEntity(pos) ?: return null
        val lock = (be as? LockHolder)?.cvpLock ?: LockManager.lockAt(level, pos) ?: return null
        return anchorFor(level, be, lock, ignoreDuplicate = true)
    }

    private fun anchorFor(level: ClientLevel, be: BlockEntity, lock: LockData, ignoreDuplicate: Boolean): Anchor? {
        val pos = be.blockPos
        val state = be.blockState
        if (state.block !is ChestBlock) return null
        val facing = state.getValue(ChestBlock.FACING)
        val type = state.getValue(ChestBlock.TYPE)

        var x = pos.x + 0.5
        var z = pos.z + 0.5
        if (type != ChestType.SINGLE) {
            val dir = ChestBlock.getConnectedDirection(state)
            val partner = LockManager.ownLock(level.getBlockEntity(pos.relative(dir)))
            // En un cofre doble con el mismo candado en ambas mitades se dibuja una sola vez, al centro
            if (!ignoreDuplicate && partner?.id == lock.id && type == ChestType.RIGHT) return null
            if (partner?.id == lock.id) {
                x += dir.stepX * 0.5
                z += dir.stepZ * 0.5
            }
        }
        x += facing.stepX * 0.47
        z += facing.stepZ * 0.47
        return Anchor(x, pos.y + 0.36, z, 180f - facing.toYRot(), lock.color, lock.id.toString(), pos.relative(facing))
    }

    // ---------------------------------------------------------------- Dibujo

    private fun renderLocks(ctx: WorldRenderContext) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val pose = ctx.matrixStack() ?: return
        val buffers = ctx.consumers() ?: return
        val cam = ctx.camera().position
        val t = now()
        val anim = animsOn()

        for (be in LockHooks.snapshot()) {
            if (be.level !== level || be.isRemoved) continue
            val lock = (be as? LockHolder)?.cvpLock ?: continue
            if (be.blockPos.distToCenterSqr(cam) > 40.0 * 40.0) continue
            val a = anchorFor(level, be, lock, ignoreDuplicate = false) ?: continue
            val fx = effects[a.id]?.takeIf { t - it.start < 1500L }
            drawLock(mc, level, pose, buffers, cam, a, if (anim) fx else null, t, anim)
        }

        // Candados quitados: caen girando y se encogen
        val it = ghosts.iterator()
        while (it.hasNext()) {
            val g = it.next()
            val age = t - g.start
            if (age > 650L || !anim) {
                it.remove()
                continue
            }
            val k = age / 650f
            pose.pushPose()
            pose.translate(g.anchor.x - cam.x, g.anchor.y - cam.y + 0.25 * k - 1.1 * k * k, g.anchor.z - cam.z)
            pose.mulPose(Axis.YP.rotationDegrees(g.anchor.yaw + 360f * k))
            pose.mulPose(Axis.ZP.rotationDegrees(-60f * k))
            val s = 0.38f * (1f - 0.6f * k)
            pose.scale(s, s, s)
            renderItem(mc, level, pose, buffers, g.anchor)
            pose.popPose()
        }
        if (effects.size > 64) effects.entries.removeIf { t - it.value.start > 1500L }
    }

    private fun drawLock(
        mc: Minecraft, level: ClientLevel, pose: PoseStack, buffers: MultiBufferSource, cam: Vec3,
        a: Anchor, fx: Fx?, t: Long, anim: Boolean,
    ) {
        // Bamboleo suave en reposo, desfasado por candado para que no se muevan todos iguales
        val phase = (a.id.hashCode() and 0xFFFF) / 1000.0
        var swing = if (anim) (sin(t / 700.0 + phase) * 3.0).toFloat() else 0f
        var lift = 0f
        var scale = 1f
        var twist = 0f

        if (fx != null) {
            val age = (t - fx.start).toFloat()
            when (fx.kind) {
                0 -> { // Puesto: cae desde arriba con rebote y un pequeño "pop"
                    val k = Mth.clamp(age / 550f, 0f, 1f)
                    lift = 0.45f * (1f - bounce(k))
                    scale = 1f + 0.25f * sin(Math.PI * Mth.clamp(age / 300f, 0f, 1f)).toFloat()
                    swing += (sin(age / 60.0) * 18 * exp(-age / 220.0)).toFloat()
                }
                1 -> { // Rechazado: sacudida rápida de lado a lado
                    swing += (sin(age / 28.0) * 22 * exp(-age / 160.0)).toFloat()
                    twist = (sin(age / 35.0) * 8 * exp(-age / 160.0)).toFloat()
                }
                2 -> { // Abierto: salta, gira y se balancea hasta quedar quieto
                    lift = (0.12 * sin(Math.PI * Mth.clamp(age / 350f, 0f, 1f))).toFloat()
                    twist = 360f * easeOut(Mth.clamp(age / 600f, 0f, 1f))
                    swing += (sin(age / 90.0) * 30 * exp(-age / 400.0)).toFloat()
                }
            }
        }

        pose.pushPose()
        pose.translate(a.x - cam.x, a.y - cam.y + lift, a.z - cam.z)
        pose.mulPose(Axis.YP.rotationDegrees(a.yaw + twist))
        // Gira desde el punto donde cuelga, no desde el centro
        pose.translate(0f, PIVOT, 0f)
        pose.mulPose(Axis.ZP.rotationDegrees(swing))
        pose.translate(0f, -PIVOT, 0f)
        val s = 0.38f * scale
        pose.scale(s, s, s)
        renderItem(mc, level, pose, buffers, a)
        pose.popPose()
    }

    private fun renderItem(mc: Minecraft, level: ClientLevel, pose: PoseStack, buffers: MultiBufferSource, a: Anchor) {
        val light = LevelRenderer.getLightColor(level, a.light)
        mc.itemRenderer.renderStatic(
            LockItems.stackFor(a.color), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
            pose, buffers, level, 0,
        )
    }

    private fun easeOut(k: Float): Float = 1f - (1f - k) * (1f - k) * (1f - k)

    /** Rebote tipo pelota (0 → 1). */
    private fun bounce(k: Float): Float {
        val n = 7.5625f
        val d = 2.75f
        return when {
            k < 1f / d -> n * k * k
            k < 2f / d -> { val x = k - 1.5f / d; n * x * x + 0.75f }
            k < 2.5f / d -> { val x = k - 2.25f / d; n * x * x + 0.9375f }
            else -> { val x = k - 2.625f / d; n * x * x + 0.984375f }
        }.let { abs(it) }
    }
}
