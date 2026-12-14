package io.github.frankix20.cobbleverseplus.inventory

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.BadgeStore
import io.github.frankix20.cobbleverseplus.data.ItemData
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.text.SimpleDateFormat
import java.util.Date

/** Fila de una ficha visual. */
sealed class CardRow {
    class Text(val text: Component, val color: Int? = null) : CardRow()
    class Types(val label: Component?, val types: List<String>) : CardRow()
    class Evolve(val from: String, val fromType: String?, val to: String) : CardRow()
    class Check(val name: String, val type: String?, val ok: Boolean) : CardRow()
    class Stats(val pairs: List<Pair<Component, String>>) : CardRow()
}

data class ItemCard(val title: Component, val subtitle: Component?, val accent: Int, val rows: List<CardRow>)

/**
 * Fichas visuales que acompañan al tooltip: aparecen junto al cursor con íconos de tipo,
 * flechas de evolución y quién de tu equipo puede usar el objeto.
 */
object TooltipCards {
    private val cache = HashMap<String, ItemCard?>()
    private var cacheRevision = -1
    private var shownKey = ""
    private var shownAt = 0L

    fun build(stack: ItemStack): ItemCard? {
        if (PartyTracker.revision != cacheRevision) {
            cache.clear()
            cacheRevision = PartyTracker.revision
        }
        val id = BuiltInRegistries.ITEM.getKey(stack.item)
        val key = id.toString()
        if (cache.size > 200) cache.clear()
        if (cache.containsKey(key)) return cache[key]
        val card = try { compute(key, id.namespace, id.path, stack) } catch (_: Throwable) { null }
        cache[key] = card
        return card
    }

    private fun team(): List<MonView> = PartyTracker.current.orEmpty().filterNotNull()

