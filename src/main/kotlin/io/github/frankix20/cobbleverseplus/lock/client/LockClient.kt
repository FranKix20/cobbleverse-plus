package io.github.frankix20.cobbleverseplus.lock.client

import com.mojang.math.Axis
import io.github.frankix20.cobbleverseplus.lock.LockHolder
import io.github.frankix20.cobbleverseplus.lock.LockHooks
import io.github.frankix20.cobbleverseplus.lock.LockItems
import io.github.frankix20.cobbleverseplus.lock.LockManager
import io.github.frankix20.cobbleverseplus.lock.LockResultPayload
import io.github.frankix20.cobbleverseplus.lock.OpenLockPayload
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.state.properties.ChestType

/** Parte de cliente de los candados: abrir el teclado y dibujar el candado en la cara del cofre. */
object LockClient {
    fun register() {
        ClientPlayNetworking.registerGlobalReceiver(OpenLockPayload.TYPE) { p, ctx ->
            ctx.client().setScreen(LockScreen(p.pos, p.mode, p.color, p.owner))
        }
        ClientPlayNetworking.registerGlobalReceiver(LockResultPayload.TYPE) { p, ctx ->
            (ctx.client().screen as? LockScreen)?.onResult(p)
        }
        WorldRenderEvents.AFTER_ENTITIES.register { ctx ->
            try {
                renderLocks(ctx)
            } catch (_: Throwable) {
            }
        }
    }

    private fun renderLocks(ctx: WorldRenderContext) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val pose = ctx.matrixStack() ?: return
        val buffers = ctx.consumers() ?: return
        val cam = ctx.camera().position

        for (be in LockHooks.snapshot()) {
            if (be.level !== level || be.isRemoved) continue
            val lock = (be as? LockHolder)?.cvpLock ?: continue
            val pos = be.blockPos
            if (pos.distToCenterSqr(cam) > 40.0 * 40.0) continue
            val state = be.blockState
            if (state.block !is ChestBlock) continue
            val facing = state.getValue(ChestBlock.FACING)
            val type = state.getValue(ChestBlock.TYPE)

            var x = pos.x + 0.5
            var z = pos.z + 0.5
            if (type != ChestType.SINGLE) {
                val dir = ChestBlock.getConnectedDirection(state)
                val partner = LockManager.ownLock(level.getBlockEntity(pos.relative(dir)))
                // En un cofre doble con el mismo candado en ambas mitades, se dibuja una sola vez, al centro
                if (partner?.id == lock.id && type == ChestType.RIGHT) continue
                x += dir.stepX * 0.5
                z += dir.stepZ * 0.5
            }
            x += facing.stepX * 0.47
            z += facing.stepZ * 0.47
            val y = pos.y + 0.36

            pose.pushPose()
            pose.translate(x - cam.x, y - cam.y, z - cam.z)
            pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()))
            pose.scale(0.38f, 0.38f, 0.38f)
            val light = LevelRenderer.getLightColor(level, pos.relative(facing))
            mc.itemRenderer.renderStatic(
                LockItems.stackFor(lock.color), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, level, 0,
            )
            pose.popPose()
        }
    }
}
