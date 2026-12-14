package io.github.frankix20.cobbleverseplus.config

import com.google.gson.GsonBuilder
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.ui.theme.ThemeStyle
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

/** Opciones del mod. Todas con valor por defecto: si falta un campo en el JSON, se usa el de aquí. */
class CvpConfig {
    var theme: ThemeStyle = ThemeStyle.ARCADE
    var animations: Boolean = true
    var highContrast: Boolean = false
    var alertSounds: Boolean = true
    var probeOnJoin: Boolean = true
    var welcomeShown: Boolean = false

    /** true cuando ya se revisaron los conflictos de teclas; después se respeta lo que elija el jugador. */
    var keysAutoResolved: Boolean = false

    @Suppress("SENSELESS_COMPARISON")
    fun sanitize() {
        // Gson puede dejar null un enum con texto desconocido.
        if (theme == null) theme = ThemeStyle.ARCADE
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
        revision++
        save()
    }
}
