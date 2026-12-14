package io.github.frankix20.cobbleverseplus.advisor

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.LearnableMove
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.data.ItemData
import io.github.frankix20.cobbleverseplus.data.Natures
import io.github.frankix20.cobbleverseplus.data.Stats
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.ui.Icons
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

data class Role(val physical: Boolean, val fast: Boolean, val bulky: Boolean) {
    val mainStat get() = if (physical) "atk" else "spa"
    val unusedStat get() = if (physical) "spa" else "atk"
}

data class MoveScore(
    val name: String,
    val type: String?,
    val category: String,
    val power: Double,
    val score: Double,
    val source: String?,
    val level: Int?,
    val isNew: Boolean,
)

data class Advice(
    val mon: MonView,
    val role: Role,
    val hasLearnset: Boolean,
    val currentMoves: List<MoveScore>,
    val suggestedMoves: List<MoveScore>,
    val natureBest: String,
    val natureFit: Float,
    val evTarget: Map<String, Int>,
    val itemBest: String?,
    val itemReasonKey: String?,
    val scoreNow: Int,
    val scoreAfter: Int,
    val tips: List<Component>,
)

/**
 * Asesor heurístico: no es un análisis competitivo, sino sugerencias claras para la aventura,
 * calculadas con las estadísticas base, lo que puede aprender y los huecos de tu equipo.
 */
object AdvisorEngine {

    fun analyze(slot: Int, mon: MonView, team: List<MonView>): Advice {
        val data = CobblemonBridge.advisorData(slot)
        val base = data?.baseStats.orEmpty()
        val role = role(base)
        val teamGaps = uncoveredTypes(team)

        // ---- Movimientos
        val learnById = data?.learnable.orEmpty().associateBy { it.info.id }
        val current = mon.moves.map { mv ->
            val info = mv.id?.let { learnById[it]?.info } ?: mv.id?.let { CobblemonBridge.move(it) }
            val score = info?.let { score(it.power, it.accuracy, it.type, it.category, mon, role, teamGaps, 1.0) } ?: 0.0
            MoveScore(mv.name, mv.type ?: info?.type, info?.category ?: "?", info?.power ?: 0.0, score, null, null, false)
        }
        val currentIds = mon.moves.mapNotNull { it.id }.toSet()
        val candidates = data?.learnable.orEmpty()
            .filter { it.info.power > 0 && it.info.category != "status" }
            .map { lm ->
                val availability = availability(lm, mon.level)
                MoveScore(
                    lm.info.name, lm.info.type, lm.info.category, lm.info.power,
                    score(lm.info.power, lm.info.accuracy, lm.info.type, lm.info.category, mon, role, teamGaps, availability),
                    lm.source, lm.level, lm.info.id !in currentIds,
                )
            }
            .sortedByDescending { it.score }
        val suggested = pickDiverse(candidates, mon.types)

        val curSum = current.sortedByDescending { it.score }.take(4).sumOf { it.score }
        val bestSum = suggested.sumOf { it.score }
        val moveFit = when {
            bestSum <= 0.0 -> 0.7
            else -> (curSum / maxOf(curSum, bestSum)).coerceIn(0.0, 1.0)
        }

        // ---- Naturaleza
        val natureBest = bestNature(role, base)
        val natureFit = natureFit(mon.nature, natureBest, role)

        // ---- EVs
        val evTarget = evTarget(role, base)
        val evFit = if (mon.evs.isEmpty()) 0.5 else Stats.ORDER.sumOf { minOf(mon.evs[it] ?: 0, evTarget[it] ?: 0) } / 508.0

        // ---- Objeto
        val (itemBest, itemReason) = bestItem(role, mon, data?.canEvolve == true)
        val heldId = mon.heldItem?.let { BuiltInRegistries.ITEM.getKey(it.item).toString() }
        val itemFit = when {
            heldId == null -> 0.0
            heldId == itemBest -> 1.0
            heldId.substringAfter(':') in ItemData.HELD || heldId.substringAfter(':') in ItemData.TYPE_BOOSTERS -> 0.6
            else -> 0.3
        }

        val ivFit = if (mon.ivs.isEmpty()) 0.5 else Stats.ORDER.sumOf { mon.ivs[it] ?: 0 } / 186.0
        val now = (20 * ivFit + 20 * natureFit + 20 * evFit + 30 * moveFit + 10 * itemFit).roundToInt().coerceIn(0, 100)
        val after = (20 * ivFit + 20 + 20 + 30 * (if (bestSum > 0) 1.0 else moveFit) + 10).roundToInt().coerceIn(now, 100)

        return Advice(
            mon, role, data != null && data.learnable.isNotEmpty(), current, suggested, natureBest,
            natureFit.toFloat(), evTarget, itemBest, itemReason, now, after, tips(team, teamGaps),
        )
    }

    private fun role(base: Map<String, Int>): Role {
        val atk = base["atk"] ?: 0
        val spa = base["spa"] ?: 0
        val spe = base["spe"] ?: 0
        val bulk = ((base["hp"] ?: 0) + (base["def"] ?: 0) + (base["spd"] ?: 0)) / 3
        return Role(physical = atk >= spa, fast = spe >= 90, bulky = maxOf(atk, spa) < 85 && bulk >= 80)
    }

