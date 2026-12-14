package io.github.frankix20.cobbleverseplus.hud

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.MoveInfo
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.compat.Reflect
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.tracker.BattleTracker
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

/** Pokémon en combate visto desde el cliente. */
data class BattleMon(val name: String, val types: List<String>, val uuid: String?)

/**
 * Asistente de combate: panel compacto a la derecha durante el combate.
 * Muestra el tipo del rival, la efectividad de cada uno de tus movimientos (resalta el mejor)
 * y cuánto te amenaza el rival. Lee el combate del cliente de Cobblemon por reflexión.
 */
object BattleAssistant {
    private val moveCache = HashMap<String, MoveInfo?>()
    private var snapshot: Pair<BattleMon?, BattleMon?> = null to null
    private var snapshotAt = 0L
    private var shownAt = 0L

    fun register() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (!screen.javaClass.simpleName.contains("Battle")) return@register
            ScreenEvents.afterRender(screen).register { s, g, _, _, _ ->
                try {
                    render(g, s.width, s.height)
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** También se dibuja desde el HUD cuando el combate no tiene pantalla abierta. */
    fun renderHud(g: GuiGraphics, w: Int, h: Int) {
        if (Minecraft.getInstance().screen == null) render(g, w, h)
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        if (now - snapshotAt < 400L) return
        snapshotAt = now
        val battle = CobblemonBridge.battleObject()
        if (battle == null) {
            snapshot = null to null
            return
        }
        val me = Minecraft.getInstance().player?.uuid
        val sides = listOfNotNull(Reflect.get(battle, "side1"), Reflect.get(battle, "side2"))
            .ifEmpty { Reflect.asList(Reflect.get(battle, "sides"))?.filterNotNull().orEmpty() }
        fun actors(side: Any) = Reflect.asList(Reflect.get(side, "actors"))?.filterNotNull().orEmpty()
        val mySide = sides.firstOrNull { side -> actors(side).any { Reflect.get(it, "uuid") == me } }
        val otherSide = sides.firstOrNull { it !== mySide }
        fun firstActive(side: Any?): BattleMon? {
            if (side == null) return null
            for (actor in actors(side)) {
                val active = Reflect.asList(Reflect.get(actor, "activePokemon"))?.filterNotNull().orEmpty()
                for (ap in active) {
                    val bp = Reflect.get(ap, "battlePokemon") ?: continue
                    val species = Reflect.get(bp, "species")
                    val types = listOfNotNull(
                        Reflect.string(Reflect.get(species, "primaryType"), "name"),
                        Reflect.string(Reflect.get(species, "secondaryType"), "name"),
                    ).map { it.lowercase() }
                    val name = Reflect.string(bp, "displayName") ?: Reflect.string(species, "translatedName", "name") ?: "?"
                    return BattleMon(name, types, Reflect.get(bp, "uuid")?.toString())
                }
            }
            return null
        }
        if (snapshot.second == null) shownAt = Anim.now()
        snapshot = firstActive(mySide) to firstActive(otherSide)
    }

    private fun info(id: String?): MoveInfo? {
        if (id == null) return null
        if (!moveCache.containsKey(id)) moveCache[id] = CobblemonBridge.move(id)
        return moveCache[id]
    }

    private fun render(g: GuiGraphics, w: Int, h: Int) {
        if (!ConfigManager.config.battleAssistant) return
        if (!BattleTracker.inBattle && CobblemonBridge.battleObject() == null) return
        refresh()
        val (mineBattle, rival) = snapshot
        rival ?: return
        val party = PartyTracker.current.orEmpty().filterNotNull()
        val mine: MonView = party.firstOrNull { it.uuid != null && it.uuid == mineBattle?.uuid }
            ?: PartyTracker.lead() ?: return

        val theme = Themes.current()
        val font = Minecraft.getInstance().font
        val t = Anim.easeOutCubic(Anim.progress(shownAt, theme.animMs))
        val panelW = 150

        data class Row(val name: String, val type: String?, val mult: Float, val stab: Boolean, val score: Double, val status: Boolean)
        val rows = mine.moves.map { mv ->
            val mi = info(mv.id)
            val type = mv.type ?: mi?.type
            val status = mi != null && (mi.category == "status" || mi.power <= 0.0)
            val mult = if (type == null || status) 1f else TypeChart.multiplier(type, rival.types)
            val stab = type != null && type in mine.types
            val score = if (status) -1.0 else (mi?.power ?: 60.0) * mult * (if (stab) 1.5 else 1.0) * ((mi?.accuracy ?: 100.0) / 100.0)
            Row(mv.name, type, mult, stab, score, status)
        }
        val best = rows.filter { !it.status }.maxByOrNull { it.score }
        val threat = TypeChart.best(rival.types, mine.types)

        val panelH = 36 + rows.size * 12 + 14
        val x = w - panelW - 6 + ((1f - t) * 20).toInt()
        val y = h / 2 - panelH / 2 - 10
        Draw.panel(g, x, y, panelW, panelH, theme, theme.accent2, t * 0.95f, headerHeight = 14)
        g.drawString(font, Component.translatable("cobbleverseplus.battle.assistant"), x + 6, y + 3, theme.text, true)

        // Rival
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.battle.vs", rival.name).string, panelW - 50), x + 6, y + 18, theme.textDim, false)
        var cx = x + panelW - 6
        for (type in rival.types.reversed()) {
            cx -= 12
            Icons.typeChip(g, cx, y + 16, type, compact = true)
        }

        // Movimientos
        var ry = y + 32
        for (r in rows) {
            val isBest = r === best && r.mult >= 1f
            if (isBest) {
                val pulse = if (theme.animMs > 0L) 0.35f + 0.25f * Anim.pulse(900L) else 0.5f
                Draw.roundedRect(g, x + 3, ry - 2, panelW - 6, 12, 2, Colors.withAlpha(theme.gold, pulse))
            }
            r.type?.let { Icons.typeChip(g, x + 5, ry - 1, it, compact = true) }
            val label = (if (r.stab) "★" else "") + r.name
            g.drawString(font, font.plainSubstrByWidth(label, panelW - 52), x + 19, ry, if (isBest) 0xFFFFFFFF.toInt() else theme.text, isBest)
            val m = if (r.status) "—" else TypeChart.label(r.mult)
            val color = if (r.status) theme.textDim else HudOverlay.effColor(r.mult, theme, good = true)
            g.drawString(font, m, x + panelW - 7 - font.width(m), ry, color, true)
            ry += 12
        }

        // Amenaza del rival
        g.fill(x + 5, ry, x + panelW - 5, ry + 1, Colors.withAlpha(theme.border, 0.4f))
        val threatText = Component.translatable("cobbleverseplus.battle.threat").string
        g.drawString(font, threatText, x + 6, ry + 4, theme.textDim, false)
        val tl = TypeChart.label(threat)
        g.drawString(font, tl, x + panelW - 7 - font.width(tl), ry + 4, HudOverlay.effColor(threat, theme, good = false), true)
    }
}
