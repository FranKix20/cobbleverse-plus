package io.github.frankix20.cobbleverseplus

import io.github.frankix20.cobbleverseplus.compat.DataProbe
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.BadgeStore
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.inventory.InventoryOverlay
import io.github.frankix20.cobbleverseplus.tracker.ProgressTracker
import io.github.frankix20.cobbleverseplus.hud.HudOverlay
import io.github.frankix20.cobbleverseplus.input.Keybinds
import io.github.frankix20.cobbleverseplus.tracker.BattleTracker
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.tracker.WorldScanner
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.TooltipHandler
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
        StatsStore.load()
        Journal.load()
        BadgeStore.load()
        Keybinds.register()
        DataProbe.register()
        PartyTracker.register()
        BattleTracker.register()
        WorldScanner.register()
        HudOverlay.register()
        TooltipHandler.register()
        io.github.frankix20.cobbleverseplus.lock.client.LockClient.register()
        ProgressTracker.register()
        InventoryOverlay.register()
        io.github.frankix20.cobbleverseplus.hud.BattleAssistant.register()
        io.github.frankix20.cobbleverseplus.ui.SessionTracker.register()

        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            if (ConfigManager.config.lastSeenVersion != version) {
                CvpToasts.show(
                    Component.translatable("cobbleverseplus.toast.welcome.title", version),
                    Component.translatable(
                        "cobbleverseplus.toast.welcome.body",
                        Keybinds.openHub.translatedKeyMessage,
                        Keybinds.radial.translatedKeyMessage,
                    ),
                    Themes.current().accent,
                    durationMs = 9000L,
                )
                ConfigManager.update { lastSeenVersion = version }
            }
        }

        LOGGER.info("Cobbleverse Plus {} cargado (tema: {})", version, ConfigManager.config.theme)
    }
}
