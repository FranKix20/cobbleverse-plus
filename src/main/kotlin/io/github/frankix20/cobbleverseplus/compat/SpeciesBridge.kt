package io.github.frankix20.cobbleverseplus.compat

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** Especie encontrada por nombre. */
data class SpeciesRef(val id: String, val name: String, val primaryType: String?, val secondaryType: String?) {
    val types get() = listOfNotNull(primaryType, secondaryType)
}

/** Un requisito de evolución ya interpretado. */
data class EvoReq(
    val key: String,
    val label: Component,
    val current: Int? = null,
    val target: Int? = null,
    val met: Boolean? = null,
)

/** Un camino de evolución: a qué especie, de qué forma y qué falta. */
data class EvoPath(val resultName: String, val kind: String, val reqs: List<EvoReq>, val itemId: String? = null) {
    /** Lista para evolucionar: todo lo verificable está cumplido y no hay requisitos desconocidos. */
    val ready: Boolean get() = kind == "levelup" && reqs.isNotEmpty() && reqs.all { it.met == true }
}

/**
 * Datos de especies y evoluciones (todo por reflexión tolerante, como CobblemonBridge).
 */
object SpeciesBridge {
    private const val SPECIES = "com.cobblemon.mod.common.api.pokemon.PokemonSpecies"
    private const val RENDERABLE = "com.cobblemon.mod.common.pokemon.RenderablePokemon"
    private val renderables = HashMap<String, Any?>()
    private var warned = false

    private fun api() = Reflect.kotlinObject(SPECIES)

