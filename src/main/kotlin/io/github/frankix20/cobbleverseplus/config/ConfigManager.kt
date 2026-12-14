package io.github.frankix20.cobbleverseplus.config

import com.google.gson.GsonBuilder
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.ui.theme.ThemeStyle
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

/** Opciones del mod. Todas con valor por defecto: si falta un campo en el JSON, se usa el de aquí. */
class CvpConfig {
    // Apariencia
    var theme: ThemeStyle = ThemeStyle.ARCADE
    var animations: Boolean = true
    var highContrast: Boolean = false
    var colorblind: Boolean = false
    var hudScale: Float = 1.0f

    // Módulos
    var lookCard: Boolean = true
    var rareAlerts: Boolean = true
    var alertShiny: Boolean = true
    var alertLegendary: Boolean = true
    var alertArrow: Boolean = true
    var auras: Boolean = true
    var captureCelebration: Boolean = true
    var levelUpAlerts: Boolean = true
    var healthAlerts: Boolean = true
    var battleSummary: Boolean = true
    var tooltips: Boolean = true
    var particleBudget: Int = 2 // 0 = bajo, 1 = medio, 2 = alto
    var inventoryPanel: Boolean = true
    var inventoryTabs: Boolean = true
    var itemCards: Boolean = true
    var ballAdvice: Boolean = true
    var medalCelebration: Boolean = true
    var hubBackground: Boolean = true
    var uiSounds: Boolean = true
    var mascot: Boolean = true
    var battleAssistant: Boolean = true
    var evHelper: Boolean = true
    var healReturn: Boolean = true
    var mascotCorner: Int = 0 // 0 abajo-der, 1 abajo-izq, 2 arriba-der, 3 arriba-izq

    // Sonido
    var alertSounds: Boolean = true

    // Sistema
    var probeOnJoin: Boolean = false
    var lastSeenVersion: String = ""
    var keysAutoResolved: Boolean = false

    @Suppress("SENSELESS_COMPARISON")
    fun sanitize() {
        // Gson puede dejar null un enum con texto desconocido.
        if (theme == null) theme = ThemeStyle.ARCADE
        hudScale = hudScale.coerceIn(0.5f, 2.0f)
        particleBudget = particleBudget.coerceIn(0, 2)
        mascotCorner = mascotCorner.coerceIn(0, 3)
    }
}

object ConfigManager {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val path: Path
        get() = FabricLoader.getInstance().configDir.resolve("cobbleverseplus.json")

    var config: CvpConfig = CvpConfig()
        private set

    /** Sube en cada cambio; los cachés (tema, etc.) lo comparan para recalcularse. */
    var revision: Int = 0
        private set

    fun load() {
        config = try {
            if (Files.exists(path)) {
                Files.newBufferedReader(path).use { gson.fromJson(it, CvpConfig::class.java) } ?: CvpConfig()
            } else {
                CvpConfig()
            }
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudo leer la configuración, se usan valores por defecto", t)
            CvpConfig()
        }
        config.sanitize()
        revision++
        save()
    }

    fun save() {
        try {
            Files.createDirectories(path.parent)
            Files.newBufferedWriter(path).use { gson.toJson(config, it) }
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudo guardar la configuración", t)
        }
    }

    fun update(block: CvpConfig.() -> Unit) {
        config.block()
        config.sanitize()
        revision++
        save()
    }
}

