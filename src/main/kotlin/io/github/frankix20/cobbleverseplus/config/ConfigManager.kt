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

/** Estadísticas acumuladas del jugador (todas las partidas). */
class CvpStats {
    var captures: Int = 0
    var shiniesSeen: Int = 0
    var legendariesSeen: Int = 0
    var battles: Int = 0
    var levelUps: Int = 0
    var evolutions: Int = 0
}

object StatsStore {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val path: Path
        get() = FabricLoader.getInstance().configDir.resolve("cobbleverseplus-stats.json")

    var stats: CvpStats = CvpStats()
        private set

    fun load() {
        stats = try {
            if (Files.exists(path)) Files.newBufferedReader(path).use { gson.fromJson(it, CvpStats::class.java) } ?: CvpStats()
            else CvpStats()
        } catch (_: Throwable) {
            CvpStats()
        }
    }

    fun update(block: CvpStats.() -> Unit) {
        stats.block()
        try {
            Files.createDirectories(path.parent)
            Files.newBufferedWriter(path).use { gson.toJson(stats, it) }
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudieron guardar las estadísticas", t)
        }
    }
}
