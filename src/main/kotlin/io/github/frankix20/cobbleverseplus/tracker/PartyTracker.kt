package io.github.frankix20.cobbleverseplus.tracker

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.fx.Effects
import io.github.frankix20.cobbleverseplus.hud.Mascot
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

/**
 * Lee el equipo cada 10 ticks y detecta cambios: capturas, subidas de nivel, evoluciones y HP bajo.
 * Todo con datos que el cliente ya tiene: no hace falta nada en el servidor.
 */
object PartyTracker {
    /** Último equipo leído (null = no disponible). */
    var current: List<MonView?>? = null
        private set

    /** Sube cada vez que cambia la composición o el nivel del equipo (para cachés). */
    var revision = 0
        private set

    private val known = HashMap<String, MonView>()
    private val lowHpWarned = HashSet<String>()
    private var teamFaintedWarned = false
    private var joinedAt = 0L
    private var lastPcSeenAt = 0L
    private var ticks = 0
    private var signature = ""
    private var anyHurt = false

    /** true mientras todo el equipo está debilitado (para la flecha al Centro Pokémon). */
    var teamDown = false
        private set

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> reset() }
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (mc.player == null) return@register
            val screen = mc.screen
            if (screen != null && screen.javaClass.simpleName.contains("PC", ignoreCase = false)) {
                lastPcSeenAt = System.currentTimeMillis()
            }
            if (++ticks % 10 == 0) poll(mc)
        }
    }

    private fun reset() {
        current = null
        known.clear()
        lowHpWarned.clear()
        teamFaintedWarned = false
        joinedAt = System.currentTimeMillis()
        signature = ""
    }

    /**
     * Pokémon "activo": el seleccionado en la barra de Cobblemon (el que sale con R).
     * Si no se puede leer la selección o esa casilla está vacía, se usa el primero con vida.
     * Se lee en cada llamada (es barato) para reaccionar al instante al cambiar de selección.
     */
    fun lead(): MonView? {
        val party = current ?: return null
        val slot = CobblemonBridge.selectedSlot()
        if (slot != null) party.getOrNull(slot)?.let { return it }
        return party.firstOrNull { it != null && it.hp > 0 }
    }

    /** Casilla del Pokémon activo (para resaltar en paneles), o -1. */
    fun leadIndex(): Int {
        val party = current ?: return -1
        val l = lead() ?: return -1
        return party.indexOf(l)
    }

    private fun poll(mc: Minecraft) {
        val party = CobblemonBridge.party() ?: return
        current = party
        val mons = party.filterNotNull().filter { it.uuid != null }

        // Registro propio de especies capturadas (complementa la Pokédex de Cobblemon)
        val newKeys = mons.mapNotNull { it.speciesKey }.filter { it !in StatsStore.stats.caughtSpecies }
        if (newKeys.isNotEmpty()) StatsStore.touch { caughtSpecies.addAll(newKeys.distinct()) }

        val sig = mons.joinToString("|") { "${it.uuid}:${it.speciesId}:${it.level}" }
        if (sig != signature) {
            signature = sig
            revision++
        }

        val now = System.currentTimeMillis()
        val warmingUp = now - joinedAt < 4000L
        val inBattle = BattleTracker.inBattle

        for (m in mons) {
            val id = m.uuid!!
            val prev = known[id]
            if (!warmingUp) {
                if (prev == null) {
                    if (now - lastPcSeenAt > 20_000L) onCaptured(mc, m)
                } else if (m.speciesId != prev.speciesId) {
                    onEvolved(mc, prev, m)
                } else if (m.level > prev.level) {
                    onLevelUp(mc, prev, m)
                }
                checkHealth(m, inBattle)
            }
            known[id] = m
        }

        if (!warmingUp && mons.isNotEmpty()) checkTeamFainted(mons, inBattle)
        teamDown = mons.isNotEmpty() && mons.all { it.hp <= 0 }
        trackHeal(mc, mons, inBattle)
    }

    private fun onCaptured(mc: Minecraft, m: MonView) {
        Mascot.cheer(3500L)
        val wishId = m.speciesId.lowercase().filter { it.isLetterOrDigit() }
        if (wishId in StatsStore.stats.wishlist) {
            StatsStore.update { wishlist.remove(wishId) }
            CvpToasts.show(
                Component.translatable("cobbleverseplus.wish.fulfilled"), Component.literal(m.species),
                Themes.current().gold, durationMs = 6000L, icon = Icons.stack("minecraft:nether_star"), special = true,
            )
        }
        StatsStore.update {
            captures++
            if (m.shiny) shinyGallery.add(0, "${m.speciesId.lowercase()}|${m.species}|${System.currentTimeMillis()}|${m.primaryType ?: ""}")
        }
        Journal.add(if (m.shiny) "shiny_capture" else "capture", "${m.species} · Nv. ${m.level}", m.primaryType)
        if (!ConfigManager.config.captureCelebration) return
        val theme = Themes.current()
        val color = if (m.shiny) theme.gold else TypePalette.color(m.primaryType)
        mc.player?.let { Effects.burst(it, color, 50, gold = m.shiny) }
        Effects.sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.2f, 0.35f)

        val perfect = m.ivs.values.count { it >= 31 }
        val parts = mutableListOf(Component.translatable("cobbleverseplus.team.level", m.level).string)
        m.nature?.let { parts += Component.translatableWithFallback("cobbleverseplus.nature.$it", it.replaceFirstChar { c -> c.uppercaseChar() }).string }
        if (perfect > 0) parts += Component.translatable("cobbleverseplus.capture.perfect", perfect).string
        CvpToasts.show(
            Component.translatable(if (m.shiny) "cobbleverseplus.capture.title_shiny" else "cobbleverseplus.capture.title", m.species),
            Component.literal(parts.joinToString(" · ")),
            color,
            durationMs = 6000L,
            sound = false,
            icon = Icons.stack(if (m.shiny) "cobblemon:ultra_ball" else "cobblemon:poke_ball"),
            special = m.shiny,
        )
    }

    private fun onLevelUp(mc: Minecraft, prev: MonView, m: MonView) {
        Mascot.cheer()
        StatsStore.update { levelUps += (m.level - prev.level) }
        if (!ConfigManager.config.levelUpAlerts) return
        mc.player?.let { Effects.spiral(it, TypePalette.color(m.primaryType)) }
        CvpToasts.show(
            Component.translatable("cobbleverseplus.levelup.title"),
            Component.translatable("cobbleverseplus.levelup.body", m.species, m.level),
            Themes.current().accent2,
            durationMs = 3500L,
            sound = false,
            icon = Icons.stack("cobblemon:rare_candy"),
        )
        Effects.sound(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.25f)
    }

    private fun onEvolved(mc: Minecraft, prev: MonView, m: MonView) {
        Mascot.cheer(4000L)
        StatsStore.update { evolutions++ }
        Journal.add("evolution", "${prev.species} → ${m.species}", m.primaryType)
        if (!ConfigManager.config.levelUpAlerts) return
        val color = TypePalette.color(m.primaryType)
        mc.player?.let { Effects.burst(it, color, 60, gold = true) }
        CvpToasts.show(
            Component.translatable("cobbleverseplus.evolution.title"),
            Component.translatable("cobbleverseplus.evolution.body", prev.species, m.species),
            Themes.current().gold,
            durationMs = 6000L,
            sound = false,
            icon = Icons.stack("cobblemon:shiny_stone"),
            special = true,
        )
        Effects.sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.4f)
    }

    private fun checkHealth(m: MonView, inBattle: Boolean) {
        val id = m.uuid ?: return
        val f = m.hpFraction
        if (f > 0.5f) lowHpWarned.remove(id)
        if (inBattle || !ConfigManager.config.healthAlerts) return
        if (m.hp > 0 && f < 0.25f && lowHpWarned.add(id)) {
            CvpToasts.show(
                Component.translatable("cobbleverseplus.health.low.title"),
                Component.translatable("cobbleverseplus.health.low.body", m.species, m.hp, m.maxHp),
                0xFFF87171.toInt(),
            )
        }
    }

    /** Si el equipo pasa de herido a curado por completo fuera de combate, guarda ese lugar. */
    private fun trackHeal(mc: Minecraft, mons: List<MonView>, inBattle: Boolean) {
        if (mons.isEmpty() || inBattle) return
        val allFull = mons.all { it.hp >= it.maxHp && it.maxHp > 0 }
        if (anyHurt && allFull) {
            val p = mc.player ?: return
            val dim = mc.level?.dimension()?.location()?.toString() ?: return
            StatsStore.update { lastHeal = "$dim|${p.blockX}|${p.blockY}|${p.blockZ}" }
        }
        anyHurt = mons.any { it.hp < it.maxHp }
    }

    private fun checkTeamFainted(mons: List<MonView>, inBattle: Boolean) {
        val allDown = mons.all { it.hp <= 0 }
        if (!allDown) {
            teamFaintedWarned = false
            return
        }
        if (inBattle || teamFaintedWarned || !ConfigManager.config.healthAlerts) return
        teamFaintedWarned = true
        CvpToasts.show(
            Component.translatable("cobbleverseplus.health.fainted.title"),
            Component.translatable("cobbleverseplus.health.fainted.body"),
            0xFFF87171.toInt(),
            durationMs = 6000L,
        )
    }
}
