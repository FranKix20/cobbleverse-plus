package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.DataProbe
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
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

enum class HubTab(val key: String, val available: Boolean) {
    TEAM("team", true),
    PROGRESS("progress", false),
    PROBE("probe", true),
    SETTINGS("settings", true),
}

/** Centro Cobbleverse (tecla O). Pantalla propia: no compite con REI ni con mods de inventario. */
class HubScreen(
    private val parent: Screen?,
    private var tab: HubTab = HubTab.TEAM,
) : Screen(Component.translatable("cobbleverseplus.hub.title")) {

    private val openedAt = Anim.now()
    private var lastFrame = Anim.now()
    private var frameDt = 0L
    private var offset = 0f
    private var fade = 1f

    // Layout del panel
    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0
    private val cx get() = px + 10
    private val cy get() = py + 56
    private val cw get() = pw - 20
    private val ch get() = ph - 64

    // Datos de equipo (se releen cada 500 ms, no por fotograma)
    private var party: List<MonView?>? = null
    private var partyReadAt = 0L
    private val hpShown = FloatArray(6) { -1f }
    private val hpGhost = FloatArray(6) { -1f }

    private var probeScroll = 0

    private data class SettingRow(val label: Component, val value: () -> Component, val toggle: () -> Unit)

    private val settingRows: List<SettingRow> by lazy {
        val cfg = { ConfigManager.config }
        listOf(
            SettingRow(Component.translatable("cobbleverseplus.settings.theme"),
                { Component.translatable("cobbleverseplus.theme.${cfg().theme.name.lowercase()}") },
                {
                    ConfigManager.update { theme = if (theme == ThemeStyle.ARCADE) ThemeStyle.ELEGANT else ThemeStyle.ARCADE }
                    CvpToasts.show(
                        Component.translatable("cobbleverseplus.toast.theme.title"),
                        Component.translatable("cobbleverseplus.theme.${cfg().theme.name.lowercase()}"),
                        Themes.current().accent,
                        durationMs = 2500L,
                    )
                }),
            SettingRow(Component.translatable("cobbleverseplus.settings.animations"),
                { onOff(cfg().animations) }, { ConfigManager.update { animations = !animations } }),
            SettingRow(Component.translatable("cobbleverseplus.settings.high_contrast"),
                { onOff(cfg().highContrast) }, { ConfigManager.update { highContrast = !highContrast } }),
            SettingRow(Component.translatable("cobbleverseplus.settings.sounds"),
                { onOff(cfg().alertSounds) }, { ConfigManager.update { alertSounds = !alertSounds } }),
            SettingRow(Component.translatable("cobbleverseplus.settings.probe_on_join"),
                { onOff(cfg().probeOnJoin) }, { ConfigManager.update { probeOnJoin = !probeOnJoin } }),
        )
    }

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    override fun init() {
        pw = min(430, width - 16)
        ph = min(260, height - 16)
        px = (width - pw) / 2
        py = (height - ph) / 2

        val tabs = HubTab.entries
        val gap = 4
        val tabW = (cw - gap * (tabs.size - 1)) / tabs.size
        tabs.forEachIndexed { i, t ->
            val b = ThemedButton(
                cx + i * (tabW + gap), py + 32, tabW, 16,
                labelProvider = { Component.translatable("cobbleverseplus.tab.${t.key}") },
                selected = { tab == t },
                onClick = {
                    tab = t
                    rebuildWidgets()
                },
            )
            b.active = t.available
            if (!t.available) b.setTooltip(Tooltip.create(Component.translatable("cobbleverseplus.tab.locked")))
            addRenderableWidget(b)
        }

        addRenderableWidget(
            ThemedButton(px + pw - 24, py + 6, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() })
        )

        when (tab) {
            HubTab.SETTINGS -> initSettings()
            HubTab.PROBE -> initProbe()
            else -> {}
        }
    }

    private fun initSettings() {
        settingRows.forEachIndexed { i, row ->
            addRenderableWidget(
                ThemedButton(
                    cx + cw - 120, cy + i * 24, 120, 18,
                    labelProvider = row.value,
                    accentProvider = { if (i == 0) Themes.current().accent2 else Themes.current().accent },
                    onClick = row.toggle,
                )
            )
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

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val theme = Themes.current()
        val now = Anim.now()
        frameDt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now

        val t = Anim.progress(openedAt, theme.animMs)
        val eased = if (theme.bouncy) Anim.easeOutBack(t) else Anim.easeOutCubic(t)
        offset = (1f - eased) * 18f
        fade = Anim.easeOutCubic(t)

        g.pose().pushPose()
        g.pose().translate(0f, offset, 0f)
        super.render(g, mouseX, (mouseY - offset).toInt(), partialTick)
        g.pose().popPose()
    }

    /** Se llama dentro de super.render, antes de los widgets: aquí va todo lo que queda debajo de los botones. */
    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        g.pose().pushPose()
        g.pose().translate(0f, -offset, 0f) // el fondo del juego no se desliza
        super.renderBackground(g, mouseX, mouseY, partialTick)
        g.pose().popPose()

        drawFrame(g)
        when (tab) {
            HubTab.TEAM -> drawTeam(g)
            HubTab.PROBE -> drawProbe(g)
            HubTab.SETTINGS -> drawSettings(g)
            HubTab.PROGRESS -> {}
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

    // ---------------- Equipo ----------------

    private fun drawTeam(g: GuiGraphics) {
        val theme = Themes.current()
        val now = Anim.now()
        if (now - partyReadAt > 500L) {
            party = CobblemonBridge.party()
            partyReadAt = now
        }
        val p = party
        if (p == null) {
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.team.unavailable"), px + pw / 2, cy + ch / 2 - 4, theme.textDim)
            return
        }

        val cols = 3
        val gap = 6
        val cardW = (cw - gap * (cols - 1)) / cols
        val cardH = min(84, (ch - gap) / 2)
        for (i in 0 until 6) {
            val col = i % cols
            val row = i / cols
            drawCard(g, cx + col * (cardW + gap), cy + row * (cardH + gap), cardW, cardH, p.getOrNull(i), i)
        }
    }

    private fun drawCard(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, mon: MonView?, slot: Int) {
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
        Draw.panel(g, x, y, w, h, theme, if (fainted) theme.textDim else accent, fade)
        if (theme.bouncy) g.fill(x + theme.borderWidth, y + 4, x + theme.borderWidth + 3, y + h - 4, accent)

        // Nombre (+ estrella shiny con pulso) y nivel
        val level = Component.translatable("cobbleverseplus.team.level", mon.level).string
        val nameMax = w - 16 - font.width(level)
        var nameX = x + 8
        if (mon.shiny) {
            val pulse = if (theme.animMs > 0L) 0.55f + 0.45f * Anim.pulse(1400L) else 1f
            g.drawString(font, "★", nameX, y + 7, Colors.withAlpha(theme.gold, pulse), true)
            nameX += font.width("★ ")
        }
        g.drawString(font, font.plainSubstrByWidth(mon.species, nameMax - (nameX - x - 8)), nameX, y + 7,
            if (fainted) theme.textDim else theme.text, true)
        g.drawString(font, level, x + w - 7 - font.width(level), y + 7, theme.textDim, true)

        // Tipos
        var chipX = x + 8
        mon.primaryType?.let { chipX += chip(g, chipX, y + 20, it) + 3 }
        mon.secondaryType?.let { chip(g, chipX, y + 20, it) }

        // Naturaleza / habilidad (si el cliente las tiene)
        val extra = listOfNotNull(mon.nature?.replaceFirstChar { it.uppercaseChar() }, mon.ability).joinToString(" · ")
        if (extra.isNotEmpty() && h >= 64) {
            g.drawString(font, font.plainSubstrByWidth(extra, w - 16), x + 8, y + 34, theme.textDim, false)
        }

        // HP con animación y barra fantasma
        val target = if (mon.maxHp > 0) mon.hp.toFloat() / mon.maxHp else 0f
        if (hpShown[slot] < 0f) {
            hpShown[slot] = target
            hpGhost[slot] = target
        }
        hpShown[slot] += (target - hpShown[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 120f)
        hpGhost[slot] = if (hpGhost[slot] > hpShown[slot]) {
            hpGhost[slot] + (hpShown[slot] - hpGhost[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 600f)
        } else hpShown[slot]

        val hpText = if (fainted) Component.translatable("cobbleverseplus.team.fainted").string else "${mon.hp}/${mon.maxHp}"
        g.drawString(font, hpText, x + w - 7 - font.width(hpText), y + h - 21, if (fainted) 0xFFF87171.toInt() else theme.text, true)
        g.drawString(font, "HP", x + 8, y + h - 21, theme.textDim, true)
        Draw.bar(g, x + 8, y + h - 11, w - 16, 4, hpShown[slot], hpGhost[slot], Colors.hp(hpShown[slot]))
    }

    private fun chip(g: GuiGraphics, x: Int, y: Int, type: String): Int {
        val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type.replaceFirstChar { it.uppercaseChar() })
        val w = font.width(label) + 8
        Draw.roundedRect(g, x, y, w, 11, 2, Colors.withAlpha(TypePalette.color(type), fade))
        g.drawString(font, label, x + 4, y + 2, 0xFFFFFFFF.toInt(), true)
        return w
    }

    // ---------------- Sonda ----------------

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
            // Barra de scroll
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

    // ---------------- Ajustes ----------------

    private fun drawSettings(g: GuiGraphics) {
        val theme = Themes.current()
        settingRows.forEachIndexed { i, row ->
            g.drawString(font, row.label, cx, cy + i * 24 + 5, theme.text, true)
        }
        g.drawString(font, Component.translatable("cobbleverseplus.settings.hint"), cx, cy + settingRows.size * 24 + 8, theme.textDim, false)
    }

    private fun onOff(v: Boolean): Component =
        Component.translatable(if (v) "cobbleverseplus.on" else "cobbleverseplus.off")
}