    private fun compute(key: String, ns: String, path: String, stack: ItemStack): ItemCard? {
        val theme = Themes.current()
        val team = team()

        // Evolución (detectada desde el equipo o lista conocida)
        val hints = CobblemonBridge.evolutionHints()[key]
        if (hints != null || (ns == "cobblemon" && path in ItemData.EVOLUTION_ITEMS)) {
            val rows = ArrayList<CardRow>()
            if (hints.isNullOrEmpty()) {
                rows += CardRow.Text(Component.translatable("cobbleverseplus.card.evo.none"), theme.textDim)
            } else {
                for ((from, to) in hints.distinct().take(6)) {
                    rows += CardRow.Evolve(from, team.firstOrNull { it.species == from }?.primaryType, to)
                }
            }
            return ItemCard(Component.translatable("cobbleverseplus.card.evo.title"), null, theme.gold, rows)
        }

        if (ns == "cobblemon" && ItemData.isBall(path)) {
            val rows = ArrayList<CardRow>()
            if (path in ItemData.BALLS_WITH_INFO) rows += CardRow.Text(Component.translatable("cobbleverseplus.ball.$path"))
            ItemData.BALL_TYPES[path]?.let { rows += CardRow.Types(Component.translatable("cobbleverseplus.card.ball.best"), it) }
            val owned = countOwned(key)
            rows += CardRow.Text(Component.translatable("cobbleverseplus.card.owned", owned), theme.textDim)
            return ItemCard(Component.translatable("cobbleverseplus.card.ball.title"), null, theme.accent, rows)
        }

        if (ns == "cobblemon" && path.endsWith("_berry")) {
            val rows = ArrayList<CardRow>()
            ItemData.RESIST_BERRIES[path]?.let { type ->
                rows += CardRow.Types(Component.translatable("cobbleverseplus.card.berry.resist"), listOf(type))
                val weak = team.filter { TypeChart.multiplier(type, it.types) > 1f }
                if (weak.isNotEmpty()) {
                    rows += CardRow.Text(Component.translatable("cobbleverseplus.card.useful_for"), theme.accent2)
                    weak.take(4).forEach { rows += CardRow.Check(it.species, it.primaryType, true) }
                }
            }
            if (path in ItemData.EFFECT_BERRIES) rows += CardRow.Text(Component.translatable("cobbleverseplus.berry.$path"))
            if (rows.isEmpty()) return null
            return ItemCard(Component.translatable("cobbleverseplus.card.berry.title"), null, 0xFF4ADE80.toInt(), rows)
        }

        if (ns == "cobblemon" && (path in ItemData.HELD || path in ItemData.TYPE_BOOSTERS)) {
            val rows = ArrayList<CardRow>()
            ItemData.TYPE_BOOSTERS[path]?.let { type ->
                rows += CardRow.Types(Component.translatable("cobbleverseplus.card.held.boosts"), listOf(type))
                val users = team.filter { type in it.types || it.moves.any { m -> m.type == type } }
                if (users.isNotEmpty()) {
                    rows += CardRow.Text(Component.translatable("cobbleverseplus.card.useful_for"), theme.accent2)
                    users.take(4).forEach { rows += CardRow.Check(it.species, it.primaryType, true) }
                }
            }
            ItemData.HELD[path]?.let { role ->
                rows += CardRow.Text(Component.translatable("cobbleverseplus.held.$path"))
                rows += CardRow.Text(Component.translatable("cobbleverseplus.card.role.${role.name.lowercase()}"), roleColor(role.name))
            }
            val holders = team.filter { m -> m.heldItem?.let { BuiltInRegistries.ITEM.getKey(it.item).toString() == key } == true }
            holders.forEach { rows += CardRow.Text(Component.translatable("cobbleverseplus.card.held.by", it.species), theme.gold) }
            return ItemCard(Component.translatable("cobbleverseplus.card.held.title"), null, theme.accent2, rows)
        }

        if (ns == "tmcraft") {
            val moveName = path.removePrefix("tm_").removePrefix("tr_").removePrefix("move_").removeSuffix("_tm")
            val move = CobblemonBridge.move(moveName) ?: return null
            val rows = ArrayList<CardRow>()
            move.type?.let { rows += CardRow.Types(null, listOf(it)) }
            rows += CardRow.Stats(
                listOf(
                    Component.translatable("cobbleverseplus.card.tm.power") to (if (move.power > 0) "${move.power.toInt()}" else "—"),
                    Component.translatable("cobbleverseplus.card.tm.accuracy") to "${move.accuracy.toInt()}%",
                    Component.translatable("cobbleverseplus.card.tm.category") to Component.translatable("cobbleverseplus.category.${move.category}").string,
                )
            )
            val learners = CobblemonBridge.whoLearns(move.id)
            if (learners.isNotEmpty()) {
                rows += CardRow.Text(Component.translatable("cobbleverseplus.card.tm.team"), theme.accent2)
                learners.take(6).forEach { (name, ok) -> rows += CardRow.Check(name, team.firstOrNull { it.species == name }?.primaryType, ok) }
            }
            return ItemCard(Component.literal(move.name), Component.translatable("cobbleverseplus.card.tm.title"), TypePalette.color(move.type), rows)
        }

        if (ns == "mega_showdown" && (path.endsWith("ite") || path.endsWith("ite_x") || path.endsWith("ite_y"))) {
            val stem = path.substringBefore("ite").take(5)
            val matches = team.filter { it.speciesId.lowercase().startsWith(stem.take(4)) }
            val rows = ArrayList<CardRow>()
            if (matches.isEmpty()) rows += CardRow.Text(Component.translatable("cobbleverseplus.card.mega.none"), theme.textDim)
            matches.forEach { rows += CardRow.Check(it.species, it.primaryType, true) }
            return ItemCard(Component.translatable("cobbleverseplus.card.mega.title"), null, 0xFFC084FC.toInt(), rows)
        }

        if (ns == "cobbleversebadges") {
            val date = BadgeStore.obtained()[key]
            val text = if (date != null) {
                Component.translatable("cobbleverseplus.card.badge.got", SimpleDateFormat("dd/MM/yyyy").format(Date(date)))
            } else Component.translatable("cobbleverseplus.card.badge.new")
            return ItemCard(Component.translatable("cobbleverseplus.card.badge.title"), null, theme.gold, listOf(CardRow.Text(text)))
        }
        return null
    }

    private fun roleColor(role: String): Int = when (role) {
        "OFFENSE" -> 0xFFF87171.toInt()
        "DEFENSE" -> 0xFF60A5FA.toInt()
        "SPEED" -> 0xFFFACC15.toInt()
        "TRAINING" -> 0xFFC084FC.toInt()
        else -> 0xFF9CA3AF.toInt()
    }

    private fun countOwned(id: String): Int {
        val inv = Minecraft.getInstance().player?.inventory ?: return 0
        var n = 0
        for (i in 0 until inv.containerSize) {
            val s = inv.getItem(i)
            if (!s.isEmpty && BuiltInRegistries.ITEM.getKey(s.item).toString() == id) n += s.count
        }
        return n
    }

    // ---------------------------------------------------------------- Dibujo