    private fun availability(lm: LearnableMove, level: Int): Double = when (lm.source) {
        "level" -> if ((lm.level ?: 0) <= level) 1.0 else 0.85
        "tm", "tutor" -> 0.95
        "egg" -> 0.7
        else -> 0.8
    }

    private fun score(
        power: Double, accuracy: Double, type: String?, category: String,
        mon: MonView, role: Role, gaps: Set<String>, availability: Double,
    ): Double {
        if (power <= 0.0 || category == "status") return 0.0
        val stab = if (type != null && type in mon.types) 1.5 else 1.0
        val catFit = when {
            category == "physical" && role.physical -> 1.0
            category == "special" && !role.physical -> 1.0
            else -> 0.6
        }
        val coverage = if (type != null && gaps.any { TypeChart.multiplier(type, listOf(it)) > 1f }) 1.15 else 1.0
        return power * (accuracy / 100.0) * stab * catFit * coverage * availability
    }

    /** Los 4 mejores con tipos distintos, priorizando al menos un ataque del propio tipo. */
    private fun pickDiverse(sorted: List<MoveScore>, ownTypes: List<String>): List<MoveScore> {
        val out = ArrayList<MoveScore>()
        sorted.firstOrNull { it.type in ownTypes }?.let { out += it }
        for (m in sorted) {
            if (out.size >= 4) break
            if (out.any { it.name == m.name || it.type == m.type }) continue
            out += m
        }
        return out.sortedByDescending { it.score }
    }

    private fun bestNature(role: Role, base: Map<String, Int>): String = when {
        role.bulky -> if ((base["def"] ?: 0) >= (base["spd"] ?: 0)) {
            if (role.physical) "impish" else "bold"
        } else {
            if (role.physical) "careful" else "calm"
        }
        role.physical -> if (role.fast) "jolly" else "adamant"
        else -> if (role.fast) "timid" else "modest"
    }

    private fun natureFit(nature: String?, best: String, role: Role): Double {
        if (nature == null) return 0.5
        if (nature.equals(best, ignoreCase = true)) return 1.0
        val eff = Natures.effect(nature) ?: return 0.6
        return when {
            eff.second == role.mainStat -> 0.2
            eff.first == role.mainStat || (role.fast && eff.first == "spe") -> if (eff.second == role.unusedStat) 0.9 else 0.7
            eff.second == role.unusedStat -> 0.6
            else -> 0.4
        }
    }

    private fun evTarget(role: Role, base: Map<String, Int>): Map<String, Int> =
        if (role.bulky) {
            val def = if ((base["def"] ?: 0) >= (base["spd"] ?: 0)) "def" else "spd"
            mapOf("hp" to 252, def to 252, role.mainStat to 4)
        } else {
            mapOf(role.mainStat to 252, "spe" to 252, "hp" to 4)
        }

    private fun bestItem(role: Role, mon: MonView, canEvolve: Boolean): Pair<String?, String?> {
        val candidates = ArrayList<Pair<String, String>>()
        if (canEvolve) candidates += "eviolite" to "eviolite"
        if (role.bulky) {
            candidates += "leftovers" to "leftovers"
            candidates += "rocky_helmet" to "rocky_helmet"
        }
        if (role.fast) candidates += "life_orb" to "life_orb"
        candidates += (if (role.physical) "choice_band" else "choice_specs") to "choice"
        mon.primaryType?.let { t -> ItemData.boosterFor(t)?.let { candidates += it to "booster" } }
        candidates += "leftovers" to "leftovers"
        val pick = candidates.firstOrNull { Icons.exists("cobblemon:${it.first}") } ?: return null to null
        return "cobblemon:${pick.first}" to "cobbleverseplus.advisor.item.${pick.second}"
    }

    fun uncoveredTypes(team: List<MonView>): Set<String> =
        TypeChart.TYPES.filter { type ->
            team.none { m -> TypeChart.best(m.moves.mapNotNull { it.type }.ifEmpty { m.types }, listOf(type)) > 1f }
        }.toSet()

    private fun tips(team: List<MonView>, gaps: Set<String>): List<Component> {
        val out = ArrayList<Component>()
        val shared = TypeChart.TYPES.filter { t ->
            team.count { TypeChart.multiplier(t, it.types) > 1f } >= 3 && team.none { TypeChart.multiplier(t, it.types) < 1f }
        }
        if (shared.isNotEmpty()) {
            out += Component.translatable("cobbleverseplus.advisor.tip.shared", shared.joinToString(", ") { typeName(it) })
        }
        if (gaps.isNotEmpty() && gaps.size <= 6) {
            out += Component.translatable("cobbleverseplus.advisor.tip.gaps", gaps.joinToString(", ") { typeName(it) })
        }
        val noItem = team.filter { it.heldItem == null }.map { it.species }
        if (noItem.isNotEmpty()) out += Component.translatable("cobbleverseplus.advisor.tip.no_item", noItem.joinToString(", "))
        return out
    }

    private fun typeName(t: String) = Component.translatableWithFallback("cobbleverseplus.type.$t", t).string
}
