package io.github.frankix20.cobbleverseplus.inventory

import io.github.frankix20.cobbleverseplus.advisor.AdvisorScreen
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.data.ItemData
import io.github.frankix20.cobbleverseplus.mixin.ContainerScreenAccessor
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.HubScreen
import io.github.frankix20.cobbleverseplus.ui.HubTab
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.ThemedButton
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.fabricmc.fabric.api.client.screen.v1.Screens
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * Apartados especiales del inventario, AÑADIDOS alrededor de la pantalla vanilla (no la reemplaza):
 * pestañas superiores, panel lateral del equipo, cinturón de Poké Balls, filtros por categoría,
 * resaltado contextual y fichas visuales de objetos en cualquier inventario.
 */
object InventoryOverlay {
    enum class Filter(val key: String, val icon: String, val color: Int) {
        BALLS("balls", "cobblemon:poke_ball", 0xFFF87171.toInt()),
        BERRIES("berries", "cobblemon:oran_berry", 0xFF4ADE80.toInt()),
        EVOLUTION("evolution", "cobblemon:fire_stone", 0xFFFACC15.toInt()),
        HELD("held", "cobblemon:leftovers", 0xFF60A5FA.toInt()),
        TM("tm", "minecraft:music_disc_cat", 0xFFC084FC.toInt()),
    }

    var filter: Filter? = null
        private set

    private class Widgets(val tabs: List<Pair<ThemedButton, Int>>, val chips: List<Pair<ThemedButton, Int>>)
    private val widgets = WeakHashMap<InventoryScreen, Widgets>()
    private var openedAt = 0L

    private const val PANEL_W = 104

