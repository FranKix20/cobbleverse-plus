package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.DataProbe
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.CvpConfig
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.data.Natures
import io.github.frankix20.cobbleverseplus.data.Stats
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.hud.HudOverlay
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.theme.ThemeStyle
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.minecraft.Util
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.nio.file.Files
import kotlin.math.min

enum class HubTab(val key: String) {
    TEAM("team"),
    COVERAGE("coverage"),
    PROGRESS("progress"),
    PROBE("probe"),
    SETTINGS("settings"),
}

/** Centro Cobbleverse. Pantalla propia: no compite con REI ni con mods de inventario. */
class HubScreen(
    private val parent: Screen?,
    private var tab: HubTab = HubTab.TEAM,
) : Screen(Component.translatable("cobbleverseplus.hub.title")) {

    private val openedAt = Anim.now()
    private var lastFrame = Anim.now()
    private var frameDt = 0L
    private var offset = 0f
    private var fade = 1f

    // Layout
    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0
    private val cx get() = px + 10
    private val cy get() = py + 56
    private val cw get() = pw - 20
    private val ch get() = ph - 64

    // Equipo
    private var party: List<MonView?>? = null
    private var partyReadAt = 0L
    private val hpShown = FloatArray(6) { -1f }
    private val hpGhost = FloatArray(6) { -1f }
    private var selected = -1
    private var detailSince = 0L

    // Sonda
    private var probeScroll = 0

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    // ================================================================== Widgets

    override fun init() {
        pw = min(440, width - 16)
        ph = min(272, height - 16)
        px = (width - pw) / 2
        py = (height - ph) / 2

        val tabs = HubTab.entries
        val gap = 4
        val tabW = (cw - gap * (tabs.size - 1)) / tabs.size
        tabs.forEachIndexed { i, t ->
            addRenderableWidget(
                ThemedButton(
                    cx + i * (tabW + gap), py + 32, tabW, 16,
                    labelProvider = { Component.translatable("cobbleverseplus.tab.${t.key}") },
                    selected = { tab == t },
                    onClick = {
                        tab = t
                        selected = -1
                        rebuildWidgets()
                    },
                )
            )
        }
        addRenderableWidget(
            ThemedButton(px + pw - 24, py + 6, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() })
        )

        when (tab) {
            HubTab.TEAM -> if (selected >= 0) {
                addRenderableWidget(
                    ThemedButton(cx, py + ph - 24, 80, 16,
                        labelProvider = { Component.translatable("cobbleverseplus.team.back") },
                        accentProvider = { Themes.current().accent2 },
                        onClick = {
                            selected = -1
                            rebuildWidgets()
                        })
                )
            }
            HubTab.SETTINGS -> initSettings()
            HubTab.PROBE -> initProbe()
            else -> {}
        }
    }

    private class Setting(
        val labelKey: String,
        val value: (CvpConfig) -> Component,
        val toggle: CvpConfig.() -> Unit,
    )

    private fun onOff(v: Boolean): Component = Component.translatable(if (v) "cobbleverseplus.on" else "cobbleverseplus.off")

    private val settings: List<Setting> = listOf(
        Setting("theme", { Component.translatable("cobbleverseplus.theme.${it.theme.name.lowercase()}") },
            { theme = if (theme == ThemeStyle.ARCADE) ThemeStyle.ELEGANT else ThemeStyle.ARCADE }),
        Setting("animations", { onOff(it.animations) }, { animations = !animations }),
        Setting("high_contrast", { onOff(it.highContrast) }, { highContrast = !highContrast }),
        Setting("colorblind", { onOff(it.colorblind) }, { colorblind = !colorblind }),
        Setting("hud_scale", { Component.literal("${(it.hudScale * 100).toInt()}%") }, {
            val steps = listOf(0.75f, 1.0f, 1.25f, 1.5f)
            hudScale = steps[(steps.indexOfFirst { s -> s >= hudScale - 0.01f }.coerceAtLeast(0) + 1) % steps.size]
        }),
        Setting("particles", { Component.translatable("cobbleverseplus.level.${it.particleBudget}") },
            { particleBudget = (particleBudget + 1) % 3 }),
        Setting("look_card", { onOff(it.lookCard) }, { lookCard = !lookCard }),
        Setting("rare_alerts", { onOff(it.rareAlerts) }, { rareAlerts = !rareAlerts }),
        Setting("alert_shiny", { onOff(it.alertShiny) }, { alertShiny = !alertShiny }),
        Setting("alert_legendary", { onOff(it.alertLegendary) }, { alertLegendary = !alertLegendary }),
        Setting("alert_arrow", { onOff(it.alertArrow) }, { alertArrow = !alertArrow }),
        Setting("auras", { onOff(it.auras) }, { auras = !auras }),
        Setting("capture", { onOff(it.captureCelebration) }, { captureCelebration = !captureCelebration }),
        Setting("level_up", { onOff(it.levelUpAlerts) }, { levelUpAlerts = !levelUpAlerts }),
        Setting("health", { onOff(it.healthAlerts) }, { healthAlerts = !healthAlerts }),
        Setting("battle_summary", { onOff(it.battleSummary) }, { battleSummary = !battleSummary }),
        Setting("tooltips", { onOff(it.tooltips) }, { tooltips = !tooltips }),
        Setting("sounds", { onOff(it.alertSounds) }, { alertSounds = !alertSounds }),
        Setting("probe_on_join", { onOff(it.probeOnJoin) }, { probeOnJoin = !probeOnJoin }),
    )

    private fun initSettings() {
        val cols = 3
        val gap = 4
        val bw = (cw - gap * (cols - 1)) / cols
        settings.forEachIndexed { i, s ->
            val col = i % cols
            val row = i / cols
            val b = ThemedButton(
                cx + col * (bw + gap), cy + row * 22, bw, 18,
                labelProvider = {
                    Component.translatable("cobbleverseplus.settings.${s.labelKey}").append(": ").append(s.value(ConfigManager.config))
                },
                accentProvider = { if (i == 0) Themes.current().accent2 else Themes.current().accent },
                onClick = { ConfigManager.update(s.toggle) },
            )
            b.setTooltip(Tooltip.create(Component.translatable("cobbleverseplus.settings.${s.labelKey}.desc")))
            addRenderableWidget(b)
        }
    }

    private fun initProbe() {
        val y = py + ph - 26
        addRenderableWidget(
            ThemedButton(cx, y, 130, 18,
                labelProvider = { Component.translatable("cobbleverseplus.probe.run") },
                onClick = { minecraft?.let { DataProbe.run(it, announce = false) } })
        )
        val open = ThemedButton(cx + 136, y, 130, 18,
            labelProvider = { Component.translatable("cobbleverseplus.probe.open") },
            accentProvider = { Themes.current().accent2 },
            onClick = { Util.getPlatform().openFile(DataProbe.reportFile.toFile()) })
        open.active = Files.exists(DataProbe.reportFile)
        addRenderableWidget(open)
    }

    // ================================================================== Render

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val theme = Themes.current()
        val now = Anim.now()
        frameDt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now

        val t = Anim.progress(openedAt, theme.animMs)
        val eased = if (theme.bouncy) Anim.easeOutBack(t) else Anim.easeOutCubic(t)
        offset = (1f - eased) * 18f
        fade = Anim.easeOutCubic(t)

        if (now - partyReadAt > 500L) {
            party = PartyTracker.current ?: CobblemonBridge.party()
            partyReadAt = now
        }

        g.pose().pushPose()
        g.pose().translate(0f, offset, 0f)
        super.render(g, mouseX, (mouseY - offset).toInt(), partialTick)
        g.pose().popPose()
    }

    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        g.pose().pushPose()
        g.pose().translate(0f, -offset, 0f) // el fondo del juego no se desliza
        super.renderBackground(g, mouseX, mouseY, partialTick)
        g.pose().popPose()

        drawFrame(g)
        when (tab) {
            HubTab.TEAM -> if (selected >= 0) drawDetail(g) else drawTeam(g, mouseX, mouseY)
            HubTab.COVERAGE -> drawCoverage(g)
            HubTab.PROGRESS -> drawProgress(g)
            HubTab.PROBE -> drawProbe(g)
            HubTab.SETTINGS -> drawSettingsFooter(g)
        }
    }

    private fun drawFrame(g: GuiGraphics) {
        val theme = Themes.current()
        Draw.panel(g, px, py, pw, ph, theme, theme.border, fade, headerHeight = 26)

        val s = theme.titleScale
        g.pose().pushPose()
        g.pose().translate((px + 10).toFloat(), (py + 13 - 4 * s), 0f)
        g.pose().scale(s, s, 1f)
        g.drawString(font, title, 0, 0, theme.text, true)
        g.pose().popPose()

        val styleName = Component.translatable("cobbleverseplus.theme.${theme.style.name.lowercase()}").string
        val info = "v${CobbleversePlusClient.version} · $styleName"
        g.drawString(font, info, px + pw - 30 - font.width(info), py + 9, Colors.withAlpha(theme.text, 0.75f), true)
        g.fill(cx, py + 51, cx + cw, py + 52, Colors.withAlpha(theme.border, 0.5f * fade))
    }

    private fun centered(g: GuiGraphics, key: String) {
        g.drawCenteredString(font, Component.translatable(key), px + pw / 2, cy + ch / 2 - 4, Themes.current().textDim)
    }

    private fun chip(g: GuiGraphics, x: Int, y: Int, type: String): Int {
        val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type.replaceFirstChar { it.uppercaseChar() })
        val w = font.width(label) + 8
        Draw.roundedRect(g, x, y, w, 11, 2, Colors.withAlpha(TypePalette.color(type), fade))
        g.drawString(font, label, x + 4, y + 2, 0xFFFFFFFF.toInt(), true)
        return w
    }

    // ================================================================== Equipo

    private fun cardRects(): List<IntArray> {
        val cols = 3
        val gap = 6
        val cardW = (cw - gap * (cols - 1)) / cols
        val cardH = min(84, (ch - gap - 14) / 2)
        return (0 until 6).map { i ->
            intArrayOf(cx + (i % cols) * (cardW + gap), cy + (i / cols) * (cardH + gap), cardW, cardH)
        }
    }

    private fun drawTeam(g: GuiGraphics, mouseX: Int, mouseY: Int) {
        val p = party ?: return centered(g, "cobbleverseplus.team.unavailable")
        val rects = cardRects()
        val my = (mouseY - offset).toInt()
        for (i in 0 until 6) {
            val r = rects[i]
            val hovered = p.getOrNull(i) != null && mouseX in r[0] until r[0] + r[2] && my in r[1] until r[1] + r[3]
            drawCard(g, r[0], r[1], r[2], r[3], p.getOrNull(i), i, hovered)
        }
        g.drawString(font, Component.translatable("cobbleverseplus.team.hint"), cx, py + ph - 20, Themes.current().textDim, false)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (super.mouseClicked(mouseX, mouseY, button)) return true
        if (tab == HubTab.TEAM && selected < 0 && button == 0) {
            val p = party ?: return false
            val my = mouseY - offset
            cardRects().forEachIndexed { i, r ->
                if (p.getOrNull(i) != null && mouseX >= r[0] && mouseX < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                    selected = i
                    detailSince = Anim.now()
                    rebuildWidgets()
                    return true
                }
            }
        }
        return false
    }

    private fun drawCard(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, mon: MonView?, slot: Int, hovered: Boolean) {
        val theme = Themes.current()
        if (mon == null) {
            Draw.roundedRect(g, x, y, w, h, theme.radius, Colors.withAlpha(theme.panelBgAlt, 0.5f * fade))
            Draw.roundedBorder(g, x, y, w, h, theme.radius, 1, Colors.withAlpha(theme.textDim, 0.35f * fade))
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.team.empty"), x + w / 2, y + h / 2 - 4, theme.textDim)
            hpShown[slot] = -1f
            hpGhost[slot] = -1f
            return
        }

        val accent = TypePalette.color(mon.primaryType)
        val fainted = mon.hp <= 0
        val lift = if (hovered && theme.bouncy) 2 else 0
        val yy = y - lift
        Draw.panel(g, x, yy, w, h, theme, if (fainted) theme.textDim else if (hovered) theme.gold else accent, fade)
        if (theme.bouncy) g.fill(x + theme.borderWidth, yy + 4, x + theme.borderWidth + 3, yy + h - 4, accent)

        val level = Component.translatable("cobbleverseplus.team.level", mon.level).string
        var nameX = x + 8
        if (mon.shiny) {
            val pulse = if (theme.animMs > 0L) 0.55f + 0.45f * Anim.pulse(1400L) else 1f
            g.drawString(font, "★", nameX, yy + 7, Colors.withAlpha(theme.gold, pulse), true)
            nameX += font.width("★ ")
        }
        val nameMax = w - 16 - font.width(level) - (nameX - x - 8)
        g.drawString(font, font.plainSubstrByWidth(mon.species, nameMax), nameX, yy + 7, if (fainted) theme.textDim else theme.text, true)
        g.drawString(font, level, x + w - 7 - font.width(level), yy + 7, theme.textDim, true)

        var chipX = x + 8
        for (t in mon.types) chipX += chip(g, chipX, yy + 20, t) + 3

        val extra = listOfNotNull(natureName(mon.nature), mon.ability).joinToString(" · ")
        if (extra.isNotEmpty() && h >= 64) {
            g.drawString(font, font.plainSubstrByWidth(extra, w - 16), x + 8, yy + 34, theme.textDim, false)
        }

        val target = mon.hpFraction
        if (hpShown[slot] < 0f) {
            hpShown[slot] = target
            hpGhost[slot] = target
        }
        hpShown[slot] += (target - hpShown[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 120f)
        hpGhost[slot] = if (hpGhost[slot] > hpShown[slot]) {
            hpGhost[slot] + (hpShown[slot] - hpGhost[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 600f)
        } else hpShown[slot]

        val hpText = if (fainted) Component.translatable("cobbleverseplus.team.fainted").string else "${mon.hp}/${mon.maxHp}"
        g.drawString(font, hpText, x + w - 7 - font.width(hpText), yy + h - 21, if (fainted) 0xFFF87171.toInt() else theme.text, true)
        g.drawString(font, Component.translatable("cobbleverseplus.stat.hp"), x + 8, yy + h - 21, theme.textDim, true)
        Draw.bar(g, x + 8, yy + h - 11, w - 16, 4, hpShown[slot], hpGhost[slot], Colors.hp(hpShown[slot]))
    }

    private fun natureName(n: String?): String? =
        n?.let { Component.translatableWithFallback("cobbleverseplus.nature.$it", it.replaceFirstChar { c -> c.uppercaseChar() }).string }

    // ------------------------------------------------------------------ Detalle

    private fun drawDetail(g: GuiGraphics) {
        val theme = Themes.current()
        val mon = party?.getOrNull(selected) ?: run {
            selected = -1
            return
        }
        val t = Anim.easeOutCubic(Anim.progress(detailSince, theme.animMs))
        val slide = ((1f - t) * 12).toInt()
        val accent = TypePalette.color(mon.primaryType)

        // Columna izquierda
        val lx = cx - slide
        val lw = 150
        Draw.panel(g, lx, cy, lw, ch - 30, theme, if (mon.shiny) theme.gold else accent, t)
        var y = cy + 8
        val nameScale = 1.25f
        g.pose().pushPose()
        g.pose().translate((lx + 8).toFloat(), y.toFloat(), 0f)
        g.pose().scale(nameScale, nameScale, 1f)
        g.drawString(font, (if (mon.shiny) "★ " else "") + font.plainSubstrByWidth(mon.species, 100), 0, 0, if (mon.shiny) theme.gold else theme.text, true)
        g.pose().popPose()
        y += 14
        g.drawString(font, Component.translatable("cobbleverseplus.team.level", mon.level), lx + 8, y, theme.textDim, false)
        y += 12
        var chipX = lx + 8
        for (type in mon.types) chipX += chip(g, chipX, y, type) + 3
        y += 16

        val eff = Natures.effect(mon.nature)
        natureName(mon.nature)?.let { n ->
            g.drawString(font, Component.translatable("cobbleverseplus.detail.nature", n), lx + 8, y, theme.text, false)
            y += 10
            if (eff != null) {
                val up = Component.translatable("cobbleverseplus.stat.${eff.first}").string
                val down = Component.translatable("cobbleverseplus.stat.${eff.second}").string
                g.drawString(font, "▲ $up", lx + 14, y, 0xFFF87171.toInt(), false)
                g.drawString(font, "▼ $down", lx + 70, y, 0xFF60A5FA.toInt(), false)
                y += 10
            }
        }
        mon.ability?.let {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.detail.ability", it).string, lw - 16), lx + 8, y, theme.text, false)
            y += 12
        }

        g.drawString(font, "${mon.hp}/${mon.maxHp}", lx + 8, y, theme.text, false)
        y += 10
        Draw.bar(g, lx + 8, y, lw - 16, 4, mon.hpFraction, mon.hpFraction, Colors.hp(mon.hpFraction))
        y += 10

        if (mon.moves.isNotEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.detail.moves"), lx + 8, y, theme.textDim, false)
            y += 10
            for (m in mon.moves.take(4)) {
                g.fill(lx + 10, y + 1, lx + 14, y + 7, TypePalette.color(m.type))
                g.drawString(font, font.plainSubstrByWidth(m.name, lw - 30), lx + 18, y, theme.text, false)
                y += 10
            }
        }

        // Columna derecha: IVs y EVs
        val rx = cx + lw + 8 + slide
        val rw = cw - lw - 8
        Draw.panel(g, rx, cy, rw, ch - 30, theme, theme.border, t)
        var ry = cy + 8
        if (mon.ivs.isEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.detail.no_ivs"), rx + 8, ry, theme.textDim, false)
            return
        }
        val ivTotal = Stats.ORDER.sumOf { mon.ivs[it] ?: 0 }
        g.drawString(font, Component.translatable("cobbleverseplus.detail.ivs", ivTotal), rx + 8, ry, theme.accent2, true)
        val judge = Component.translatable("cobbleverseplus.judge.${Stats.judgeKey(ivTotal)}").string
        g.drawString(font, judge, rx + rw - 8 - font.width(judge), ry, theme.gold, true)
        ry += 13
        val labelW = 46
        for (stat in Stats.ORDER) {
            val v = mon.ivs[stat] ?: 0
            val labelColor = when (stat) {
                eff?.first -> 0xFFF87171.toInt()
                eff?.second -> 0xFF60A5FA.toInt()
                else -> theme.text
            }
            g.drawString(font, Component.translatable("cobbleverseplus.stat.$stat"), rx + 8, ry, labelColor, false)
            val bx = rx + 8 + labelW
            val bw = rw - 16 - labelW - 30
            val f = v / 31f
            Draw.bar(g, bx, ry + 2, bw, 5, f * t, f * t, if (v >= 31) theme.gold else Colors.mix(0xFFF87171.toInt(), 0xFF4ADE80.toInt(), f))
            val txt = if (v >= 31) "★31" else "$v"
            g.drawString(font, txt, rx + rw - 8 - font.width(txt), ry, if (v >= 31) theme.gold else theme.text, false)
            ry += 11
        }

        ry += 4
        val evTotal = Stats.ORDER.sumOf { mon.evs[it] ?: 0 }
        g.drawString(font, Component.translatable("cobbleverseplus.detail.evs", evTotal), rx + 8, ry, theme.accent2, true)
        ry += 13
        for (stat in Stats.ORDER) {
            val v = mon.evs[stat] ?: 0
            g.drawString(font, Component.translatable("cobbleverseplus.stat.$stat"), rx + 8, ry, theme.text, false)
            val bx = rx + 8 + labelW
            val bw = rw - 16 - labelW - 30
            Draw.bar(g, bx, ry + 2, bw, 5, (v / 252f) * t, (v / 252f) * t, theme.accent)
            g.drawString(font, "$v", rx + rw - 8 - font.width("$v"), ry, theme.text, false)
            ry += 11
        }
    }

    // ================================================================== Cobertura

    private fun drawCoverage(g: GuiGraphics) {
        val theme = Themes.current()
        val members = party?.filterNotNull().orEmpty()
        if (members.isEmpty()) return centered(g, "cobbleverseplus.team.unavailable")

        val cols = 6
        val gap = 4
        val tw = (cw - gap * (cols - 1)) / cols
        val th = 34
        val uncovered = ArrayList<String>()
        val shared = ArrayList<Pair<String, Int>>()

        TypeChart.TYPES.forEachIndexed { i, type ->
            val x = cx + (i % cols) * (tw + gap)
            val y = cy + (i / cols) * (th + gap)
            // Defensa: cuántos miembros sufren / resisten un ataque de este tipo
            val weak = members.count { TypeChart.multiplier(type, it.types) > 1f }
            val resist = members.count { TypeChart.multiplier(type, it.types) < 1f }
            // Ataque: ¿alguien pega súper eficaz a un Pokémon de tipo puro [type]?
            val covered = members.any { m ->
                val attacks = m.moves.mapNotNull { it.type }.ifEmpty { m.types }
                TypeChart.best(attacks, listOf(type)) > 1f
            }
            if (!covered) uncovered += type
            if (weak >= 3 && resist == 0) shared += type to weak

            val color = TypePalette.color(type)
            val danger = weak >= 3 && resist == 0
            Draw.roundedRect(g, x, y, tw, th, theme.radius, Colors.withAlpha(Colors.darken(color, 0.55f), fade))
            Draw.roundedBorder(g, x, y, tw, th, theme.radius, 1, if (danger) 0xFFF87171.toInt() else Colors.withAlpha(color, fade))
            g.fill(x + 1, y + 1, x + tw - 1, y + 12, Colors.withAlpha(color, fade))
            val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type).string
            g.drawString(font, font.plainSubstrByWidth(label, tw - 14), x + 4, y + 3, 0xFFFFFFFF.toInt(), true)
            if (covered) g.drawString(font, "✔", x + tw - 9, y + 3, 0xFFFFFFFF.toInt(), true)
            val bad = if (ConfigManager.config.colorblind) 0xFFFB923C.toInt() else 0xFFF87171.toInt()
            val good = if (ConfigManager.config.colorblind) 0xFF60A5FA.toInt() else 0xFF4ADE80.toInt()
            g.drawString(font, "▼$weak", x + 4, y + 20, if (weak > 0) bad else theme.textDim, true)
            val rs = "▲$resist"
            g.drawString(font, rs, x + tw - 4 - font.width(rs), y + 20, if (resist > 0) good else theme.textDim, true)
        }

        var y = cy + 3 * (th + gap) + 4
        g.drawString(font, Component.translatable("cobbleverseplus.coverage.legend"), cx, y, theme.textDim, false)
        y += 12
        if (shared.isNotEmpty()) {
            val names = shared.joinToString(", ") { (t, n) -> "${typeName(t)} ($n)" }
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.coverage.shared", names).string, cw), cx, y, 0xFFF87171.toInt(), false)
            y += 11
        }
        val missing = if (uncovered.isEmpty()) Component.translatable("cobbleverseplus.coverage.full").string
        else Component.translatable("cobbleverseplus.coverage.missing", uncovered.joinToString(", ") { typeName(it) }).string
        g.drawString(font, font.plainSubstrByWidth(missing, cw), cx, y, if (uncovered.isEmpty()) 0xFF4ADE80.toInt() else theme.gold, false)
        if (members.all { it.moves.isEmpty() }) {
            g.drawString(font, Component.translatable("cobbleverseplus.coverage.stab_only"), cx, y + 11, theme.textDim, false)
        }
    }

    private fun typeName(t: String) = Component.translatableWithFallback("cobbleverseplus.type.$t", t).string

    // ================================================================== Progreso

    private fun drawProgress(g: GuiGraphics) {
        val theme = Themes.current()
        val dex = CobblemonBridge.dexSummary()
        var y = cy
        if (dex == null) {
            g.drawString(font, Component.translatable("cobbleverseplus.progress.unavailable"), cx, y, theme.textDim, false)
            y += 14
        } else {
            g.drawString(font, Component.translatable("cobbleverseplus.progress.totals", dex.seen, dex.caught), cx, y, theme.accent2, true)
            y += 14
            val nameW = 52
            val half = (cw - 8) / 2
            dex.regions.forEachIndexed { i, r ->
                val col = i % 2
                val row = i / 2
                val x = cx + col * (half + 8)
                val ry = y + row * 18
                g.drawString(font, Component.translatable("cobbleverseplus.region.${r.key}"), x, ry + 1, theme.text, false)
                val bx = x + nameW
                val bw = half - nameW - 52
                Draw.bar(g, bx, ry + 3, bw, 5, r.caught.toFloat() / r.total, r.seen.toFloat() / r.total, theme.accent)
                val txt = "${r.caught}/${r.total}"
                g.drawString(font, txt, x + half - font.width(txt), ry + 1, if (r.caught >= r.total) theme.gold else theme.textDim, false)
            }
            y += ((dex.regions.size + 1) / 2) * 18 + 6
        }

        val s = StatsStore.stats
        g.fill(cx, y, cx + cw, y + 1, Colors.withAlpha(theme.border, 0.5f))
        y += 6
        val items = listOf(
            "captures" to s.captures, "shinies" to s.shiniesSeen, "legendaries" to s.legendariesSeen,
            "battles" to s.battles, "level_ups" to s.levelUps, "evolutions" to s.evolutions,
        )
        val colW = cw / 3
        items.forEachIndexed { i, (key, value) ->
            val x = cx + (i % 3) * colW
            val iy = y + (i / 3) * 22
            g.drawString(font, "$value", x, iy, theme.gold, true)
            g.drawString(font, Component.translatable("cobbleverseplus.progress.$key"), x, iy + 10, theme.textDim, false)
        }
    }

    // ================================================================== Sonda

    private val probeVisibleLines get() = (ch - 34) / 10

    private fun drawProbe(g: GuiGraphics) {
        val theme = Themes.current()
        val lines = DataProbe.lastLines
        if (lines.isEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.probe.empty"), cx, cy, theme.textDim, false)
            return
        }
        val maxLines = probeVisibleLines
        probeScroll = probeScroll.coerceIn(0, maxOf(0, lines.size - maxLines))
        lines.drop(probeScroll).take(maxLines).forEachIndexed { i, line ->
            val color = when {
                line.startsWith("■") -> theme.accent2
                line.contains("[ruta]") -> theme.gold
                else -> theme.text
            }
            g.drawString(font, font.plainSubstrByWidth(line, cw - 6), cx, cy + i * 10, color, false)
        }
        if (lines.size > maxLines) {
            val trackH = maxLines * 10
            val thumbH = maxOf(8, trackH * maxLines / lines.size)
            val thumbY = cy + (trackH - thumbH) * probeScroll / (lines.size - maxLines)
            g.fill(cx + cw - 3, cy, cx + cw - 1, cy + trackH, Colors.withAlpha(theme.border, 0.3f))
            g.fill(cx + cw - 3, thumbY, cx + cw - 1, thumbY + thumbH, theme.accent2)
            val info = "${probeScroll + 1}–${minOf(lines.size, probeScroll + maxLines)} / ${lines.size}  ⇅"
            g.drawString(font, info, cx + cw - font.width(info), py + ph - 21, theme.textDim, false)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (tab == HubTab.PROBE && scrollY != 0.0) {
            probeScroll -= if (scrollY > 0) 3 else -3
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    // ================================================================== Ajustes

    private fun drawSettingsFooter(g: GuiGraphics) {
        val rows = (settings.size + 2) / 3
        g.drawString(font, Component.translatable("cobbleverseplus.settings.hint"), cx, cy + rows * 22 + 6, Themes.current().textDim, false)
    }

    @Suppress("unused")
    private fun effColor(m: Float) = HudOverlay.effColor(m, Themes.current(), true)
}
