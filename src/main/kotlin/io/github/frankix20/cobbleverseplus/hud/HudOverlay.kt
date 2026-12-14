package io.github.frankix20.cobbleverseplus.hud

import com.mojang.math.Axis
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.WorldMonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.data.SpecialSpecies
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.tracker.BallAdvisor
import io.github.frankix20.cobbleverseplus.tracker.BattleTracker
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.tracker.ProgressTracker
import io.github.frankix20.cobbleverseplus.tracker.WorldScanner
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.Icons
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

/** Todo lo que el mod dibuja sobre el juego. */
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

        // Resplandor de bordes al aparecer un legendario (sin escalar)
        WorldScanner.alerts.firstOrNull { it.kind != "shiny" && it.kind != "hunt" }?.let {
            val age = System.currentTimeMillis() - it.createdAt
            if (age < 2500L && theme.animMs > 0L) {
                val k = (1f - age / 2500f) * (0.6f + 0.4f * Anim.pulse(500L))
                Draw.edgeGlow(g, g.guiWidth(), g.guiHeight(), it.color, k)
            }
        }

        g.pose().pushPose()
        g.pose().scale(scale, scale, 1f)
        val w = (g.guiWidth() / scale).toInt()
        val h = (g.guiHeight() / scale).toInt()

        if (mc.screen == null) {
            WorldScanner.lookTarget?.let { drawLookCard(g, mc, theme, it, w, h) } ?: run { cardTargetId = -1 }
            drawAlertArrows(g, mc, theme, w, h)
            drawHuntBadge(g, mc, theme)
            Mascot.render(g, w, h)
            drawHealArrow(g, mc, theme, w, h)
        }
        BattleAssistant.renderHud(g, w, h)
        drawBattleSummary(g, mc, theme, w)
        g.pose().popPose()

        drawMedalCelebration(g, mc, theme)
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
        if (cardStatusKey == null || Anim.now() - cardStatusAt > 500L) {
            cardStatusKey = CobblemonBridge.dexStatus(m.speciesKey) ?: "UNKNOWN"
            cardStatusAt = Anim.now()
        }

        val special = SpecialSpecies.classify(m.speciesId, m.labels)
        val lead = PartyTracker.lead()
        val ball = if (cfg.ballAdvice && m.wild != false) BallAdvisor.recommend(m, cardStatusKey) else null
        val cardW = 168
        var cardH = 34
        if (lead != null) cardH += 14
        if (ball != null) cardH += 18
        val evLine = cfg.evHelper && m.evYield.isNotEmpty()
        if (evLine) cardH += 12
        val x = w / 2 + 14
        val y = h / 2 + 6 + ((1f - t) * 6).toInt()
        val accent = if (m.shiny) theme.gold else TypePalette.color(m.primaryType)
        Draw.panel(g, x, y, cardW, cardH, theme, accent, t)
        if (t < 0.35f) return
        if (m.shiny && theme.animMs > 0L) Draw.glint(g, x, y, cardW, cardH, 2200L, 0x40FFFFFF)

        // Nombre, género y nivel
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

        // Tipos + estado
        var cx = x + 7
        for (type in m.types) cx += Icons.typeChip(g, cx, y + 18, type) + 3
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

        var ly = y + 33
        // Efectividad contra tu líder
        if (lead != null) {
            val attackTypes = lead.moves.mapNotNull { it.type }.ifEmpty { lead.types }
            val offense = TypeChart.best(attackTypes, m.types)
            val defense = TypeChart.best(m.types, lead.types)
            g.fill(x + 6, ly - 3, x + cardW - 6, ly - 2, Colors.withAlpha(theme.border, 0.35f))
            val a = Component.translatable("cobbleverseplus.look.offense", font.plainSubstrByWidth(lead.species, 52)).string
            g.drawString(font, a, x + 7, ly + 2, theme.textDim, false)
            g.drawString(font, TypeChart.label(offense), x + 10 + font.width(a), ly + 2, effColor(offense, theme, good = true), true)
            val d = Component.translatable("cobbleverseplus.look.defense").string
            val dl = TypeChart.label(defense)
            val dx = x + cardW - 7 - font.width(dl)
            g.drawString(font, dl, dx, ly + 2, effColor(defense, theme, good = false), true)
            g.drawString(font, d, dx - 3 - font.width(d), ly + 2, theme.textDim, false)
            ly += 14
        }

        // EVs que da al derrotarlo (y si sirven para la meta de tu líder)
        if (evLine) {
            val goal = lead?.uuid?.let { StatsStore.stats.evGoals[it] }
            val parts = m.evYield.entries.joinToString("  ") { (s, v) -> "+$v ${Component.translatable("cobbleverseplus.stat.$s").string}" }
            g.drawString(font, Component.translatable("cobbleverseplus.look.evs", parts), x + 7, ly + 1, theme.accent2, false)
            if (goal != null && lead != null) {
                val useful = m.evYield.keys.any { s -> (lead.evs[s] ?: 0) < (goal[s] ?: 0) }
                val tag = Component.translatable(if (useful) "cobbleverseplus.look.ev_useful" else "cobbleverseplus.look.ev_not").string
                g.drawString(font, tag, x + cardW - 7 - font.width(tag), ly + 1, if (useful) 0xFF4ADE80.toInt() else theme.textDim, true)
            }
            ly += 12
        }

        // Poké Ball recomendada
        if (ball != null) {
            g.fill(x + 6, ly - 1, x + cardW - 6, ly, Colors.withAlpha(theme.border, 0.35f))
            Icons.item(g, Icons.stack(ball.id), (x + 6).toFloat(), (ly + 1).toFloat(), 1f)
            val reason = Component.translatable(ball.reasonKey).string
            g.drawString(font, font.plainSubstrByWidth(Icons.stack(ball.id).hoverName.string, 80), x + 25, ly + 2, theme.text, true)
            g.drawString(font, font.plainSubstrByWidth(reason, cardW - 32), x + 25, ly + 11, if (ball.owned) theme.textDim else 0xFFFB923C.toInt(), false)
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

    // ---------------------------------------------------------------- Flechas y objetivo

    private fun drawAlertArrows(g: GuiGraphics, mc: Minecraft, theme: Theme, w: Int, h: Int) {
        val player = mc.player ?: return
        if (WorldScanner.alerts.isEmpty()) return
        val font = mc.font
        val cx = w / 2f
        val cy = h / 2f
        val pulse = if (theme.animMs > 0L) 0.6f + 0.4f * Anim.pulse(900L) else 1f
        val bob = if (theme.animMs > 0L) Anim.pulse(700L) * 3f else 0f
        for ((i, alert) in WorldScanner.alerts.withIndex()) {
            val e = alert.mon.entity
            val dx = e.x - player.x
            val dz = e.z - player.z
            val targetYaw = Math.toDegrees(atan2(-dx, dz)).toFloat()
            val rel = Mth.wrapDegrees(targetYaw - player.yRot)
            val rad = Math.toRadians(rel.toDouble())
            val radius = 44f + i * 12f + bob
            val ax = cx + (sin(rad) * radius).toFloat()
            val ay = cy - (cos(rad) * radius).toFloat()

            g.pose().pushPose()
            g.pose().translate(ax, ay, 0f)
            g.pose().mulPose(Axis.ZP.rotationDegrees(rel))
            g.pose().scale(1.6f, 1.6f, 1f)
            g.drawString(font, "▲", -font.width("▲") / 2, -4, Colors.withAlpha(alert.color, pulse), true)
            g.pose().popPose()

            val dist = "${player.distanceTo(e).toInt()}m"
            g.drawString(font, dist, (ax - font.width(dist) / 2f).toInt(), (ay + 8).toInt(), theme.text, true)
        }
    }

    private fun drawHuntBadge(g: GuiGraphics, mc: Minecraft, theme: Theme) {
        val target = StatsStore.stats.huntTarget ?: return
        val font = mc.font
        val count = StatsStore.stats.encounters[target] ?: 0
        val label = Component.translatable("cobbleverseplus.hunt.badge", target.replaceFirstChar { it.uppercaseChar() }, count).string
        val w = font.width(label) + 28
        Draw.panel(g, 4, 4, w, 20, theme, theme.accent2, 1f)
        Icons.item(g, Icons.stack("minecraft:spyglass"), 7f, 6f, 1f)
        g.drawString(font, label, 25, 10, theme.text, true)
    }

    /** Flecha hacia el último lugar donde curaste al equipo, mientras todo el equipo esté debilitado. */
    private fun drawHealArrow(g: GuiGraphics, mc: Minecraft, theme: Theme, w: Int, h: Int) {
        if (!ConfigManager.config.healReturn || !PartyTracker.teamDown) return
        val player = mc.player ?: return
        val parts = StatsStore.stats.lastHeal?.split('|') ?: return
        if (parts.size < 4) return
        val dim = mc.level?.dimension()?.location()?.toString() ?: return
        if (parts[0] != dim) return
        val tx = parts[1].toDoubleOrNull() ?: return
        val tz = parts[3].toDoubleOrNull() ?: return
        val dx = tx + 0.5 - player.x
        val dz = tz + 0.5 - player.z
        val dist = kotlin.math.sqrt(dx * dx + dz * dz).toInt()
        val rel = Mth.wrapDegrees(Math.toDegrees(atan2(-dx, dz)).toFloat() - player.yRot)
        val rad = Math.toRadians(rel.toDouble())
        val radius = 58f
        val ax = w / 2f + (sin(rad) * radius).toFloat()
        val ay = h / 2f - (cos(rad) * radius).toFloat()
        val font = mc.font
        val color = 0xFFF472B6.toInt()
        val pulse = if (theme.animMs > 0L) 0.6f + 0.4f * Anim.pulse(800L) else 1f
        g.pose().pushPose()
        g.pose().translate(ax, ay, 0f)
        g.pose().mulPose(Axis.ZP.rotationDegrees(rel))
        g.pose().scale(1.6f, 1.6f, 1f)
        g.drawString(font, "▲", -font.width("▲") / 2, -4, Colors.withAlpha(color, pulse), true)
        g.pose().popPose()
        val label = Component.translatable("cobbleverseplus.heal.arrow", dist).string
        g.drawString(font, label, (ax - font.width(label) / 2f).toInt(), (ay + 8).toInt(), color, true)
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
        val slide = if (theme.animMs > 0L) ((1f - Anim.easeOutBack((age / 400f).coerceIn(0f, 1f))) * -20).toInt() else 0
        val lines = s.lines.take(6)
        val title = Component.translatable("cobbleverseplus.battle.summary").string
        val width = maxOf(font.width(title), lines.maxOf { font.width(it.species) + 20 + font.width(it.text) }) + 20
        val height = 22 + lines.size * 12
        val x = (w - width) / 2
        val y = 6 + slide
        Draw.panel(g, x, y, width, height, theme, theme.accent2, alpha, headerHeight = 17)
        if (alpha < 0.3f) return
        g.drawString(font, title, x + 10, y + 5, theme.text, true)
        lines.forEachIndexed { i, l ->
            val ly = y + 21 + i * 12
            l.type?.let { Icons.typeChip(g, x + 8, ly - 1, it, compact = true) }
            g.drawString(font, l.species, x + 23, ly + 1, theme.text, true)
            g.drawString(font, l.text, x + 23 + font.width(l.species) + 8, ly + 1, theme.gold, false)
        }
    }

    // ---------------------------------------------------------------- Medalla obtenida

    private fun drawMedalCelebration(g: GuiGraphics, mc: Minecraft, theme: Theme) {
        val (stack, start) = ProgressTracker.celebration ?: return
        val age = System.currentTimeMillis() - start
        val w = g.guiWidth()
        val h = g.guiHeight()
        val fadeIn = (age / 300f).coerceIn(0f, 1f)
        val fadeOut = ((4000L - age) / 600f).coerceIn(0f, 1f)
        val a = minOf(fadeIn, fadeOut)

        g.fill(0, 0, w, h, Colors.withAlpha(0xA0000000.toInt(), a))
        val cx = w / 2f
        val cy = h / 2f - 10

        // Rayos giratorios
        g.pose().pushPose()
        g.pose().translate(cx, cy, 0f)
        g.pose().mulPose(Axis.ZP.rotationDegrees((age / 25f) % 360f))
        for (i in 0 until 12) {
            g.pose().mulPose(Axis.ZP.rotationDegrees(30f))
            g.fill(-2, 14, 2, 80, Colors.withAlpha(theme.gold, a * 0.35f))
        }
        g.pose().popPose()

        // Medalla que cae y rebota
        val drop = Anim.easeOutBack((age / 700f).coerceIn(0f, 1f))
        val scale = 4f * drop
        Icons.item(g, stack, cx - 8 * scale, cy - 8 * scale - (1f - drop) * 40f, scale)

        val font = mc.font
        if (age > 400L && a > 0.05f) {
            val title = Component.translatable("cobbleverseplus.medal.obtained")
            g.pose().pushPose()
            g.pose().translate(cx, cy + 42, 0f)
            g.pose().scale(2f, 2f, 1f)
            g.drawCenteredString(font, title, 0, 0, Colors.withAlpha(theme.gold, a))
            g.pose().popPose()
            g.drawCenteredString(font, stack.hoverName, cx.toInt(), (cy + 64).toInt(), Colors.withAlpha(0xFFFFFFFF.toInt(), a))
        }
    }
}
