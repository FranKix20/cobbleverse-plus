package io.github.frankix20.cobbleverseplus.tracker

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.data.Stats
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.network.chat.Component

/** Una línea del resumen post-combate. */
data class SummaryLine(val species: String, val type: String?, val text: String)

data class BattleSummary(val lines: List<SummaryLine>, val createdAt: Long)

/**
 * Detecta inicio y fin de combate. Al terminar compara el equipo antes y después
 * para mostrar XP, niveles y EVs ganados.
 */
object BattleTracker {
    var inBattle = false
        private set

    var summary: BattleSummary? = null
        private set

    private var snapshot: Map<String, MonView> = emptyMap()
    private var endedAt = -1L
    private var ticks = 0

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> reset() }
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (mc.player == null || ++ticks % 5 != 0) return@register
            val active = CobblemonBridge.battleActive() ?: false
            val now = System.currentTimeMillis()

            if (active && !inBattle) {
                inBattle = true
                snapshot = PartyTracker.current.orEmpty().filterNotNull()
                    .filter { it.uuid != null }.associateBy { it.uuid!! }
                endedAt = -1L
            } else if (!active && inBattle) {
                inBattle = false
                endedAt = now
                StatsStore.update { battles++ }
            }

            // Esperar a que el servidor sincronice XP/EVs antes de comparar.
            if (endedAt > 0 && now - endedAt > 2000L) {
                endedAt = -1L
                buildSummary(now)
            }
        }
    }

    private fun reset() {
        inBattle = false
        snapshot = emptyMap()
        endedAt = -1L
        summary = null
    }

    private fun buildSummary(now: Long) {
        if (!ConfigManager.config.battleSummary) return
        val after = PartyTracker.current.orEmpty().filterNotNull()
        val lines = ArrayList<SummaryLine>()
        for (m in after) {
            val before = snapshot[m.uuid] ?: continue
            val parts = ArrayList<String>()
            if (m.level > before.level) parts += "Nv. ${before.level} → ${m.level}"
            val xp = (m.experience ?: 0) - (before.experience ?: 0)
            if (xp > 0) parts += "+$xp XP"
            val evGains = Stats.ORDER.mapNotNull { stat ->
                val d = (m.evs[stat] ?: 0) - (before.evs[stat] ?: 0)
                if (d > 0) "+$d ${Component.translatable("cobbleverseplus.stat.$stat").string}" else null
            }
            if (evGains.isNotEmpty()) parts += evGains.joinToString(" ")
            if (m.hp <= 0 && before.hp > 0) parts += Component.translatable("cobbleverseplus.team.fainted").string
            if (parts.isNotEmpty()) lines += SummaryLine(m.species, m.primaryType, parts.joinToString("  "))
        }
        summary = if (lines.isEmpty()) null else BattleSummary(lines, now)
        if (lines.isNotEmpty()) io.github.frankix20.cobbleverseplus.hud.Mascot.cheer()
    }

    fun clearSummary() {
        summary = null
    }
}
