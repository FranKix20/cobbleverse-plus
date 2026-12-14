package io.github.frankix20.cobbleverseplus.tracker

import io.github.frankix20.cobbleverseplus.compat.WorldMonView
import io.github.frankix20.cobbleverseplus.data.SpecialSpecies
import io.github.frankix20.cobbleverseplus.ui.Icons
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries

/** Recomendación de Poké Ball para el Pokémon apuntado. */
data class BallTip(val id: String, val reasonKey: String, val owned: Boolean)

object BallAdvisor {
    private var cacheEntity = -1
    private var cacheAt = 0L
    private var cache: BallTip? = null

    fun recommend(m: WorldMonView, dexStatus: String?): BallTip? {
        val now = System.currentTimeMillis()
        if (m.entity.id == cacheEntity && now - cacheAt < 1000L) return cache
        cacheEntity = m.entity.id
        cacheAt = now
        cache = compute(m, dexStatus)
        return cache
    }

    private fun compute(m: WorldMonView, dexStatus: String?): BallTip? {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return null
        val owned = ownedBalls()

        val candidates = ArrayList<Pair<String, String>>()
        if (SpecialSpecies.classify(m.speciesId, m.labels) == SpecialSpecies.Kind.ULTRA_BEAST) candidates += "beast_ball" to "beast"
        if (dexStatus?.contains("CAUGHT") == true) candidates += "repeat_ball" to "repeat"
        if (m.types.any { it == "water" || it == "bug" }) candidates += "net_ball" to "net"
        if (m.entity.isInWater) candidates += "dive_ball" to "dive"
        val time = level.dayTime % 24000L
        val dark = level.getMaxLocalRawBrightness(m.entity.blockPosition()) < 8
        if (time in 13000L..23000L || dark) candidates += "dusk_ball" to "dusk"
        if (m.level in 1..25) candidates += "nest_ball" to "nest"
        candidates += "quick_ball" to "quick"
        candidates += (if (m.level >= 30) "ultra_ball" else "great_ball") to "generic"

        val valid = candidates.filter { Icons.exists("cobblemon:${it.first}") }
        val best = valid.firstOrNull { it.first in owned } ?: valid.firstOrNull() ?: return null
        return BallTip("cobblemon:${best.first}", "cobbleverseplus.ball_tip.${best.second}", best.first in owned)
    }

    private fun ownedBalls(): Set<String> {
        val inv = Minecraft.getInstance().player?.inventory ?: return emptySet()
        val out = HashSet<String>()
        for (i in 0 until 36) {
            val s = inv.getItem(i)
            if (s.isEmpty) continue
            val id = BuiltInRegistries.ITEM.getKey(s.item)
            if (id.namespace == "cobblemon" && id.path.endsWith("_ball")) out += id.path
        }
        return out
    }
}