    private fun normalize(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

    fun species(name: String): Any? {
        val api = api() ?: return null
        val n = normalize(name)
        return Reflect.call(api, "getByName", n)
            ?: net.minecraft.resources.ResourceLocation.tryParse("cobblemon:$n")?.let { Reflect.call(api, "getByIdentifier", it) }
    }

    fun find(name: String): SpeciesRef? = safe {
        val s = species(name) ?: return@safe null
        SpeciesRef(
            id = normalize(Reflect.string(s, "name") ?: name),
            name = Reflect.string(s, "translatedName", "name") ?: name,
            primaryType = Reflect.string(Reflect.get(s, "primaryType"), "name")?.lowercase(),
            secondaryType = Reflect.string(Reflect.get(s, "secondaryType"), "name")?.lowercase(),
        )
    }

    /** RenderablePokemon de una especie (para dibujar modelos sin tener el Pokémon). */
    fun renderable(speciesId: String, shiny: Boolean): Any? {
        val key = "$speciesId|$shiny"
        if (renderables.containsKey(key)) return renderables[key]
        val result = safe {
            val species = species(speciesId) ?: return@safe null
            val aspects: Set<String> = if (shiny) setOf("shiny") else emptySet()
            val cls = Class.forName(RENDERABLE)
            val ctor = cls.constructors
                .filter { c -> c.parameterTypes.none { it.name.contains("DefaultConstructorMarker") } }
                .minByOrNull { it.parameterCount } ?: return@safe null
            val args = ctor.parameterTypes.map { p ->
                when {
                    p.isInstance(species) -> species
                    Set::class.java.isAssignableFrom(p) -> aspects
                    p == ItemStack::class.java -> ItemStack.EMPTY
                    p == Integer.TYPE -> 0
                    p == java.lang.Boolean.TYPE -> false
                    else -> null
                }
            }
            ctor.newInstance(*args.toTypedArray())
        }
        renderables[key] = result
        return result
    }

    /** Estadísticas base del miembro [slot] del equipo. */
    fun baseStats(raw: Any?): Map<String, Int> = safe {
        val form = Reflect.get(raw, "form")
        val species = Reflect.get(raw, "species")
        val obj = Reflect.get(form, "baseStats") ?: Reflect.get(species, "baseStats")
        val out = LinkedHashMap<String, Int>()
        (obj as? Map<*, *>)?.forEach { (k, v) ->
            val id = (Reflect.string(k, "showdownId", "identifier") ?: k.toString()).substringAfter(':').lowercase()
            out[id] = (v as? Number)?.toInt() ?: 0
        }
        out
    } ?: emptyMap()

    // ---------------------------------------------------------------- Evoluciones

    private val ITEM_ID = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

    fun evolutionPaths(mon: MonView): List<EvoPath> = safe {
        val p = mon.raw ?: return@safe emptyList()
        val evolutions = Reflect.asList(Reflect.get(Reflect.get(p, "form"), "evolutions"))
            ?: Reflect.asList(Reflect.get(Reflect.get(p, "species"), "evolutions"))
            ?: return@safe emptyList()
        evolutions.filterNotNull().map { evo -> path(evo, mon) }
    } ?: emptyList()

    private fun path(evo: Any, mon: MonView): EvoPath {
        val cls = evo.javaClass.simpleName.lowercase()
        val kind = when {
            "levelup" in cls -> "levelup"
            "item" in cls -> "item"
            "trade" in cls -> "trade"
            "block" in cls -> "block"
            else -> cls.removeSuffix("evolution")
        }
        val resultId = Reflect.string(Reflect.get(evo, "result"), "species") ?: "?"
        val resultName = find(resultId)?.name ?: resultId.replaceFirstChar { it.uppercaseChar() }
        val reqs = ArrayList<EvoReq>()
        var itemId: String? = null
        if (kind == "item") {
            itemId = ITEM_ID.find(Reflect.get(evo, "requiredContext")?.toString() ?: "")?.value
            val name = itemId?.let { itemName(it) } ?: "?"
            reqs += EvoReq("item", Component.translatable("cobbleverseplus.evo.req.use_item", name))
        }
        if (kind == "trade") reqs += EvoReq("trade", Component.translatable("cobbleverseplus.evo.req.trade"))
        Reflect.asList(Reflect.get(evo, "requirements"))?.filterNotNull()?.forEach { reqs += requirement(it, mon) }
        return EvoPath(resultName, kind, reqs, itemId)
    }

    private fun requirement(r: Any, mon: MonView): EvoReq {
        val name = r.javaClass.simpleName.removeSuffix("Requirement")
        return when (name) {
            "Level" -> {
                val min = Reflect.int(r, "minLevel") ?: 1
                EvoReq("level", Component.translatable("cobbleverseplus.evo.req.level", min), mon.level, min, mon.level >= min)
            }
            "Friendship" -> {
                val amount = Reflect.int(r, "amount") ?: 160
                val cur = mon.friendship
                EvoReq("friendship", Component.translatable("cobbleverseplus.evo.req.friendship", amount), cur, amount, cur?.let { it >= amount })
            }
            "TimeRange" -> {
                val range = Reflect.get(r, "range")
                val day = Reflect.call(range, "contains", 6000) as? Boolean
                val night = Reflect.call(range, "contains", 18000) as? Boolean
                val time = (Minecraft.getInstance().level?.dayTime ?: 0L) % 24000L
                val now = Reflect.call(range, "contains", time.toInt()) as? Boolean
                val key = when {
                    day == true && night != true -> "cobbleverseplus.evo.req.day"
                    night == true && day != true -> "cobbleverseplus.evo.req.night"
                    else -> "cobbleverseplus.evo.req.time"
                }
                EvoReq("time", Component.translatable(key), met = now)
            }
            "HeldItem" -> {
                val id = ITEM_ID.find(Reflect.get(r, "itemCondition")?.toString() ?: r.toString())?.value
                val held = mon.heldItem?.let { net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it.item).toString() }
                EvoReq("held", Component.translatable("cobbleverseplus.evo.req.held", id?.let { itemName(it) } ?: "?"), met = id != null && held == id)
            }
            "MoveSet" -> {
                val move = Reflect.get(r, "move")
                val moveName = Reflect.string(move, "displayName", "name") ?: "?"
                val moveId = Reflect.string(move, "name")
                EvoReq("move", Component.translatable("cobbleverseplus.evo.req.move", moveName), met = mon.moves.any { it.id == moveId })
            }
            "Any" -> EvoReq("any", Component.translatable("cobbleverseplus.evo.req.any"))
            else -> {
                val amount = Reflect.int(r, "amount")
                val label = Component.translatableWithFallback(
                    "cobbleverseplus.evo.req.${name.lowercase()}",
                    name.replace(Regex("([a-z])([A-Z])"), "$1 $2") + (amount?.let { " ($it)" } ?: ""),
                    amount ?: "",
                )
                EvoReq(name.lowercase(), label)
            }
        }
    }

    private fun itemName(id: String): String {
        val rl = net.minecraft.resources.ResourceLocation.tryParse(id) ?: return id
        val item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(rl).orElse(null) ?: return id
        return ItemStack(item).hoverName.string
    }

    private inline fun <T> safe(block: () -> T?): T? = try {
        block()
    } catch (t: Throwable) {
        if (!warned) {
            warned = true
            CobbleversePlusClient.LOGGER.warn("[compat] Error leyendo especies/evoluciones (se informa una sola vez)", t)
        }
        null
    }
}