    fun draw(g: GuiGraphics, stack: ItemStack, card: ItemCard, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
        val theme = Themes.current()
        val font = Minecraft.getInstance().font
        val key = BuiltInRegistries.ITEM.getKey(stack.item).toString()
        if (key != shownKey) {
            shownKey = key
            shownAt = Anim.now()
        }
        val t = Anim.easeOutCubic(Anim.progress(shownAt, 160L))

        val titleW = font.width(card.title) + 34
        var contentW = titleW
        var height = 30
        for (r in card.rows) {
            val (w, h) = measure(r)
            contentW = maxOf(contentW, w + 16)
            height += h
        }
        val width = contentW.coerceIn(130, 230)
        height += 4

        var x = mouseX - width - 14
        var y = mouseY - 10
        if (x < 4) {
            x = (mouseX - width / 2).coerceIn(4, screenW - width - 4)
            y = mouseY - height - 18
        }
        y = y.coerceIn(4, maxOf(4, screenH - height - 4))
        val slide = ((1f - t) * 8).toInt()

        g.pose().pushPose()
        g.pose().translate((x - slide).toFloat(), y.toFloat(), 400f)
        Draw.panel(g, 0, 0, width, height, theme, card.accent, t, headerHeight = 24)
        g.renderItem(stack, 6, 4)
        g.drawString(font, font.plainSubstrByWidth(card.title.string, width - 34), 27, if (card.subtitle != null) 4 else 8, 0xFFFFFFFF.toInt(), true)
        card.subtitle?.let { g.drawString(font, it, 27, 14, Colors.withAlpha(0xFFFFFFFF.toInt(), 0.75f), false) }

        var ry = 29
        for (r in card.rows) {
            when (r) {
                is CardRow.Text -> {
                    for (line in font.split(r.text, width - 14)) {
                        g.drawString(font, line, 7, ry, r.color ?: theme.text, false)
                        ry += 10
                    }
                }
                is CardRow.Types -> {
                    var cx = 7
                    r.label?.let {
                        g.drawString(font, it, cx, ry + 2, theme.textDim, false)
                        cx += font.width(it) + 4
                    }
                    for (type in r.types) cx += Icons.typeChip(g, cx, ry, type) + 3
                    ry += 14
                }
                is CardRow.Evolve -> {
                    var cx = 7
                    r.fromType?.let { cx += Icons.typeChip(g, cx, ry, it, compact = true) + 3 }
                    g.drawString(font, r.from, cx, ry + 2, theme.text, true)
                    cx += font.width(r.from) + 4
                    val arrowPulse = if (theme.animMs > 0L) 0.5f + 0.5f * Anim.pulse(800L) else 1f
                    g.drawString(font, "➜", cx, ry + 2, Colors.withAlpha(theme.gold, arrowPulse), true)
                    cx += font.width("➜") + 4
                    g.drawString(font, r.to, cx, ry + 2, theme.gold, true)
                    ry += 14
                }
                is CardRow.Check -> {
                    var cx = 9
                    r.type?.let { cx += Icons.typeChip(g, cx, ry, it, compact = true) + 3 }
                    g.drawString(font, r.name, cx, ry + 2, if (r.ok) theme.text else theme.textDim, false)
                    val mark = if (r.ok) "✔" else "✘"
                    g.drawString(font, mark, width - 14, ry + 2, if (r.ok) 0xFF4ADE80.toInt() else 0xFFF87171.toInt(), true)
                    ry += 13
                }
                is CardRow.Stats -> {
                    val colW = (width - 14) / r.pairs.size
                    r.pairs.forEachIndexed { i, (label, value) ->
                        val cx = 7 + i * colW
                        g.drawString(font, label, cx, ry, theme.textDim, false)
                        g.drawString(font, value, cx, ry + 10, theme.text, true)
                    }
                    ry += 22
                }
            }
        }
        g.pose().popPose()
    }

    private fun measure(r: CardRow): Pair<Int, Int> {
        val font = Minecraft.getInstance().font
        return when (r) {
            is CardRow.Text -> minOf(font.width(r.text), 216) to (10 * maxOf(1, (font.width(r.text) + 215) / 216))
            is CardRow.Types -> ((r.label?.let { font.width(it) + 4 } ?: 0) + r.types.size * 64) to 14
            is CardRow.Evolve -> (font.width(r.from) + font.width(r.to) + 40) to 14
            is CardRow.Check -> (font.width(r.name) + 40) to 13
            is CardRow.Stats -> (r.pairs.size * 60) to 22
        }
    }
}
