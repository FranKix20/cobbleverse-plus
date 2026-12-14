package io.github.frankix20.cobbleverseplus.hud

import com.mojang.math.Axis
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.WorldMonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.data.SpecialSpecies
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.tracker.BattleTracker
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.tracker.WorldScanner
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.theme.Theme
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Todo lo que el mod dibuja sobre el juego: ficha al apuntar, flechas de spawn raro y resumen de combate. */
object HudOverlay {
    private var cardTargetId = -1
    private var cardSince = 0L
    private var cardStatusKey: String? = null
    private var cardStatusAt = 0L

    fun register() {
        HudRenderCallback.EVENT.register { g, _ -> render(g) }
    }

    private fun render(g: GuiGraphics) {
        val mc = Minecraft.getInstance()
        if (mc.player == null || mc.options.hideGui || mc.debugOverlay.showDebugScreen()) return
        val theme = Themes.current()
        val scale = ConfigManager.config.hudScale

        g.pose().pushPose()
        g.pose().scale(scale, scale, 1f)
        val w = (g.guiWidth() / scale).toInt()
        val h = (g.guiHeight() / scale).toInt()

        if (mc.screen == null) {
            WorldScanner.lookTarget?.let { drawLookCard(g, mc, theme, it, w, h) } ?: run { cardTargetId = -1 }
            drawAlertArrows(g, mc, theme, w, h)
        }
        drawBattleSummary(g, mc, theme, w)

        g.pose().popPose()
    }

    // ---------------------------------------------------------------- Ficha al apuntar

    private fun drawLookCard(g: GuiGraphics, mc: Minecraft, theme: Theme, m: WorldMonView, w: Int, h: Int) {
        val font = mc.font
        val cfg = ConfigManager.config
        if (m.entity.id != cardTargetId) {
            cardTargetId = m.entity.id
            cardSince = Anim.now()
            cardStatusKey = null
        }
        val t = Anim.easeOutCubic(Anim.progress(cardSince, theme.animMs))

        // Estado en la Pokédex (se consulta como mucho 2 veces por segundo)
        if (cardStatusKey == null || Anim.now() - cardStatusAt > 500L) {
            cardStatusKey = CobblemonBridge.dexStatus(m.speciesKey) ?: "UNKNOWN"
            cardStatusAt = Anim.now()
        }

        val special = SpecialSpecies.classify(m.speciesId, m.labels)
        val lead = PartyTracker.lead()
        val cardW = 156
        val cardH = if (lead != null) 52 else 40
        val x = w / 2 + 14
        val y = h / 2 + 6 + ((1f - t) * 6).toInt()
        val accent = if (m.shiny) theme.gold else TypePalette.color(m.primaryType)
        Draw.panel(g, x, y, cardW, cardH, theme, accent, t)
        if (t < 0.35f) return

        // Línea 1: nombre, género y nivel
        var nx = x + 7
        if (m.shiny) {
            g.drawString(font, "★", nx, y + 6, theme.gold, true)
            nx += font.width("★ ")
        }
        val level = Component.translatable("cobbleverseplus.team.level", m.level).string
        val gender = when (m.gender) { "male" -> " ♂"; "female" -> " ♀"; else -> "" }
        val nameMax = cardW - 14 - font.width(level) - (nx - x - 7) - font.width(gender)
        val name = font.plainSubstrByWidth(m.species, nameMax)
        g.drawString(font, name, nx, y + 6, theme.text, true)
        if (gender.isNotEmpty()) {
            val gc = if (m.gender == "male") 0xFF60A5FA.toInt() else 0xFFF472B6.toInt()
            g.drawString(font, gender, nx + font.width(name), y + 6, gc, true)
        }
        g.drawString(font, level, x + cardW - 7 - font.width(level), y + 6, theme.textDim, true)

        // Línea 2: tipos + estado Pokédex / categoría
        var cx = x + 7
        for (type in m.types) cx += typeChip(g, mc, cx, y + 18, type) + 3
        val tag: Pair<String, Int>? = when {
            special != null -> "cobbleverseplus.kind.${special.name.lowercase()}" to theme.gold
            cardStatusKey!!.contains("CAUGHT") -> "cobbleverseplus.dex.caught" to 0xFF4ADE80.toInt()
            cardStatusKey!!.contains("ENCOUNTERED") -> "cobbleverseplus.dex.seen" to theme.textDim
            cardStatusKey == "NONE" -> "cobbleverseplus.dex.new" to theme.accent2
            else -> null
        }
        tag?.let { (key, color) ->
            val s = Component.translatable(key).string
            g.drawString(font, s, x + cardW - 7 - font.width(s), y + 19, color, true)
        }

        // Línea 3: efectividad contra tu líder
        if (lead != null) {
            val attackTypes = lead.moves.mapNotNull { it.type }.ifEmpty { lead.types }
            val offense = TypeChart.best(attackTypes, m.types)
            val defense = TypeChart.best(m.types, lead.types)
            val y3 = y + 33
            g.fill(x + 6, y3 - 3, x + cardW - 6, y3 - 2, Colors.withAlpha(theme.border, 0.35f))
            val leadName = font.plainSubstrByWidth(lead.species, 52)
            val a = Component.translatable("cobbleverseplus.look.offense", leadName).string
            g.drawString(font, a, x + 7, y3 + 2, theme.textDim, false)
            val ax = x + 7 + font.width(a) + 3
            g.drawString(font, TypeChart.label(offense), ax, y3 + 2, effColor(offense, theme, good = true), true)
            val d = Component.translatable("cobbleverseplus.look.defense").string
            val dl = TypeChart.label(defense)
            val dx = x + cardW - 7 - font.width(dl)
            g.drawString(font, dl, dx, y3 + 2, effColor(defense, theme, good = false), true)
            g.drawString(font, d, dx - 3 - font.width(d), y3 + 2, theme.textDim, false)
        }
    }

