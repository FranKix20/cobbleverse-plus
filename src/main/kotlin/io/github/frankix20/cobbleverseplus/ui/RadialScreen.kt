package io.github.frankix20.cobbleverseplus.ui

import com.mojang.blaze3d.platform.InputConstants
import io.github.frankix20.cobbleverseplus.advisor.AdvisorScreen
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.input.Keybinds
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.tracker.WorldScanner
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Menú radial (mantener la tecla). Mueve el mouse hacia una opción y suelta la tecla para elegir.
 * Un toque rápido lo deja abierto para elegir con clic.
 * Poké Balls: la elegida pasa a tu mano. Accesos: Centro, PC, resumen, mapa, Cobblenav.
 */
class RadialScreen : Screen(Component.translatable("cobbleverseplus.radial.title")) {

    private class Entry(
        val label: Component,
        val icon: ItemStack,
        val count: Int,
        val isBall: Boolean,
        val action: () -> Unit,
    ) {
        var hover = 0f
    }

    private val entries = ArrayList<Entry>()
    private val openedAt = Anim.now()
    private var lastFrame = Anim.now()
    private var sticky = false
    private var hovered = -1
    private var done = false

    override fun isPauseScreen(): Boolean = false

    override fun init() {
        entries.clear()
        val mc = minecraft ?: return
        val player = mc.player ?: return

        // Poké Balls del inventario (agrupadas por tipo)
        val balls = LinkedHashMap<String, Pair<ItemStack, Int>>()
        for (i in 0 until 36) {
            val stack = player.inventory.getItem(i)
            if (stack.isEmpty) continue
            val id = BuiltInRegistries.ITEM.getKey(stack.item)
            if (!id.path.endsWith("_ball") || id.namespace != "cobblemon") continue
            val prev = balls[id.toString()]
            balls[id.toString()] = (prev?.first ?: stack) to ((prev?.second ?: 0) + stack.count)
        }
        for ((id, pair) in balls.entries.take(8)) {
            entries += Entry(pair.first.hoverName, pair.first.copyWithCount(1), pair.second, true) { equipBall(id) }
        }

        // Accesos rápidos (solo los que existen en el pack)
        entries += Entry(Component.translatable("cobbleverseplus.hub.title"), ItemStack(Items.NETHER_STAR), 0, false) {
            mc.setScreen(HubScreen(null))
        }
        if (PartyTracker.current?.any { it != null } == true) {
            entries += Entry(Component.translatable("cobbleverseplus.advisor.title"), ItemStack(Items.ENCHANTED_BOOK), 0, false) {
                mc.setScreen(AdvisorScreen(null, PartyTracker.leadIndex().coerceAtLeast(0)))
            }
        }
        // Objetivo de caza: el Pokémon que estás mirando al abrir el menú
        val target = StatsStore.stats.huntTarget
        val looking = WorldScanner.lookTarget
        if (looking != null && !looking.speciesId.equals(target, ignoreCase = true)) {
            entries += Entry(Component.translatable("cobbleverseplus.radial.hunt", looking.species), ItemStack(Items.SPYGLASS), 0, false) {
                StatsStore.update { huntTarget = looking.speciesId.lowercase() }
                CvpToasts.show(
                    Component.translatable("cobbleverseplus.hunt.set"), Component.literal(looking.species),
                    Themes.current().accent2, icon = ItemStack(Items.SPYGLASS),
                )
            }
        }
        if (looking != null) {
            val wishId = looking.speciesId.lowercase().filter { it.isLetterOrDigit() }
            if (wishId !in StatsStore.stats.wishlist) {
                entries += Entry(Component.translatable("cobbleverseplus.radial.wish", looking.species), ItemStack(Items.NETHER_STAR), 0, false) {
                    StatsStore.update { wishlist.add(wishId) }
                    CvpToasts.show(
                        Component.translatable("cobbleverseplus.wish.added"), Component.literal(looking.species),
                        Themes.current().gold, icon = ItemStack(Items.NETHER_STAR),
                    )
                }
            }
        }
        if (target != null && (looking == null || looking.speciesId.equals(target, ignoreCase = true))) {
            entries += Entry(Component.translatable("cobbleverseplus.hunt.stop"), ItemStack(Items.BARRIER), 0, false) {
                StatsStore.update { huntTarget = null }
            }
        }
        entries += Entry(Component.translatable("cobbleverseplus.session.title"), ItemStack(Items.CLOCK), 0, false) {
            mc.setScreen(SessionScreen(null))
        }
        shortcut("key.lumymon.access_pc", "cobbleverseplus.radial.pc", Items.ENDER_CHEST)
        shortcut("key.cobblemon.summary", "cobbleverseplus.radial.summary", Items.BOOK)
        shortcut("gui.xaero_open_map", "cobbleverseplus.radial.map", Items.FILLED_MAP)
        mc.options.keyMappings.firstOrNull { it.name.contains("cobblenav", ignoreCase = true) && !it.isUnbound }?.let {
            shortcut(it.name, "cobbleverseplus.radial.cobblenav", Items.RECOVERY_COMPASS)
        }
    }

