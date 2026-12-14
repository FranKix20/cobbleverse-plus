package io.github.frankix20.cobbleverseplus

import io.github.frankix20.cobbleverseplus.lock.LockItems
import io.github.frankix20.cobbleverseplus.lock.LockNetwork
import io.github.frankix20.cobbleverseplus.lock.LockService
import net.fabricmc.api.ModInitializer
import org.slf4j.LoggerFactory

/**
 * Parte común (cliente y servidor): objetos y reglas de los candados.
 * Todo lo visual sigue en CobbleversePlusClient y nunca se carga en un servidor dedicado.
 */
object CobbleversePlusCommon : ModInitializer {
    private val LOGGER = LoggerFactory.getLogger("cobbleverseplus")

    override fun onInitialize() {
        LockItems.register()
        LockNetwork.registerPayloads()
        LockService.register()
        LOGGER.info("Cobbleverse Plus: candados registrados")
    }
}