    /** Color de un multiplicador. [good] = true cuando un número alto te favorece. */
    fun effColor(m: Float, theme: Theme, good: Boolean): Int {
        val cb = ConfigManager.config.colorblind
        val positive = if (cb) 0xFF60A5FA.toInt() else 0xFF4ADE80.toInt()
        val negative = if (cb) 0xFFFB923C.toInt() else 0xFFF87171.toInt()
        return when {
            m == 0f -> if (good) 0xFF9CA3AF.toInt() else positive
            m > 1f -> if (good) positive else negative
            m < 1f -> if (good) negative else positive
            else -> theme.text
        }
    }

    fun typeChip(g: GuiGraphics, mc: Minecraft, x: Int, y: Int, type: String): Int {
        val font = mc.font
        val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type.replaceFirstChar { it.uppercaseChar() })
        val w = font.width(label) + 8
        Draw.roundedRect(g, x, y, w, 11, 2, TypePalette.color(type))
        g.drawString(font, label, x + 4, y + 2, 0xFFFFFFFF.toInt(), true)
        return w
    }

    // ---------------------------------------------------------------- Flechas de spawn raro

    private fun drawAlertArrows(g: GuiGraphics, mc: Minecraft, theme: Theme, w: Int, h: Int) {
        val player = mc.player ?: return
        if (WorldScanner.alerts.isEmpty()) return
        val font = mc.font
        val cx = w / 2f
        val cy = h / 2f
        val pulse = if (theme.animMs > 0L) 0.6f + 0.4f * Anim.pulse(900L) else 1f
        for ((i, alert) in WorldScanner.alerts.withIndex()) {
            val e = alert.mon.entity
            val dx = e.x - player.x
            val dz = e.z - player.z
            val targetYaw = Math.toDegrees(atan2(-dx, dz)).toFloat()
            val rel = Mth.wrapDegrees(targetYaw - player.yRot)
            val rad = Math.toRadians(rel.toDouble())
            val radius = 44f + i * 12f
            val ax = cx + (sin(rad) * radius).toFloat()
            val ay = cy - (cos(rad) * radius).toFloat()

            g.pose().pushPose()
            g.pose().translate(ax, ay, 0f)
            g.pose().mulPose(Axis.ZP.rotationDegrees(rel))
            g.pose().scale(1.5f, 1.5f, 1f)
            g.drawString(font, "▲", -font.width("▲") / 2, -4, Colors.withAlpha(alert.color, pulse), true)
            g.pose().popPose()

            val dist = "${player.distanceTo(e).toInt()}m"
            g.drawString(font, dist, (ax - font.width(dist) / 2f).toInt(), (ay + 8).toInt(), theme.text, true)
        }
    }

    // ---------------------------------------------------------------- Resumen de combate

    private fun drawBattleSummary(g: GuiGraphics, mc: Minecraft, theme: Theme, w: Int) {
        val s = BattleTracker.summary ?: return
        val age = Anim.now() - s.createdAt
        val total = 10_000L
        if (age > total) {
            BattleTracker.clearSummary()
            return
        }
        val font = mc.font
        val alpha = when {
            age < 250L -> age / 250f
            age > total - 800L -> (total - age) / 800f
            else -> 1f
        }
        val lines = s.lines.take(6)
        val title = Component.translatable("cobbleverseplus.battle.summary").string
        val width = maxOf(font.width(title), lines.maxOf { font.width(it.species) + 8 + font.width(it.text) }) + 20
        val height = 22 + lines.size * 11
        val x = (w - width) / 2
        val y = 6
        Draw.panel(g, x, y, width, height, theme, theme.accent2, alpha)
        if (alpha < 0.3f) return
        g.drawString(font, title, x + 10, y + 7, theme.accent2, true)
        lines.forEachIndexed { i, l ->
            val ly = y + 20 + i * 11
            g.fill(x + 10, ly + 1, x + 13, ly + 8, TypePalette.color(l.type))
            g.drawString(font, l.species, x + 17, ly, theme.text, true)
            g.drawString(font, l.text, x + 17 + font.width(l.species) + 8, ly, theme.textDim, false)
        }
    }
}
