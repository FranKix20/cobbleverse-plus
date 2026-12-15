package io.github.frankix20.cobbleverseplus.compat

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.data.Regions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack

data class MoveView(val name: String, val type: String?, val id: String? = null)

/** Datos de un movimiento (para tooltips de MT y el asesor). */
data class MoveInfo(
    val id: String,
    val name: String,
    val type: String?,
    val power: Double,
    val accuracy: Double,
    val category: String,
)

/** Movimiento que un Pokémon puede aprender y cómo. */
data class LearnableMove(val info: MoveInfo, val source: String, val level: Int?)

data class AdvisorData(
    val baseStats: Map<String, Int>,
    val learnable: List<LearnableMove>,
    val canEvolve: Boolean,
)

/** Vista inmutable de un Pokémon. El resto del mod nunca ve clases de Cobblemon. */
data class MonView(
    val uuid: String?,
    val speciesId: String,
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
    val moves: List<MoveView>,
    val experience: Int?,
    val labels: Set<String>,
    val dexNumber: Int?,
    val heldItem: ItemStack?,
    val friendship: Int?,
    val speciesKey: String? = null,
    /** Objeto Pokemon original de Cobblemon (solo para dibujar su modelo). */
    val raw: Any? = null,
) {
    val types: List<String> get() = listOfNotNull(primaryType, secondaryType)
    val hpFraction: Float get() = if (maxHp > 0) hp.toFloat() / maxHp else 0f
}

data class WorldMonView(
    val entity: Entity,
    val speciesId: String,
    val species: String,
    val level: Int,
    val shiny: Boolean,
    val wild: Boolean?,
    val aspects: List<String>,
    val primaryType: String?,
    val secondaryType: String?,
    val labels: Set<String>,
    val speciesKey: String?,
    val evYield: Map<String, Int> = emptyMap(),
) {
    val types: List<String> get() = listOfNotNull(primaryType, secondaryType)
    val gender: String? get() = when {
        "male" in aspects -> "male"
        "female" in aspects -> "female"
        else -> null
    }
}

data class RegionProgress(val key: String, val seen: Int, val caught: Int, val total: Int)
data class DexSummary(val seen: Int, val caught: Int, val regions: List<RegionProgress>)

/**
 * ÚNICO punto de contacto con Cobblemon. Todo por reflexión tolerante:
 * si Cobblemon cambia un nombre, se devuelve null y la sonda lo reporta, sin crash.
 */
object CobblemonBridge {
    private const val CLIENT = "com.cobblemon.mod.common.client.CobblemonClient"
    private const val SPECIES = "com.cobblemon.mod.common.api.pokemon.PokemonSpecies"
    private var warned = false

    val loaded: Boolean by lazy { FabricLoader.getInstance().isModLoaded("cobblemon") }

    private fun client(): Any? = if (loaded) Reflect.kotlinObject(CLIENT) else null

    /** Casilla del equipo seleccionada en la barra de Cobblemon (la que sale con R), o null si no se puede leer. */
    fun selectedSlot(): Int? = try {
        val storage = Reflect.get(client(), "storage", "clientStorage", "storageManager")
        (Reflect.get(storage, "selectedSlot", "selectedPokemonSlot", "selected") as? Number)?.toInt()?.takeIf { it in 0..5 }
    } catch (_: Throwable) {
        null
    }

    /** Objeto ClientBattle actual (o null fuera de combate). */
    fun battleObject(): Any? = Reflect.get(client(), "battle")

    /** Convierte un Pokemon de Cobblemon en MonView (para el PC y el planificador). */
    fun viewOf(p: Any): MonView? = try { view(p) } catch (_: Throwable) { null }

    /** Pokémon del PC que el cliente conoce (solo si abriste el PC en esta sesión). */
    fun pcPokemon(): List<Any> = safe {
        val storage = Reflect.get(client(), "storage", "clientStorage", "storageManager") ?: return@safe emptyList()
        val stores = Reflect.get(storage, "pcStores") as? Map<*, *> ?: return@safe emptyList()
        val out = ArrayList<Any>()
        for (pc in stores.values) {
            val boxes = Reflect.asList(Reflect.get(pc, "boxes")) ?: continue
            for (box in boxes) {
                val slots = Reflect.asList(Reflect.get(box, "slots")) ?: Reflect.asList(box) ?: continue
                slots.filterNotNull().forEach { out += it }
            }
        }
        out
    } ?: emptyList()