    fun register() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            ScreenEvents.afterRender(screen).register { s, g, mx, my, _ ->
                try {
                    render(s as AbstractContainerScreen<*>, g, mx, my)
                } catch (_: Throwable) {
                    // Nunca romper el inventario de otro mod
                }
            }
            if (screen is InventoryScreen) {
                openedAt = Anim.now()
                addWidgets(screen)
                ScreenMouseEvents.allowMouseClick(screen).register { s, mx, my, button ->
                    !(button == 0 && clickPanel(s as InventoryScreen, mx, my))
                }
            }
        }
    }

    private fun acc(screen: AbstractContainerScreen<*>) = screen as ContainerScreenAccessor

    // ---------------------------------------------------------------- Pestañas y filtros

    private fun addWidgets(screen: InventoryScreen) {
        val cfg = ConfigManager.config
        val buttons = Screens.getButtons(screen)
        val tabs = ArrayList<Pair<ThemedButton, Int>>()
        val chips = ArrayList<Pair<ThemedButton, Int>>()
        if (cfg.inventoryTabs) {
            val defs = listOf(
                Triple<String, String, () -> Unit>("team", "cobblemon:poke_ball", { openScreen(HubScreen(screen, HubTab.TEAM)) }),
                Triple<String, String, () -> Unit>("medals", "minecraft:gold_ingot", { openScreen(HubScreen(screen, HubTab.MEDALS)) }),
                Triple<String, String, () -> Unit>("trainer", "minecraft:name_tag", { openScreen(HubScreen(screen, HubTab.TRAINER)) }),
                Triple<String, String, () -> Unit>("advisor", "minecraft:enchanted_book", { openScreen(AdvisorScreen(screen, 0)) }),
            )
            defs.forEachIndexed { i, (key, icon, action) ->
                val b = ThemedButton(0, 0, 22, 20, labelProvider = { Component.empty() }, icon = Icons.stack(icon), onClick = action)
                b.setTooltip(Tooltip.create(Component.translatable("cobbleverseplus.inv.tab.$key")))
                buttons.add(b)
                tabs += b to i
            }
            Filter.entries.forEachIndexed { i, f ->
                val b = ThemedButton(
                    0, 0, 20, 20, labelProvider = { Component.empty() },
                    accentProvider = { f.color }, selected = { filter == f }, icon = Icons.stack(f.icon),
                    onClick = { filter = if (filter == f) null else f },
                )
                b.setTooltip(Tooltip.create(Component.translatable("cobbleverseplus.inv.filter.${f.key}")))
                buttons.add(b)
                chips += b to i
            }
        }
        widgets[screen] = Widgets(tabs, chips)
        layout(screen)
    }

    private fun openScreen(screen: net.minecraft.client.gui.screens.Screen) {
        Minecraft.getInstance().setScreen(screen)
    }

    /** Recoloca los botones si el libro de recetas movió el inventario. */
    private fun layout(screen: InventoryScreen) {
        val w = widgets[screen] ?: return
        val a = acc(screen)
        val left = a.cvpLeftPos()
        val top = a.cvpTopPos()
        val width = a.cvpImageWidth()
        for ((b, i) in w.tabs) {
            b.x = left + i * 24
            b.y = top - 22
        }
        for ((b, i) in w.chips) {
            b.x = left + width - (w.chips.size - i) * 21
            b.y = top - 22
        }
    }

    // ---------------------------------------------------------------- Render

    private fun render(screen: AbstractContainerScreen<*>, g: GuiGraphics, mouseX: Int, mouseY: Int) {
        val cfg = ConfigManager.config
        val a = acc(screen)
        val left = a.cvpLeftPos()
        val top = a.cvpTopPos()

        if (screen is InventoryScreen) {
            layout(screen)
            if (cfg.inventoryPanel && left - PANEL_W - 4 > 2) drawPartyPanel(g, left - PANEL_W - 4, top, a.cvpImageHeight(), mouseX, mouseY)
            drawSlotHighlights(screen, g, left, top)
        }

        if (cfg.itemCards) {
            val slot = a.cvpHoveredSlot()
            if (slot != null && slot.hasItem() && screen.menu.carried.isEmpty) {
                val stack = slot.item
                TooltipCards.build(stack)?.let { TooltipCards.draw(g, stack, it, mouseX, mouseY, screen.width, screen.height) }
            }
        }
    }

    private fun category(stack: ItemStack, evoItems: Set<String>): Filter? {
        val id = BuiltInRegistries.ITEM.getKey(stack.item)
        val path = id.path
        return when {
            id.namespace == "tmcraft" -> Filter.TM
            id.namespace != "cobblemon" -> if (id.toString() in evoItems) Filter.EVOLUTION else null
            ItemData.isBall(path) -> Filter.BALLS
            path.endsWith("_berry") -> Filter.BERRIES
            path in ItemData.EVOLUTION_ITEMS || id.toString() in evoItems -> Filter.EVOLUTION
            path in ItemData.HELD || path in ItemData.TYPE_BOOSTERS -> Filter.HELD
            else -> null
        }
    }

    private fun drawSlotHighlights(screen: InventoryScreen, g: GuiGraphics, left: Int, top: Int) {
        val theme = Themes.current()
        val evo = CobblemonBridge.evolutionHints().keys
        val f = filter
        val pulse = if (theme.animMs > 0L) 0.45f + 0.55f * Anim.pulse(1200L) else 1f
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 350f)
        for (slot in screen.menu.slots) {
            val x = left + slot.x
            val y = top + slot.y
            val stack = slot.item
            if (f != null) {
                val match = !stack.isEmpty && category(stack, evo) == f
                if (match) outline(g, x, y, Colors.withAlpha(f.color, pulse))
                else g.fill(x, y, x + 16, y + 16, 0xA0101018.toInt())
            } else if (!stack.isEmpty && BuiltInRegistries.ITEM.getKey(stack.item).toString() in evo) {
                // Resaltado contextual: este objeto hace evolucionar a alguien de tu equipo
                outline(g, x, y, Colors.withAlpha(theme.gold, pulse))
            }
        }
        g.pose().popPose()
    }

    private fun outline(g: GuiGraphics, x: Int, y: Int, color: Int) {
        g.fill(x - 1, y - 1, x + 17, y, color)
        g.fill(x - 1, y + 16, x + 17, y + 17, color)
        g.fill(x - 1, y, x, y + 16, color)
        g.fill(x + 16, y, x + 17, y + 16, color)
    }

    // ---------------------------------------------------------------- Panel del equipo

    private fun drawPartyPanel(g: GuiGraphics, x: Int, y: Int, h: Int, mouseX: Int, mouseY: Int) {
        val theme = Themes.current()
        val font = Minecraft.getInstance().font
        val t = Anim.easeOutCubic(Anim.progress(openedAt, theme.animMs))
        val px = x + ((1f - t) * 12).toInt()
        Draw.panel(g, px, y, PANEL_W, h, theme, theme.border, t, headerHeight = 16)
        g.drawString(font, Component.translatable("cobbleverseplus.inv.team"), px + 7, y + 4, theme.text, true)

        val party = PartyTracker.current
        var ry = y + 20
        for (i in 0 until 6) {
            val m = party?.getOrNull(i)
            if (m == null) {
                Draw.roundedRect(g, px + 4, ry, PANEL_W - 8, 18, 2, Colors.withAlpha(theme.panelBgAlt, 0.4f))
                ry += 20
                continue
            }
            val hovered = mouseX in px + 4 until px + PANEL_W - 4 && mouseY in ry until ry + 18
            Draw.roundedRect(g, px + 4, ry, PANEL_W - 8, 18, 2, if (hovered) Colors.mix(theme.panelBgAlt, TypePalette.color(m.primaryType), 0.35f) else theme.panelBgAlt)
            m.primaryType?.let { Icons.typeChip(g, px + 6, ry + 1, it, compact = true) }
            val name = (if (m.shiny) "★" else "") + m.species
            g.drawString(font, font.plainSubstrByWidth(name, PANEL_W - 44), px + 19, ry + 2, if (m.shiny) theme.gold else theme.text, false)
            val lv = "${m.level}"
            g.drawString(font, lv, px + PANEL_W - 8 - font.width(lv), ry + 2, theme.textDim, false)
            Draw.bar(g, px + 19, ry + 12, PANEL_W - 30, 3, m.hpFraction, m.hpFraction, Colors.hp(m.hpFraction))
            ry += 20
        }

        // Cinturón de Poké Balls
        val balls = LinkedHashMap<String, Pair<ItemStack, Int>>()
        Minecraft.getInstance().player?.inventory?.let { inv ->
            for (i in 0 until 36) {
                val s = inv.getItem(i)
                if (s.isEmpty) continue
                val id = BuiltInRegistries.ITEM.getKey(s.item)
                if (id.namespace != "cobblemon" || !ItemData.isBall(id.path)) continue
                val prev = balls[id.toString()]
                balls[id.toString()] = (prev?.first ?: s) to ((prev?.second ?: 0) + s.count)
            }
        }
        if (ry + 22 <= y + h) {
            g.fill(px + 6, ry + 1, px + PANEL_W - 6, ry + 2, Colors.withAlpha(theme.border, 0.5f))
            var bx = px + 6
            for ((_, pair) in balls.entries.take(5)) {
                g.renderItem(pair.first, bx, ry + 4)
                g.renderItemDecorations(font, pair.first, bx, ry + 4, "${pair.second}")
                bx += 19
            }
            if (balls.isEmpty()) g.drawString(font, Component.translatable("cobbleverseplus.inv.no_balls"), px + 7, ry + 8, theme.textDim, false)
        }
    }

    private fun clickPanel(screen: InventoryScreen, mouseX: Double, mouseY: Double): Boolean {
        if (!ConfigManager.config.inventoryPanel) return false
        val a = acc(screen)
        val x = a.cvpLeftPos() - PANEL_W - 4
        if (x <= 2) return false
        val y = a.cvpTopPos()
        val party = PartyTracker.current ?: return false
        for (i in 0 until 6) {
            val ry = y + 20 + i * 20
            if (party.getOrNull(i) != null && mouseX >= x + 4 && mouseX < x + PANEL_W - 4 && mouseY >= ry && mouseY < ry + 18) {
                Minecraft.getInstance().setScreen(HubScreen(screen, HubTab.TEAM, i))
                return true
            }
        }
        return false
    }
}
