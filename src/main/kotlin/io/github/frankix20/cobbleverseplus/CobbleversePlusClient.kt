package io.github.frankix20.cobbleverseplus

import io.github.frankix20.cobbleverseplus.compat.DataProbe
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.input.Keybinds
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.Component
import org.slf4j.Logger
import org.slf4j.LoggerFactory

object CobbleversePlusClient : ClientModInitializer {
    const val MOD_ID = "cobbleverseplus"
    val LOGGER: Logger = LoggerFactory.getLogger(MOD_ID)

    val version: String by lazy {
        FabricLoader.getInstance().getModContainer(MOD_ID)
            .map { it.metadata.version.friendlyString }
            .orElse("dev")
    }

    override fun onInitializeClient() {
        ConfigManager.load()
        Keybinds.register()
        DataProbe.register()

        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            if (!ConfigManager.config.welcomeShown) {
                CvpToasts.show(
                    Component.translatable("cobbleverseplus.toast.welcome.title"),
                    Component.translatable(
                        "cobbleverseplus.toast.welcome.body",
                        Keybinds.openHub.translatedKeyMessage
                    ),
                    Themes.current().accent,
                    durationMs = 7000L
                )
                ConfigManager.update { welcomeShown = true }
            }
        }

        LOGGER.info("Cobbleverse Plus {} cargado (tema: {})", version, ConfigManager.config.theme)
    }
}