    private fun shortcut(keyName: String, labelKey: String, icon: net.minecraft.world.item.Item) {
        val mc = minecraft ?: return
        val km = mc.options.keyMappings.firstOrNull { it.name == keyName } ?: return
        if (km.isUnbound) return
        entries += Entry(Component.translatable(labelKey), ItemStack(icon), 0, false) {
            KeyMapping.click(InputConstants.getKey(km.saveString()))
        }
    }

    /** Pone la Poké Ball elegida en la mano: si está en la barra rápida la selecciona; si no, la intercambia. */
    private fun equipBall(id: String) {
        val mc = minecraft ?: return
        val player = mc.player ?: return
        val inv = player.inventory
        val slot = (0 until 36).firstOrNull { i ->
            val s = inv.getItem(i)
            !s.isEmpty && BuiltInRegistries.ITEM.getKey(s.item).toString() == id
        } ?: return
        if (slot < 9) {
            inv.selected = slot
        } else {
            // En InventoryMenu el inventario principal (9..35) usa los mismos índices de slot.
            mc.gameMode?.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, inv.selected, ClickType.SWAP, player)
        }
    }

    private fun keyHeld(): Boolean {
        val mc = minecraft ?: return false
        val key = InputConstants.getKey(Keybinds.radial.saveString())
        val window = mc.window.window
        return when (key.type) {
            InputConstants.Type.MOUSE -> GLFW.glfwGetMouseButton(window, key.value) == GLFW.GLFW_PRESS
            else -> InputConstants.isKeyDown(window, key.value)
        }
    }

    override fun tick() {
        if (done) return
        if (!keyHeld() && !sticky) {
            if (Anim.now() - openedAt < 250L) sticky = true else select()
        }
    }

    private fun select() {
        if (done) return
        done = true
        val chosen = entries.getOrNull(hovered)
        minecraft?.setScreen(null)
        chosen?.action?.invoke()
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && hovered >= 0) {
            select()
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun keyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (!sticky && Keybinds.radial.matches(keyCode, scanCode)) {
            select()
            return true
        }
        return super.keyReleased(keyCode, scanCode, modifiers)
    }

    /** Sin desenfoque: el radial se usa en pleno juego. */
    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val t = Anim.easeOutCubic(Anim.progress(openedAt, 150L))
        g.fill(0, 0, width, height, Colors.withAlpha(0x66000000, t))
    }

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.render(g, mouseX, mouseY, partialTick)
        val theme = Themes.current()
        val now = Anim.now()
        val dt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now

        val cx = width / 2
        val cy = height / 2
        val open = if (theme.bouncy) Anim.easeOutBack(Anim.progress(openedAt, theme.animMs)) else Anim.easeOutCubic(Anim.progress(openedAt, theme.animMs))
        val radius = 66f * open
        val n = entries.size

        if (n == 0) {
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.radial.empty"), cx, cy - 4, theme.textDim)
            return
        }

        // Opción bajo el mouse según el ángulo
        val mdx = mouseX - cx.toDouble()
        val mdy = mouseY - cy.toDouble()
        hovered = if (hypot(mdx, mdy) < 18.0) -1 else {
            var ang = atan2(mdy, mdx) + PI / 2
            if (ang < 0) ang += 2 * PI
            ((ang / (2 * PI) * n + 0.5).toInt()) % n
        }

        // Anillo
        Draw.roundedRect(g, cx - 2, cy - 2, 4, 4, 1, Colors.withAlpha(theme.border, 0.8f))

        entries.forEachIndexed { i, e ->
            e.hover += ((if (i == hovered) 1f else 0f) - e.hover) * Anim.smoothing(dt, if (theme.animMs == 0L) 0f else 60f)
            val a = i * 2 * PI / n - PI / 2
            val r = radius + e.hover * 6f
            val ex = cx + (cos(a) * r).toInt()
            val ey = cy + (sin(a) * r).toInt()
            val size = 24 + (e.hover * 6).toInt()
            val accent = if (e.isBall) theme.accent else theme.accent2
            Draw.panel(g, ex - size / 2, ey - size / 2, size, size, theme, if (i == hovered) accent else theme.border, open.coerceIn(0f, 1f))
            g.renderItem(e.icon, ex - 8, ey - 8)
            if (e.count > 0) {
                val c = e.count.toString()
                g.pose().pushPose()
                g.pose().translate(0f, 0f, 200f)
                g.drawString(font, c, ex + size / 2 - 2 - font.width(c), ey + size / 2 - 9, 0xFFFFFFFF.toInt(), true)
                g.pose().popPose()
            }
        }

        // Centro: nombre de la opción
        val label = entries.getOrNull(hovered)?.label ?: Component.translatable(
            if (sticky) "cobbleverseplus.radial.hint_click" else "cobbleverseplus.radial.hint_release"
        )
        val lw = font.width(label) + 16
        Draw.panel(g, cx - lw / 2, cy + (radius + 24).toInt(), lw, 18, theme, theme.border, 1f)
        g.drawCenteredString(font, label, cx, cy + (radius + 24).toInt() + 5, theme.text)
    }
}
