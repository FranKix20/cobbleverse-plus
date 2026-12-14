package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * Botón con el tema activo. En Arcade tiene relieve 3D y "salta" al pasar el mouse;
 * en Elegante solo cambia de tono.
 */
class ThemedButton(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    private val labelProvider: () -> Component,
    private val accentProvider: () -> Int = { Themes.current().accent },
    private val selected: () -> Boolean = { false },
    private val onClick: () -> Unit,
) : AbstractButton(x, y, w, h, labelProvider()) {

    private var hover = 0f
    private var lastFrame = Anim.now()

    override fun onPress() {
        onClick()
        message = labelProvider()
    }

    override fun renderWidget(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val theme = Themes.current()
        val now = Anim.now()
        val dt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now

        val target = if (active && isHoveredOrFocused) 1f else 0f
        hover += (target - hover) * Anim.smoothing(dt, if (theme.animMs == 0L) 0f else 70f)

        val accent = accentProvider()
        val isSelected = selected()
        val lift = if (theme.bouncy && active) (hover * 1.5f).roundToInt() else 0
        val top = y - lift

        val fill = when {
            !active -> Colors.darken(theme.panelBgAlt, 0.35f)
            isSelected -> Colors.mix(theme.panelBgAlt, accent, 0.6f)
            else -> Colors.mix(theme.panelBgAlt, accent, hover * 0.35f)
        }

        if (theme.bouncy) {
            Draw.roundedRect(g, x, y + 2, width, height, theme.radius, Colors.darken(accent, if (active) 0.5f else 0.8f))
        }
        Draw.roundedRect(g, x, top, width, height, theme.radius, fill)
        val borderColor = if (isSelected || hover > 0.05f) accent else theme.border
        Draw.roundedBorder(g, x, top, width, height, theme.radius, 1, if (active) borderColor else theme.textDim)

        val font = Minecraft.getInstance().font
        g.drawCenteredString(font, message, x + width / 2, top + (height - 8) / 2, if (active) theme.text else theme.textDim)
    }

    override fun updateWidgetNarration(output: NarrationElementOutput) {
        defaultButtonNarrationText(output)
    }
}
