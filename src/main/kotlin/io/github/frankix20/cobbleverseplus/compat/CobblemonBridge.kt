package io.github.frankix20.cobbleverseplus.compat

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft

/** Vista inmutable de un Pokémon, con los tipos propios del mod. El resto del mod no ve clases de Cobblemon. */
data class MonView(
    val species: String,
    val level: Int,
    val shiny: Boolean,
    val hp: Int,
    val maxHp: Int,
    val primaryType: String?,
    val secondaryType: String?,
    val nature: String?,
    val ability: String?,
    val ivs: Map<String, Int>,
    val evs: Map<String, Int>,
)

data class WorldMonView(
    val species: String,
    val level: Int,
    val shiny: Boolean,
    val wild: Boolean?,
    val aspects: List<String>,
)

/**
 * ÚNICO punto de contacto con Cobblemon. En la etapa 0 todo es por reflexión tolerante:
 * si Cobblemon cambia un nombre, esto devuelve null y la sonda lo reporta, sin crash.
 */
object CobblemonBridge {
    private const val CLIENT = "com.cobblemon.mod.common.client.CobblemonClient"
    private var warned = false

    val loaded: Boolean by lazy { FabricLoader.getInstance().isModLoaded("cobblemon") }

    private fun client(): Any? = if (loaded) Reflect.kotlinObject(CLIENT) else null

    /** Pasos del último intento de leer el equipo, para el informe de la sonda. */
    var lastPartyTrace: List<String> = emptyList()
        private set

    /** Equipo del jugador (6 ranuras, null = vacía) o null si no se pudo leer. */
    fun party(): List<MonView?>? {
        val trace = ArrayList<String>()
        lastPartyTrace = trace
        return try {
            val c = client()
            if (c == null) {
                trace += "CobblemonClient: NO encontrado"
                return null
            }
            val storage = Reflect.get(c, "storage", "clientStorage", "storageManager")
            if (storage == null) {
                trace += "storage: NO. CobblemonClient expone: ${Reflect.describe(c)}"
                return null
            }
            trace += "storage: ${storage.javaClass.name}"

            val party = Reflect.get(storage, "myParty", "party", "clientParty")
            if (party == null) {
                trace += "myParty: NO. ${storage.javaClass.simpleName} expone: ${Reflect.describe(storage)}"
                return null
            }
            trace += "myParty: ${party.javaClass.name}"

            val slots: List<*>? = (Reflect.get(party, "slots", "pokemon", "team") as? List<*>)
                ?: (party as? Iterable<*>)?.toList()
            if (slots == null) {
                trace += "slots: NO. ${party.javaClass.simpleName} expone: ${Reflect.describe(party)}"
                return null
            }
            val sample = slots.firstOrNull { it != null }
            trace += "slots: ${slots.size} (ejemplo: ${sample?.javaClass?.name ?: "todas vacías"})"
            if (sample != null && view(sample).species == "?") {
                trace += "Pokemon expone: ${Reflect.describe(sample)}"
            }
            slots.map { it?.let(::view) }
        } catch (t: Throwable) {
            trace += "excepción: $t"
            if (!warned) {
                warned = true
                CobbleversePlusClient.LOGGER.warn("[compat] Error leyendo el equipo", t)
            }
            null
        }
    }

    fun battleActive(): Boolean? = guard {
        val c = client() ?: return@guard null
        if (!Reflect.has(c, "battle")) null else Reflect.get(c, "battle") != null
    }

    fun pokedexDescription(): String = guard {
        val c = client() ?: return@guard "Cobblemon no disponible"
        val dex = Reflect.get(c, "clientPokedexData", "pokedex", "clientPokedex")
            ?: return@guard "No encontrada en CobblemonClient (revisar nombre)"
        val records = Reflect.get(dex, "speciesRecords") as? Map<*, *>
        "Encontrada: ${dex.javaClass.simpleName}" + (records?.let { ", especies registradas: ${it.size}" } ?: "")
    } ?: "Error al leer"

    fun nearby(mc: Minecraft): List<WorldMonView> = guard {
        val level = mc.level ?: return@guard emptyList()
        val out = ArrayList<WorldMonView>()
        for (e in level.entitiesForRendering()) {
            // PokemonEntity es clase de Cobblemon: su nombre no se ofusca.
            if (!e.javaClass.name.endsWith("PokemonEntity")) continue
            val p = Reflect.get(e, "pokemon") ?: continue
            out += WorldMonView(
                species = speciesName(p),
                level = Reflect.int(p, "level") ?: -1,
                shiny = Reflect.bool(p, "shiny") ?: false,
                wild = Reflect.bool(p, "isWild", "wild"),
                aspects = (Reflect.get(p, "aspects") as? Collection<*>)?.map { it.toString() } ?: emptyList(),
            )
        }
        out
    } ?: emptyList()

    private fun view(p: Any): MonView = MonView(
        species = speciesName(p),
        level = Reflect.int(p, "level") ?: 0,
        shiny = Reflect.bool(p, "shiny") ?: false,
        hp = Reflect.int(p, "currentHealth") ?: 0,
        maxHp = Reflect.int(p, "maxHealth", "hp") ?: 1,
        primaryType = typeName(Reflect.get(p, "primaryType") ?: Reflect.get(Reflect.get(p, "species"), "primaryType")),
        secondaryType = typeName(Reflect.get(p, "secondaryType") ?: Reflect.get(Reflect.get(p, "species"), "secondaryType")),
        nature = Reflect.string(Reflect.get(p, "nature"), "name")?.substringAfter(':'),
        ability = Reflect.string(Reflect.get(p, "ability"), "name"),
        ivs = stats(Reflect.get(p, "ivs")),
        evs = stats(Reflect.get(p, "evs")),
    )

    private fun speciesName(p: Any): String {
        val species = Reflect.get(p, "species")
        return Reflect.string(species, "translatedName", "name") ?: "?"
    }

    private fun typeName(t: Any?): String? = Reflect.string(t, "name", "showdownId")?.lowercase()

    /** IVs/EVs de Cobblemon son iterables de Map.Entry<Stat, Int>. */
    private fun stats(obj: Any?): Map<String, Int> {
        val it = obj as? Iterable<*> ?: return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (e in it) {
            val entry = e as? Map.Entry<*, *> ?: continue
            val id = Reflect.string(entry.key, "showdownId", "identifier") ?: entry.key.toString()
            out[id] = (entry.value as? Number)?.toInt() ?: 0
        }
        return out
    }

    private inline fun <T> guard(block: () -> T?): T? = try {
        block()
    } catch (t: Throwable) {
        if (!warned) {
            warned = true
            CobbleversePlusClient.LOGGER.warn("[compat] Error leyendo datos de Cobblemon (se informa una sola vez)", t)
        }
        null
    }
}
