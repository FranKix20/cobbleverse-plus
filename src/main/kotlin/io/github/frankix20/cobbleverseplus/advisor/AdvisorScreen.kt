package io.github.frankix20.cobbleverseplus.advisor

import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.data.Natures
import io.github.frankix20.cobbleverseplus.data.Stats
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.ThemedButton
import io.github.frankix20.cobbleverseplus.ui.theme.Theme
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.math.min

/** Asesor de equipo: eliges un Pokémon y ves cómo mejorarlo (movimientos, objeto, naturaleza, EVs). */
class AdvisorScreen(private val parent: Screen?, private var slot: Int = 0) :
    Screen(Component.translatable("cobbleverseplus.advisor.title")) {

    private val openedAt = Anim.now()
    private var shownAt = Anim.now()
    private var advice: Advice? = null
    private var party: List<MonView?> = emptyList()

    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0

    override fun isPauseScreen(): Boolean = false
    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    override fun init() {
        pw = min(480, width - 16)
        ph = min(284, height - 16)
        px = (width - pw) / 2
        py = (height - ph) / 2
        party = PartyTracker.current.orEmpty()
        if (party.getOrNull(slot) == null) slot = party.indexOfFirst { it != null }.coerceAtLeast(0)

        party.forEachIndexed { i, m ->
            if (m == null) return@forEachIndexed
            addRenderableWidget(
                ThemedButton(
                    px + 8, py + 34 + i * 24, 92, 20,
                    labelProvider = { Component.literal(m.species) },
                    accentProvider = { TypePalette.color(m.primaryType) },
                    selected = { slot == i },
                    icon = Icons.stack(if (m.shiny) "cobblemon:ultra_ball" else "cobblemon:poke_ball"),
                    alignLeft = true,
                    onClick = { select(i) },
                )
            )
        }
        addRenderableWidget(ThemedButton(px + pw - 24, py + 6, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() }))
        addRenderableWidget(
            ThemedButton(
                px + 8, py + ph - 24, 92, 16,
                labelProvider = {
                    val a = advice
                    val set = a?.mon?.uuid?.let { StatsStore.stats.evGoals[it] } == a?.evTarget
                    Component.translatable(if (a != null && set) "cobbleverseplus.advisor.ev_goal_set" else "cobbleverseplus.advisor.ev_goal")
                },
                accentProvider = { Themes.current().accent2 },
                onClick = {
                    val a = advice
                    val id = a?.mon?.uuid
                    if (a != null && id != null) {
                        StatsStore.update { evGoals[id] = a.evTarget.toMutableMap() }
                        CvpToasts.show(
                            Component.translatable("cobbleverseplus.advisor.ev_goal_set"), Component.literal(a.mon.species),
                            Themes.current().accent2, icon = Icons.stack("cobblemon:power_anklet"),
                        )
                    }
                },
            )
        )
        if (advice == null) select(slot)
    }

    private fun select(i: Int) {
        val mon = party.getOrNull(i) ?: return
        slot = i
        advice = AdvisorEngine.analyze(i, mon, party.filterNotNull())
        shownAt = Anim.now()
    }

    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.renderBackground(g, mouseX, mouseY, partialTick)
        val theme = Themes.current()
        val t = Anim.easeOutCubic(Anim.progress(openedAt, theme.animMs))
        Draw.panel(g, px, py, pw, ph, theme, theme.border, t, headerHeight = 26)
        g.pose().pushPose()
        g.pose().translate((px + 10).toFloat(), (py + 13 - 4 * theme.titleScale), 0f)
        g.pose().scale(theme.titleScale, theme.titleScale, 1f)
        g.drawString(font, title, 0, 0, theme.text, true)
        g.pose().popPose()

        val a = advice
        if (a == null) {
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.team.unavailable"), px + pw / 2, py + ph / 2, theme.textDim)
            return
        }
        drawAdvice(g, theme, a)
    }

    /** Aparición escalonada de cada sección. */
    private fun reveal(index: Int): Float {
        val theme = Themes.current()
        if (theme.animMs == 0L) return 1f
        return Anim.easeOutCubic(Anim.progress(shownAt + index * 70L, 260L))
    }

    private fun drawAdvice(g: GuiGraphics, theme: Theme, a: Advice) {
        val x0 = px + 108
        val w = pw - 116
        var y = py + 34
        val mon = a.mon

        // ---- Cabecera: nombre, rol y puntaje
        val r0 = reveal(0)
        val slide0 = ((1f - r0) * 10).toInt()
        Draw.panel(g, x0 + slide0, y, w, 38, theme, TypePalette.color(mon.primaryType), r0)
        g.drawString(font, mon.species, x0 + 8 + slide0, y + 6, theme.text, true)
        var cx = x0 + 8 + slide0
        for (t in mon.types) cx += Icons.typeChip(g, cx, y + 19, t, r0) + 3
        val roleText = listOfNotNull(
            Component.translatable(if (a.role.physical) "cobbleverseplus.advisor.role.physical" else "cobbleverseplus.advisor.role.special").string,
            if (a.role.fast) Component.translatable("cobbleverseplus.advisor.role.fast").string else null,
            if (a.role.bulky) Component.translatable("cobbleverseplus.advisor.role.bulky").string else null,
        ).joinToString(" · ")
        g.drawString(font, roleText, cx + 4, y + 21, theme.textDim, false)

        // Puntaje con contador y barra antes/después
        val gx = x0 + w - 120
        val now = Anim.countUp(a.scoreNow, shownAt + 150L)
        val after = Anim.countUp(a.scoreAfter, shownAt + 400L)
        g.drawString(font, Component.translatable("cobbleverseplus.advisor.score"), gx, y + 5, theme.textDim, false)
        g.pose().pushPose()
        g.pose().translate(gx.toFloat(), (y + 15).toFloat(), 0f)
        g.pose().scale(1.5f, 1.5f, 1f)
        g.drawString(font, "$now", 0, 0, scoreColor(now), true)
        g.pose().popPose()
        g.drawString(font, "→ $after", gx + 34, y + 19, theme.gold, true)
        Draw.bar(g, gx, y + 30, 112, 4, now / 100f, after / 100f, scoreColor(now))
        y += 44

        // ---- Columna izquierda: naturaleza, EVs, objeto
        val colW = (w - 6) / 2
        val r1 = reveal(1)
        val lx = x0 + ((1f - r1) * -10).toInt()
        Draw.panel(g, lx, y, colW, 158, theme, theme.border, r1)
        var ly = y + 6
        section(g, theme, lx + 6, ly, "cobbleverseplus.advisor.nature")
        ly += 12
        val nowNat = natureName(mon.nature)
        val bestNat = natureName(a.natureBest)
        val natOk = mon.nature.equals(a.natureBest, ignoreCase = true)
        g.drawString(font, nowNat, lx + 8, ly, if (natOk) 0xFF4ADE80.toInt() else theme.text, false)
        if (!natOk) {
            g.drawString(font, "→", lx + 12 + font.width(nowNat), ly, theme.textDim, false)
            g.drawString(font, bestNat, lx + 24 + font.width(nowNat), ly, theme.gold, true)
        } else {
            g.drawString(font, "✔", lx + colW - 14, ly, 0xFF4ADE80.toInt(), true)
        }
        ly += 10
        Natures.effect(a.natureBest)?.let { (up, down) ->
            g.drawString(font, "▲ ${stat(up)}  ▼ ${stat(down)}", lx + 8, ly, theme.textDim, false)
        }
        ly += 14

        section(g, theme, lx + 6, ly, "cobbleverseplus.advisor.evs")
        ly += 12
        for (s in Stats.ORDER) {
            val cur = mon.evs[s] ?: 0
            val target = a.evTarget[s] ?: 0
            g.drawString(font, stat(s), lx + 8, ly, if (target >= 252) theme.gold else theme.textDim, false)
            val bx = lx + 46
            val bw = colW - 84
            Draw.bar(g, bx, ly + 2, bw, 4, cur / 252f * r1, target / 252f, if (cur >= target && target > 0) 0xFF4ADE80.toInt() else theme.accent)
            g.drawString(font, "$cur/$target", lx + colW - 6 - font.width("$cur/$target"), ly, theme.text, false)
            ly += 10
        }
        ly += 6

        section(g, theme, lx + 6, ly, "cobbleverseplus.advisor.item")
        ly += 12
        mon.heldItem?.let { Icons.item(g, it, (lx + 8).toFloat(), ly.toFloat(), 1f) }
            ?: g.drawString(font, "—", lx + 12, ly + 4, theme.textDim, false)
        a.itemBest?.let { best ->
            g.drawString(font, "→", lx + 28, ly + 4, theme.textDim, false)
            Icons.item(g, Icons.stack(best), (lx + 38).toFloat(), ly.toFloat(), 1f)
            g.drawString(font, font.plainSubstrByWidth(Icons.stack(best).hoverName.string, colW - 64), lx + 58, ly, theme.gold, true)
            a.itemReasonKey?.let {
                g.drawString(font, font.plainSubstrByWidth(Component.translatable(it).string, colW - 64), lx + 58, ly + 10, theme.textDim, false)
            }
        }

        // ---- Columna derecha: movimientos
        val r2 = reveal(2)
        val rx = x0 + colW + 6 + ((1f - r2) * 10).toInt()
        Draw.panel(g, rx, y, colW, 158, theme, theme.border, r2)
        var ry = y + 6
        section(g, theme, rx + 6, ry, "cobbleverseplus.advisor.moves_now")
        ry += 12
        if (a.currentMoves.isEmpty()) {
            g.drawString(font, "—", rx + 8, ry, theme.textDim, false)
            ry += 10
        }
        for (m in a.currentMoves.take(4)) {
            moveRow(g, theme, rx + 6, ry, colW - 12, m, false)
            ry += 12
        }
        ry += 4
        section(g, theme, rx + 6, ry, "cobbleverseplus.advisor.moves_best")
        ry += 12
        if (!a.hasLearnset) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.advisor.no_learnset").string, colW - 12), rx + 8, ry, theme.textDim, false)
        }
        for ((i, m) in a.suggestedMoves.withIndex()) {
            val ri = reveal(3 + i)
            moveRow(g, theme, rx + 6 + ((1f - ri) * 8).toInt(), ry, colW - 12, m, true)
            ry += 12
        }

        // ---- Consejos de equipo
        var ty = y + 164
        val r3 = reveal(7)
        for (tip in a.tips.take(2)) {
            g.drawString(font, font.plainSubstrByWidth("• " + tip.string, w), x0, ty, Colors.withAlpha(theme.textDim, r3.coerceAtLeast(0.1f)), false)
            ty += 10
        }
    }

    private fun moveRow(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, m: MoveScore, suggestion: Boolean) {
        m.type?.let { Icons.typeChip(g, x, y, it, compact = true) }
        val tag = when {
            !suggestion -> null
            m.source == "level" && m.level != null -> Component.translatable("cobbleverseplus.advisor.src.level", m.level).string
            m.source != null -> Component.translatable("cobbleverseplus.advisor.src.${m.source}").string
            else -> null
        }
        val tagW = tag?.let { font.width(it) + 4 } ?: 0
        val power = if (m.power > 0) "${m.power.toInt()}" else "—"
        val nameColor = if (suggestion && m.isNew) theme.gold else theme.text
        g.drawString(font, font.plainSubstrByWidth(m.name, w - 40 - tagW), x + 14, y + 2, nameColor, suggestion && m.isNew)
        g.drawString(font, power, x + w - tagW - font.width(power), y + 2, theme.textDim, false)
        tag?.let { g.drawString(font, it, x + w - font.width(it), y + 2, theme.accent2, false) }
    }

    private fun section(g: GuiGraphics, theme: Theme, x: Int, y: Int, key: String) {
        g.drawString(font, Component.translatable(key), x, y, theme.accent2, true)
    }

    private fun scoreColor(v: Int): Int = when {
        v >= 80 -> 0xFF4ADE80.toInt()
        v >= 55 -> 0xFFFACC15.toInt()
        else -> 0xFFF87171.toInt()
    }

    private fun stat(s: String) = Component.translatable("cobbleverseplus.stat.$s").string
    private fun natureName(n: String?) =
        n?.let { Component.translatableWithFallback("cobbleverseplus.nature.$it", it).string } ?: "?"
}
