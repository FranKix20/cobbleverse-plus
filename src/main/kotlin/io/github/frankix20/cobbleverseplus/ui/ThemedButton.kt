package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.sounds.SoundManager
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/**
 * Botón con el tema activo. En Arcade tiene relieve 3D y "salta" al pasar el mouse;
 * en Elegante solo cambia de tono. Puede llevar un ícono de objeto a la izquierda.
 */
class ThemedButton(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    private val labelProvider: () -> Component,
    private val accentProvider: () -> Int = { Themes.current().accent },
    private val selected: () -> Boolean = { false },
    private val icon: ItemStack? = null,
    private val alignLeft: Boolean = false,
    private val onClick: () -> Unit,
) : AbstractButton(x, y, w, h, labelProvider()) {

    private var hover = 0f
    private var sel = 0f
    private var lastFrame = Anim.now()

    override fun onPress() {
        onClick()
        message = labelProvider()
    }

    override fun playDownSound(handler: SoundManager) {
        if (!ConfigManager.config.uiSounds) return
        val pitch = if (Themes.current().bouncy) 1.35f else 1.0f
        handler.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f))
    }

    override fun renderWidget(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val theme = Themes.current()
        val now = Anim.now()
        val dt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now
        val k = Anim.smoothing(dt, if (theme.animMs == 0L) 0f else 70f)

        hover += ((if (active && isHoveredOrFocused) 1f else 0f) - hover) * k
        sel += ((if (selected()) 1f else 0f) - sel) * k

        val accent = accentProvider()
        val lift = if (theme.bouncy && active) (hover * 1.5f).roundToInt() else 0
        val top = y - lift

        val fill = when {
            !active -> Colors.darken(theme.panelBgAlt, 0.35f)
            else -> Colors.mix(Colors.mix(theme.panelBgAlt, accent, hover * 0.35f), accent, sel * 0.6f)
        }

        if (theme.bouncy) {
            Draw.roundedRect(g, x, y + 2, width, height, theme.radius, Colors.darken(accent, if (active) 0.5f else 0.8f))
        }
        Draw.roundedRect(g, x, top, width, height, theme.radius, fill)
        if (sel > 0.05f) g.fill(x + 2, top + 1, x + width - 2, top + 2, Colors.withAlpha(0x80FFFFFF.toInt(), sel))
        val borderColor = if (sel > 0.5f || hover > 0.05f) accent else theme.border
        Draw.roundedBorder(g, x, top, width, height, theme.radius, 1, if (active) borderColor else theme.textDim)

        val font = Minecraft.getInstance().font
        val textColor = if (active) theme.text else theme.textDim
        var textX = x + width / 2
        if (icon != null) {
            val iy = top + (height - 16) / 2
            g.renderItem(icon, x + 3, iy)
            if (alignLeft) {
                g.drawString(font, font.plainSubstrByWidth(message.string, width - 26), x + 22, top + (height - 8) / 2, textColor, true)
                return
            }
            textX += 8
        }
        if (alignLeft) {
            g.drawString(font, font.plainSubstrByWidth(message.string, width - 8), x + 5, top + (height - 8) / 2, textColor, true)
        } else {
            g.drawCenteredString(font, message, textX, top + (height - 8) / 2, textColor)
        }
    }

    override fun updateWidgetNarration(output: NarrationElementOutput) {
        defaultButtonNarrationText(output)
    }
}