    // ------------------------------------------------------------------ Equipo

    /** Pasos del último intento de leer el equipo, para el informe de la sonda. */
    var lastPartyTrace: List<String> = emptyList()
        private set

    /** Equipo del jugador (ranuras, null = vacía) o null si no se pudo leer. */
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

            val slots: List<*>? = Reflect.asList(Reflect.get(party, "slots", "pokemon", "team"))
                ?: Reflect.asList(party)
            if (slots == null) {
                trace += "slots: NO. ${party.javaClass.simpleName} expone: ${Reflect.describe(party)}"
                return null
            }
            val sample = slots.firstOrNull { it != null }
            trace += "slots: ${slots.size} (ejemplo: ${sample?.javaClass?.name ?: "todas vacías"})"
            val views = slots.map { it?.let(::view) }
            if (sample != null && views.firstOrNull { it != null }?.species == "?") {
                trace += "Pokemon expone: ${Reflect.describe(sample)}"
            }
            views
        } catch (t: Throwable) {
            trace += "excepción: $t"
            warnOnce("Error leyendo el equipo", t)
            null
        }
    }

    private fun rawSlots(): List<*>? {
        val storage = Reflect.get(client(), "storage", "clientStorage", "storageManager") ?: return null
        val party = Reflect.get(storage, "myParty", "party", "clientParty") ?: return null
        return Reflect.asList(Reflect.get(party, "slots", "pokemon", "team")) ?: Reflect.asList(party)
    }

    private val ITEM_ID = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

    /**
     * Evoluciones por objeto del equipo actual: id del objeto -> lista de (especie actual, resultado).
     * Lee las evoluciones de tipo "ItemInteraction" y extrae el id del objeto requerido.
     */
    fun evolutionHints(): Map<String, List<Pair<String, String>>> = safe {
        val out = HashMap<String, MutableList<Pair<String, String>>>()
        for (p in rawSlots().orEmpty()) {
            if (p == null) continue
            val species = Reflect.get(p, "species")
            val evolutions = Reflect.asList(Reflect.get(Reflect.get(p, "form"), "evolutions"))
                ?: Reflect.asList(Reflect.get(species, "evolutions"))
                ?: continue
            val from = speciesName(p)
            for (evo in evolutions) {
                if (evo == null || !evo.javaClass.simpleName.contains("ItemInteraction")) continue
                val required = Reflect.get(evo, "requiredContext")?.toString() ?: continue
                val result = Reflect.get(evo, "result")
                val to = Reflect.string(result, "species")?.replaceFirstChar { it.uppercaseChar() } ?: "?"
                for (match in ITEM_ID.findAll(required)) {
                    out.getOrPut(match.value) { ArrayList() } += from to to
                }
            }
        }
        out
    } ?: emptyMap()

    // ------------------------------------------------------------------ Movimientos y asesor

    private const val MOVES = "com.cobblemon.mod.common.api.moves.Moves"

    private fun moveInfo(template: Any?): MoveInfo? {
        if (template == null) return null
        val id = Reflect.string(template, "name") ?: return null
        val category = Reflect.string(Reflect.get(template, "damageCategory"), "name")
            ?: Reflect.get(template, "damageCategory")?.toString() ?: "status"
        return MoveInfo(
            id = id,
            name = Reflect.string(template, "displayName") ?: id,
            type = typeName(Reflect.get(template, "elementalType")),
            power = (Reflect.get(template, "power") as? Number)?.toDouble() ?: 0.0,
            accuracy = (Reflect.get(template, "accuracy") as? Number)?.toDouble()?.let { if (it <= 0) 100.0 else it } ?: 100.0,
            category = category.lowercase().substringAfter(':'),
        )
    }

    /** Busca un movimiento por nombre interno (ej. "thunderbolt"). */
    fun move(name: String): MoveInfo? = safe {
        val api = Reflect.kotlinObject(MOVES) ?: return@safe null
        moveInfo(Reflect.call(api, "getByName", name.lowercase().filter { it.isLetterOrDigit() }))
    }

    /** ¿Qué miembros del equipo pueden aprender este movimiento? (especie -> sí/no) */
    fun whoLearns(moveId: String): List<Pair<String, Boolean>> = safe {
        rawSlots().orEmpty().filterNotNull().map { p ->
            val learn = learnset(p)
            val ids = HashSet<String>()
            for (src in listOf("tmMoves", "tutorMoves", "eggMoves")) {
                Reflect.asList(Reflect.get(learn, src))?.forEach { t -> Reflect.string(t, "name")?.let(ids::add) }
            }
            (Reflect.get(learn, "levelUpMoves") as? Map<*, *>)?.values?.forEach { l ->
                Reflect.asList(l)?.forEach { t -> Reflect.string(t, "name")?.let(ids::add) }
            }
            speciesName(p) to (moveId in ids)
        }
    } ?: emptyList()

    private fun learnset(p: Any): Any? =
        Reflect.get(Reflect.get(p, "form"), "moves") ?: Reflect.get(Reflect.get(p, "species"), "moves")

    /** Datos para el asesor del miembro [slot] del equipo. */
    fun advisorData(slot: Int): AdvisorData? = safe {
        val p = rawSlots()?.getOrNull(slot) ?: return@safe null
        val form = Reflect.get(p, "form")
        val species = Reflect.get(p, "species")
        val base = stats(Reflect.get(form, "baseStats") ?: Reflect.get(species, "baseStats"))
        val learn = learnset(p)
        val out = LinkedHashMap<String, LearnableMove>()
        (Reflect.get(learn, "levelUpMoves") as? Map<*, *>)?.forEach { (lvl, list) ->
            val level = (lvl as? Number)?.toInt()
            Reflect.asList(list)?.forEach { t ->
                moveInfo(t)?.let { info ->
                    val prev = out[info.id]
                    if (prev == null || (prev.level ?: 999) > (level ?: 999)) out[info.id] = LearnableMove(info, "level", level)
                }
            }
        }
        for ((src, key) in listOf("tmMoves" to "tm", "tutorMoves" to "tutor", "eggMoves" to "egg")) {
            Reflect.asList(Reflect.get(learn, src))?.forEach { t ->
                moveInfo(t)?.let { info -> if (info.id !in out) out[info.id] = LearnableMove(info, key, null) }
            }
        }
        val evolutions = Reflect.asList(Reflect.get(form, "evolutions")) ?: Reflect.asList(Reflect.get(species, "evolutions"))
        AdvisorData(base, out.values.toList(), evolutions?.isNotEmpty() == true)
    }

    /** Diagnóstico para la sonda: qué datos de aprendizaje llegan al cliente. */
    fun learnsetDiagnostic(): String = safe {
        val p = rawSlots()?.firstOrNull { it != null } ?: return@safe "sin equipo"
        val learn = learnset(p) ?: return@safe "learnset NO encontrado. form expone: ${Reflect.describe(Reflect.get(p, "form"))}"
        val lv = (Reflect.get(learn, "levelUpMoves") as? Map<*, *>)?.size ?: -1
        val tm = Reflect.asList(Reflect.get(learn, "tmMoves"))?.size ?: -1
        val data = advisorData(0)
        "niveles=$lv, MT=$tm, aprendibles=${data?.learnable?.size ?: -1}, base=${data?.baseStats}"
    } ?: "error"

    // ------------------------------------------------------------------ Combate

    fun battleActive(): Boolean? = safe {
        val c = client() ?: return@safe null
        if (!Reflect.has(c, "battle")) null else Reflect.get(c, "battle") != null
    }

    // ------------------------------------------------------------------ Pokédex

    private fun pokedex(): Any? = Reflect.get(client(), "clientPokedexData", "pokedex", "clientPokedex")

    fun pokedexDescription(): String = safe {
        if (client() == null) return@safe "Cobblemon no disponible"
        val dex = pokedex() ?: return@safe "No encontrada en CobblemonClient (revisar nombre)"
        val records = Reflect.get(dex, "speciesRecords") as? Map<*, *>
        "Encontrada: ${dex.javaClass.simpleName}" + (records?.let { ", especies registradas: ${it.size}" } ?: "")
    } ?: "Error al leer"

    /** Estado de una especie en la Pokédex: "CAUGHT", "ENCOUNTERED", "NONE" o null si no se sabe. */
    fun dexStatus(speciesKey: String?): String? = safe {
        if (speciesKey == null) return@safe null
        val records = Reflect.get(pokedex(), "speciesRecords") as? Map<*, *> ?: return@safe null
        val record = records.entries.firstOrNull { it.key.toString() == speciesKey }?.value ?: return@safe "NONE"
        knowledge(record)
    }

    /** Progreso de una especie; null si no se pudo leer. */
    private fun knowledgeOrNull(record: Any?): String? =
        (Reflect.call(record, "getKnowledge") ?: Reflect.get(record, "knowledge", "entryProgress", "progress"))
            ?.toString()?.uppercase()

    private fun knowledge(record: Any?): String = knowledgeOrNull(record) ?: "NONE"

    private var dexCache: DexSummary? = null
    private var dexCacheAt = 0L

    /** Resumen por región; se recalcula como mucho cada 3 s. */
    /**
     * Resumen por región combinando la Pokédex de Cobblemon con lo que registra el mod
     * ([extraSeen]/[extraCaught]: claves "cobblemon:especie"). Se recalcula como mucho cada 3 s.
     */
    fun dexSummary(extraSeen: Set<String> = emptySet(), extraCaught: Set<String> = emptySet()): DexSummary? {
        val now = System.currentTimeMillis()
        if (dexCache != null && now - dexCacheAt < 3000L) return dexCache
        dexCacheAt = now
        dexCache = safe {
            val seenKeys = HashSet<String>(extraSeen)
            val caughtKeys = HashSet<String>(extraCaught)
            val records = Reflect.get(pokedex(), "speciesRecords") as? Map<*, *>
            records?.forEach { (key, record) ->
                val k = knowledgeOrNull(record)
                val id = key.toString()
                when {
                    k == null -> seenKeys += id // existe el registro: al menos visto
                    k.contains("CAUGHT") -> caughtKeys += id
                    k.contains("ENCOUNTERED") -> seenKeys += id
                }
            }
            seenKeys += caughtKeys
            val speciesApi = Reflect.kotlinObject(SPECIES)
            val seen = IntArray(Regions.ALL.size)
            val caught = IntArray(Regions.ALL.size)
            for (id in seenKeys) {
                val rl = net.minecraft.resources.ResourceLocation.tryParse(id) ?: continue
                val species = Reflect.call(speciesApi, "getByIdentifier", rl)
                val dex = Reflect.int(species, "nationalPokedexNumber") ?: continue
                val idx = Regions.ALL.indexOfFirst { dex in it.first..it.last }
                if (idx >= 0) {
                    seen[idx]++
                    if (id in caughtKeys) caught[idx]++
                }
            }
            DexSummary(
                seenKeys.size, caughtKeys.size,
                Regions.ALL.mapIndexed { i, r -> RegionProgress(r.key, seen[i], caught[i], r.size) }
            )
        }
        return dexCache
    }

    /** Diagnóstico de la Pokédex para la sonda. */
    fun dexDiagnostic(): List<String> = safe {
        val records = Reflect.get(pokedex(), "speciesRecords") as? Map<*, *> ?: return@safe listOf("speciesRecords NO encontrado. Pokédex expone: ${Reflect.describe(pokedex())}")
        val out = ArrayList<String>()
        out += "Registros: ${records.size}"
        records.entries.take(3).forEach { (k, v) ->
            out += "$k -> conocimiento=${knowledgeOrNull(v)} · ${v?.javaClass?.simpleName} expone: ${Reflect.describe(v, 15)}"
        }
        out
    } ?: listOf("error")

    // ------------------------------------------------------------------ Mundo

    fun nearby(mc: Minecraft, maxDistance: Double = 64.0): List<WorldMonView> = safe {
        val level = mc.level ?: return@safe emptyList()
        val player = mc.player ?: return@safe emptyList()
        val maxSq = maxDistance * maxDistance
        val out = ArrayList<WorldMonView>()
        for (e in level.entitiesForRendering()) {
            // PokemonEntity es clase de Cobblemon: su nombre no se ofusca.
            if (!e.javaClass.name.endsWith("PokemonEntity")) continue
            if (e.distanceToSqr(player) > maxSq) continue
            worldView(e)?.let { out += it }
        }
        out
    } ?: emptyList()

    fun worldView(e: Entity): WorldMonView? = safe {
        val p = Reflect.get(e, "pokemon") ?: return@safe null
        val species = Reflect.get(p, "species")
        WorldMonView(
            entity = e,
            speciesId = Reflect.string(species, "name") ?: "?",
            species = speciesName(p),
            level = Reflect.int(p, "level") ?: -1,
            shiny = Reflect.bool(p, "shiny") ?: false,
            wild = Reflect.bool(p, "isWild", "wild"),
            aspects = (Reflect.get(p, "aspects") as? Collection<*>)?.map { it.toString() } ?: emptyList(),
            primaryType = typeName(Reflect.get(p, "primaryType") ?: Reflect.get(species, "primaryType")),
            secondaryType = typeName(Reflect.get(p, "secondaryType") ?: Reflect.get(species, "secondaryType")),
            labels = labels(species),
            speciesKey = Reflect.get(species, "resourceIdentifier")?.toString(),
            evYield = stats(Reflect.get(Reflect.get(p, "form"), "evYield") ?: Reflect.get(species, "evYield")).filterValues { it > 0 },
        )
    }

    // ------------------------------------------------------------------ Conversión

    private fun view(p: Any): MonView {
        val species = Reflect.get(p, "species")
        return MonView(
            uuid = Reflect.get(p, "uuid")?.toString(),
            speciesId = Reflect.string(species, "name") ?: "?",
            species = speciesName(p),
            level = Reflect.int(p, "level") ?: 0,
            shiny = Reflect.bool(p, "shiny") ?: false,
            hp = Reflect.int(p, "currentHealth") ?: 0,
            maxHp = Reflect.int(p, "maxHealth", "hp") ?: 1,
            primaryType = typeName(Reflect.get(p, "primaryType") ?: Reflect.get(species, "primaryType")),
            secondaryType = typeName(Reflect.get(p, "secondaryType") ?: Reflect.get(species, "secondaryType")),
            nature = Reflect.string(Reflect.get(p, "nature"), "name")?.substringAfter(':'),
            ability = translateKey(Reflect.string(Reflect.get(p, "ability"), "displayName", "name")),
            ivs = stats(Reflect.get(p, "ivs")),
            evs = stats(Reflect.get(p, "evs")),
            moves = moves(Reflect.get(p, "moveSet")),
            experience = Reflect.int(p, "experience"),
            labels = labels(species),
            dexNumber = Reflect.int(species, "nationalPokedexNumber"),
            heldItem = (Reflect.get(p, "heldItem") as? ItemStack)?.takeIf { !it.isEmpty },
            friendship = Reflect.int(p, "friendship"),
            speciesKey = Reflect.get(species, "resourceIdentifier")?.toString(),
            raw = p,
        )
    }

    /** Algunos nombres llegan como clave de idioma ("cobblemon.ability.blaze"): se traducen. */
    private fun translateKey(s: String?): String? {
        if (s == null) return null
        return if (s.contains('.') && !s.contains(' ') && s == s.lowercase()) {
            net.minecraft.network.chat.Component.translatable(s).string
        } else s
    }

    private fun speciesName(p: Any): String {
        val species = Reflect.get(p, "species")
        return Reflect.string(species, "translatedName", "name") ?: "?"
    }

    private fun typeName(t: Any?): String? = Reflect.string(t, "name", "showdownId")?.lowercase()

    private fun labels(species: Any?): Set<String> =
        (Reflect.get(species, "labels") as? Collection<*>)?.map { it.toString() }?.toSet() ?: emptySet()

    private fun moves(moveSet: Any?): List<MoveView> {
        val list = Reflect.asList(Reflect.get(moveSet, "moves")) ?: Reflect.asList(moveSet) ?: return emptyList()
        return list.filterNotNull().map { m ->
            val template = Reflect.get(m, "template")
            MoveView(
                name = Reflect.string(m, "displayName") ?: Reflect.string(template, "displayName", "name") ?: "?",
                type = typeName(Reflect.get(m, "type") ?: Reflect.get(template, "elementalType")),
                id = Reflect.string(template, "name") ?: Reflect.string(m, "name"),
            )
        }
    }

    /** IVs/EVs son iterables de Map.Entry<Stat, Int>; las estadísticas base son un Map<Stat, Int>. */
    private fun stats(obj: Any?): Map<String, Int> {
        val it: Iterable<*> = (obj as? Map<*, *>)?.entries ?: (obj as? Iterable<*>) ?: return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (e in it) {
            val entry = e as? Map.Entry<*, *> ?: continue
            val id = Reflect.string(entry.key, "showdownId", "identifier") ?: entry.key.toString()
            out[id.substringAfter(':').lowercase()] = (entry.value as? Number)?.toInt() ?: 0
        }
        return out
    }

    private inline fun <T> safe(block: () -> T?): T? = try {
        block()
    } catch (t: Throwable) {
        warnOnce("Error leyendo datos de Cobblemon", t)
        null
    }

    private fun warnOnce(msg: String, t: Throwable) {
        if (!warned) {
            warned = true
            CobbleversePlusClient.LOGGER.warn("[compat] {} (se informa una sola vez)", msg, t)
        }
    }
}
