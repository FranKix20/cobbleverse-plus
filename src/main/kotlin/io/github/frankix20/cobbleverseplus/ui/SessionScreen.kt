package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.config.BadgeStore
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.min

/** Foto de las estadísticas al entrar al mundo, para calcular lo que hiciste en esta sesión. */
object SessionTracker {
    var startedAt = System.currentTimeMillis()
        private set
    var base = IntArray(9)
        private set

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            startedAt = System.currentTimeMillis()
            base = current()
        }
    }

    fun current(): IntArray {
        val s = StatsStore.stats
        return intArrayOf(
            s.captures, s.shiniesSeen, s.legendariesSeen, s.battles, s.levelUps, s.evolutions,
            BadgeStore.obtained().size, s.caughtSpecies.size, s.achievements.size,
        )
    }

    fun delta(): IntArray {
        val now = current()
        return IntArray(now.size) { (now[it] - base.getOrElse(it) { 0 }).coerceAtLeast(0) }
    }
}

/** Resumen de la sesión: cifras que suben con animación y los mejores momentos del diario. */
class SessionScreen(private val parent: Screen?) : Screen(Component.translatable("cobbleverseplus.session.title")) {
    private val openedAt = Anim.now()
    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0

    override fun isPauseScreen() = false
    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    override fun init() {
        pw = min(380, width - 16)
        ph = min(250, height - 16)
        px = (width - pw) / 2
        py = (height - ph) / 2
        addRenderableWidget(ThemedButton(px + pw - 24, py + 6, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() }))
    }

    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.renderBackground(g, mouseX, mouseY, partialTick)
        val theme = Themes.current()
        val t = Anim.easeOutCubic(Anim.progress(openedAt, theme.animMs))
        val slide = ((1f - (if (theme.bouncy) Anim.easeOutBack(Anim.progress(openedAt, theme.animMs)) else t)) * 20).toInt()
        val y0 = py + slide
        Draw.panel(g, px, y0, pw, ph, theme, theme.gold, t, headerHeight = 26)
        if (theme.animMs > 0L) Draw.glint(g, px, y0, pw, 26, 3500L, 0x40FFFFFF)
        g.pose().pushPose()
        g.pose().translate((px + 10).toFloat(), (y0 + 13 - 4 * theme.titleScale), 0f)
        g.pose().scale(theme.titleScale, theme.titleScale, 1f)
        g.drawString(font, title, 0, 0, theme.text, true)
        g.pose().popPose()

        val minutes = (System.currentTimeMillis() - SessionTracker.startedAt) / 60000L
        val dur = Component.translatable("cobbleverseplus.session.duration", minutes / 60, minutes % 60).string
        g.drawString(font, dur, px + pw - 30 - font.width(dur), y0 + 9, theme.text, true)

        val d = SessionTracker.delta()
        val tiles = listOf(
            Triple("captures", d[0], "cobblemon:poke_ball"), Triple("shinies", d[1], "minecraft:glowstone_dust"),
            Triple("legendaries", d[2], "minecraft:nether_star"), Triple("battles", d[3], "minecraft:iron_sword"),
            Triple("level_ups", d[4], "cobblemon:rare_candy"), Triple("evolutions", d[5], "cobblemon:fire_stone"),
            Triple("badges", d[6], "minecraft:gold_ingot"), Triple("species", d[7], "minecraft:book"),
            Triple("achievements", d[8], "minecraft:experience_bottle"),
        )
        val cols = 3
        val tw = (pw - 20 - 8) / cols
        tiles.forEachIndexed { i, (key, value, icon) ->
            val r = if (theme.animMs > 0L) Anim.easeOutBack(Anim.progress(openedAt + 120L + i * 60L, 300L)) else 1f
            val x = px + 10 + (i % cols) * (tw + 4)
            val y = y0 + 34 + (i / cols) * 32
            g.pose().pushPose()
            g.pose().translate((x + tw / 2).toFloat(), (y + 14).toFloat(), 0f)
            g.pose().scale(r, r, 1f)
            g.pose().translate(-(tw / 2).toFloat(), -14f, 0f)
            val highlight = value > 0
            Draw.roundedRect(g, 0, 0, tw, 28, theme.radius, if (highlight) Colors.mix(theme.panelBgAlt, theme.gold, 0.15f) else theme.panelBgAlt)
            if (highlight) Draw.roundedBorder(g, 0, 0, tw, 28, theme.radius, 1, Colors.withAlpha(theme.gold, 0.6f))
            g.renderItem(Icons.stack(icon), 5, 6)
            val v = "${Anim.countUp(value, openedAt + 200L + i * 60L, 900L)}"
            g.drawString(font, v, 26, 4, if (highlight) theme.gold else theme.textDim, true)
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.session.$key").string, tw - 30), 26, 15, theme.textDim, false)
            g.pose().popPose()
        }

        // Mejores momentos (entradas del diario de esta sesión)
        var y = y0 + 34 + 3 * 32 + 6
        g.drawString(font, Component.translatable("cobbleverseplus.session.highlights"), px + 10, y, theme.accent2, true)
        y += 12
        val fmt = SimpleDateFormat("HH:mm")
        val moments = Journal.entries.filter { it.time >= SessionTracker.startedAt }.take(6)
        if (moments.isEmpty()) g.drawString(font, Component.translatable("cobbleverseplus.session.none"), px + 10, y, theme.textDim, false)
        for ((i, e) in moments.withIndex()) {
            val r = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(openedAt + 600L + i * 80L, 250L)) else 1f
            val x = px + 10 + ((1f - r) * 14).toInt()
            val color = e.type?.let { TypePalette.color(it) } ?: theme.accent
            g.fill(x, y + 1, x + 3, y + 8, color)
            val label = Component.translatable("cobbleverseplus.journal.${e.kind}").string + " · " + e.text
            g.drawString(font, font.plainSubstrByWidth(label, pw - 70), x + 7, y, theme.text, false)
            val tm = fmt.format(Date(e.time))
            g.drawString(font, tm, px + pw - 10 - font.width(tm), y, theme.textDim, false)
            y += 11
        }
    }
}
