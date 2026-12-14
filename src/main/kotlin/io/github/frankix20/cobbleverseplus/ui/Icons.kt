package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Íconos pixel art propios (sin arte oficial) y utilidades para dibujar objetos. */
object Icons {
    private val TYPES: ResourceLocation = ResourceLocation.fromNamespaceAndPath("cobbleverseplus", "textures/gui/types.png")
    private const val SIZE = 9

    private val stackCache = HashMap<String, ItemStack>()

    /** Ícono blanco de un tipo (9×9). Se dibuja sobre un fondo de color. */
    fun type(g: GuiGraphics, type: String?, x: Int, y: Int) {
        val idx = TypeChart.TYPES.indexOf(type?.lowercase() ?: return)
        if (idx < 0) return
        g.blit(TYPES, x, y, (idx * SIZE).toFloat(), 0f, SIZE, SIZE, SIZE * TypeChart.TYPES.size, SIZE)
    }

    /** Chip de tipo: ícono + nombre sobre el color del tipo. Devuelve el ancho. */
    fun typeChip(g: GuiGraphics, x: Int, y: Int, type: String, alpha: Float = 1f, compact: Boolean = false): Int {
        val font = Minecraft.getInstance().font
        val color = Colors.withAlpha(TypePalette.color(type), alpha)
        if (compact) {
            Draw.roundedRect(g, x, y, 11, 11, 2, color)
            type(g, type, x + 1, y + 1)
            return 11
        }
        val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type.replaceFirstChar { it.uppercaseChar() })
        val w = font.width(label) + 16
        Draw.roundedRect(g, x, y, w, 11, 2, color)
        g.fill(x + 1, y + 1, x + w - 1, y + 2, Colors.withAlpha(0x55FFFFFF, alpha))
        type(g, type, x + 2, y + 1)
        g.drawString(font, label, x + 13, y + 2, 0xFFFFFFFF.toInt(), true)
        return w
    }

    /** ItemStack por id ("cobblemon:poke_ball"); un barril si no existe en el pack. */
    fun stack(id: String): ItemStack = stackCache.getOrPut(id) {
        val rl = ResourceLocation.tryParse(id)
        val item = rl?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
        if (item == null || item == Items.AIR) ItemStack(Items.BARREL) else ItemStack(item)
    }

    fun exists(id: String): Boolean {
        val rl = ResourceLocation.tryParse(id) ?: return false
        return BuiltInRegistries.ITEM.containsKey(rl)
    }

    /** Dibuja un objeto escalado (1 = 16 px). */
    fun item(g: GuiGraphics, stack: ItemStack, x: Float, y: Float, scale: Float) {
        g.pose().pushPose()
        g.pose().translate(x, y, 0f)
        g.pose().scale(scale, scale, 1f)
        g.renderItem(stack, 0, 0)
        g.pose().popPose()
    }
}
