package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.toasts.Toast
import net.minecraft.client.gui.components.toasts.ToastComponent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

/** Aviso con el estilo del mod. Usa la cola de toasts del juego, así no se pisa con otros avisos. */
class CvpToast(
    private val title: Component,
    private val body: Component,
    private val accent: Int,
    private val durationMs: Long,
) : Toast {

    override fun width(): Int = 176
    override fun height(): Int = 36

    override fun render(g: GuiGraphics, toastComponent: ToastComponent, timeSinceLastVisible: Long): Toast.Visibility {
        val theme = Themes.current()
        val font = toastComponent.minecraft.font
        Draw.panel(g, 0, 0, width(), height(), theme, accent)

        if (theme.bouncy) {
            g.fill(theme.borderWidth, 4, theme.borderWidth + 3, height() - 4, accent)
        }
        g.drawString(font, font.plainSubstrByWidth(title.string, width() - 16), 9, 7, accent, true)
        g.drawString(font, font.plainSubstrByWidth(body.string, width() - 16), 9, 20, theme.text, true)

        val remaining = 1f - (timeSinceLastVisible.toFloat() / durationMs).coerceIn(0f, 1f)
        val barW = ((width() - 12) * remaining).toInt()
        g.fill(6, height() - 4, 6 + barW, height() - 3, Colors.withAlpha(accent, 0.8f))

        return if (timeSinceLastVisible >= durationMs) Toast.Visibility.HIDE else Toast.Visibility.SHOW
    }
}

object CvpToasts {
    fun show(title: Component, body: Component, accent: Int, durationMs: Long = 4000L, sound: Boolean = true) {
        val mc = Minecraft.getInstance()
        mc.toasts.addToast(CvpToast(title, body, accent, durationMs))
        if (sound && ConfigManager.config.alertSounds) {
            mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 0.4f))
        }
    }
}
