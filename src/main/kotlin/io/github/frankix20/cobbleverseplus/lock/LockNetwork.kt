package io.github.frankix20.cobbleverseplus.lock

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

private fun id(path: String) = ResourceLocation.fromNamespaceAndPath("cobbleverseplus", path)

/** Servidor → cliente: abrir el teclado. mode 0 = crear código, 1 = ingresar código. */
data class OpenLockPayload(val pos: BlockPos, val mode: Int, val color: String, val owner: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<OpenLockPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<OpenLockPayload>(id("open_lock"))
        val CODEC: StreamCodec<FriendlyByteBuf, OpenLockPayload> = StreamCodec.of(
            { buf, p ->
                buf.writeBlockPos(p.pos)
                buf.writeVarInt(p.mode)
                buf.writeUtf(p.color, 16)
                buf.writeUtf(p.owner, 64)
            },
            { buf -> OpenLockPayload(buf.readBlockPos(), buf.readVarInt(), buf.readUtf(16), buf.readUtf(64)) },
        )
    }
}

/** Cliente → servidor: código escrito en el teclado. */
data class SubmitCodePayload(val pos: BlockPos, val mode: Int, val code: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SubmitCodePayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SubmitCodePayload>(id("submit_code"))
        val CODEC: StreamCodec<FriendlyByteBuf, SubmitCodePayload> = StreamCodec.of(
            { buf, p ->
                buf.writeBlockPos(p.pos)
                buf.writeVarInt(p.mode)
                buf.writeUtf(p.code, 16)
            },
            { buf -> SubmitCodePayload(buf.readBlockPos(), buf.readVarInt(), buf.readUtf(16)) },
        )
    }
}

/**
 * Servidor → cliente: resultado. status 0 = correcto, 1 = código incorrecto (value = intentos restantes),
 * 2 = espera (value = segundos), 3 = error (message = clave de idioma).
 */
data class LockResultPayload(val pos: BlockPos, val status: Int, val value: Int, val message: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<LockResultPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<LockResultPayload>(id("lock_result"))
        val CODEC: StreamCodec<FriendlyByteBuf, LockResultPayload> = StreamCodec.of(
            { buf, p ->
                buf.writeBlockPos(p.pos)
                buf.writeVarInt(p.status)
                buf.writeVarInt(p.value)
                buf.writeUtf(p.message, 128)
            },
            { buf -> LockResultPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128)) },
        )
    }
}

/**
 * Servidor → jugadores cercanos: animación del candado.
 * kind 0 = puesto, 1 = rechazado (código incorrecto, intento de romperlo), 2 = abierto, 3 = quitado.
 */
data class LockFxPayload(val pos: BlockPos, val kind: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<LockFxPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<LockFxPayload>(id("lock_fx"))
        val CODEC: StreamCodec<FriendlyByteBuf, LockFxPayload> = StreamCodec.of(
            { buf, p ->
                buf.writeBlockPos(p.pos)
                buf.writeVarInt(p.kind)
            },
            { buf -> LockFxPayload(buf.readBlockPos(), buf.readVarInt()) },
        )
    }
}

object LockNetwork {
    fun registerPayloads() {
        PayloadTypeRegistry.playS2C().register(OpenLockPayload.TYPE, OpenLockPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(LockResultPayload.TYPE, LockResultPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(LockFxPayload.TYPE, LockFxPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(SubmitCodePayload.TYPE, SubmitCodePayload.CODEC)
    }
}
