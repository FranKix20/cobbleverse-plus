package io.github.frankix20.cobbleverseplus.config

import com.google.gson.GsonBuilder
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import java.nio.file.Files

/** Guarda y carga un objeto JSON en la carpeta config. Nunca lanza excepciones hacia afuera. */
class JsonStore<T : Any>(private val fileName: String, private val type: Class<T>, private val factory: () -> T) {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val path get() = FabricLoader.getInstance().configDir.resolve(fileName)

    var data: T = factory()
        private set

    fun load() {
        data = try {
            if (Files.exists(path)) Files.newBufferedReader(path).use { gson.fromJson(it, type) } ?: factory() else factory()
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudo leer {}, se reinicia", fileName, t)
            factory()
        }
    }

    fun save() {
        try {
            Files.createDirectories(path.parent)
            Files.newBufferedWriter(path).use { gson.toJson(data, it) }
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudo guardar {}", fileName, t)
        }
    }

    fun update(block: T.() -> Unit) {
        data.block()
        save()
    }

    private var dirty = false

    /** Cambia sin escribir a disco; [flush] guarda si hubo cambios. Para datos que cambian seguido. */
    fun touch(block: T.() -> Unit) {
        data.block()
        dirty = true
    }

    fun flush() {
        if (dirty) {
            dirty = false
            save()
        }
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
    var playSeconds: Long = 0
    var huntTarget: String? = null
    var encounters: MutableMap<String, Int> = HashMap()
    var achievements: MutableMap<String, Long> = HashMap()
    var shinyGallery: MutableList<String> = ArrayList()
    /** Especies que el mod vio en tu equipo (claves "cobblemon:especie"), complementan la Pokédex. */
    var caughtSpecies: MutableList<String> = ArrayList()
    var seenSpecies: MutableList<String> = ArrayList()
    /** Lista de deseos: ids de especie en minúsculas. */
    var wishlist: MutableList<String> = ArrayList()
    /** Metas de EVs por Pokémon (uuid -> estadística -> objetivo). */
    var evGoals: MutableMap<String, MutableMap<String, Int>> = HashMap()
    /** Último lugar donde se curó el equipo: "dimensión|x|y|z". */
    var lastHeal: String? = null
}

object StatsStore {
    private val store = JsonStore("cobbleverseplus-stats.json", CvpStats::class.java) { CvpStats() }
    val stats: CvpStats get() = store.data
    fun load() = store.load()
    fun update(block: CvpStats.() -> Unit) = store.update(block)
    fun touch(block: CvpStats.() -> Unit) = store.touch(block)
    fun flush() = store.flush()
}

/** Entrada del diario de aventura. */
class JournalEntry {
    var kind: String = ""
    var text: String = ""
    var time: Long = 0
    var world: String = ""
    var x: Int = 0
    var y: Int = 0
    var z: Int = 0
    var type: String? = null
}

class JournalData {
    var entries: MutableList<JournalEntry> = ArrayList()
}

object Journal {
    private const val MAX = 400
    private val store = JsonStore("cobbleverseplus-journal.json", JournalData::class.java) { JournalData() }
    val entries: List<JournalEntry> get() = store.data.entries

    fun load() = store.load()

    fun add(kind: String, text: String, type: String? = null) {
        val mc = Minecraft.getInstance()
        val p = mc.player
        val e = JournalEntry().apply {
            this.kind = kind
            this.text = text
            this.time = System.currentTimeMillis()
            this.world = WorldKey.current()
            this.type = type
            if (p != null) {
                x = p.blockX
                y = p.blockY
                z = p.blockZ
            }
        }
        store.update {
            entries.add(0, e)
            while (entries.size > MAX) entries.removeAt(entries.size - 1)
        }
    }
}

/** Medallas obtenidas por mundo/servidor: clave de mundo -> (id de medalla -> fecha). */
class BadgeData {
    var worlds: MutableMap<String, MutableMap<String, Long>> = HashMap()
}

object BadgeStore {
    private val store = JsonStore("cobbleverseplus-badges.json", BadgeData::class.java) { BadgeData() }

    fun load() = store.load()

    fun obtained(): Map<String, Long> = store.data.worlds[WorldKey.current()] ?: emptyMap()

    /** Devuelve true si la medalla es nueva para este mundo. */
    fun record(id: String): Boolean {
        val key = WorldKey.current()
        val map = store.data.worlds.getOrPut(key) { HashMap() }
        if (map.containsKey(id)) return false
        store.update { worlds.getOrPut(key) { HashMap() }[id] = System.currentTimeMillis() }
        return true
    }
}

object WorldKey {
    fun current(): String {
        val mc = Minecraft.getInstance()
        val sp = mc.singleplayerServer
        if (sp != null) return "sp:" + sp.worldData.levelName
        return "mp:" + (mc.currentServer?.ip ?: "desconocido")
    }
}
