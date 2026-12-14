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
import net.minecraft.world.item.ItemStack

/** Aviso con el estilo del mod: ícono que rebota, barra de tiempo y brillo en avisos especiales. */
class CvpToast(
    private val title: Component,
    private val body: Component,
    private val accent: Int,
    private val durationMs: Long,
    private val icon: ItemStack?,
    private val special: Boolean,
) : Toast {

    override fun width(): Int = 180
    override fun height(): Int = 36

    override fun render(g: GuiGraphics, toastComponent: ToastComponent, timeSinceLastVisible: Long): Toast.Visibility {
        val theme = Themes.current()
        val font = toastComponent.minecraft.font
        Draw.panel(g, 0, 0, width(), height(), theme, accent)
        if (theme.bouncy) g.fill(theme.borderWidth, 4, theme.borderWidth + 3, height() - 4, accent)

        var textX = 9
        if (icon != null && !icon.isEmpty) {
            // Entrada con rebote del ícono
            val t = (timeSinceLastVisible / 450f).coerceIn(0f, 1f)
            val s = if (theme.animMs > 0L) Anim.easeOutBack(t) else 1f
            Draw.roundedRect(g, 7, 7, 22, 22, 3, Colors.withAlpha(accent, 0.25f))
            g.pose().pushPose()
            g.pose().translate(18f, 18f, 0f)
            g.pose().scale(s, s, 1f)
            g.renderItem(icon, -8, -8)
            g.pose().popPose()
            textX = 34
        }
        val maxW = width() - textX - 7
        g.drawString(font, font.plainSubstrByWidth(title.string, maxW), textX, 7, accent, true)
        g.drawString(font, font.plainSubstrByWidth(body.string, maxW), textX, 20, theme.text, true)

        if (special && theme.animMs > 0L) Draw.glint(g, 0, 0, width(), height(), 1600L, 0x50FFFFFF)

        val remaining = 1f - (timeSinceLastVisible.toFloat() / durationMs).coerceIn(0f, 1f)
        val barW = ((width() - 12) * remaining).toInt()
        g.fill(6, height() - 4, 6 + barW, height() - 3, Colors.withAlpha(accent, 0.8f))

        return if (timeSinceLastVisible >= durationMs) Toast.Visibility.HIDE else Toast.Visibility.SHOW
    }
}

object CvpToasts {
    fun show(
        title: Component,
        body: Component,
        accent: Int,
        durationMs: Long = 4000L,
        sound: Boolean = true,
        icon: ItemStack? = null,
        special: Boolean = false,
    ) {
        val mc = Minecraft.getInstance()
        mc.toasts.addToast(CvpToast(title, body, accent, durationMs, icon, special))
        if (sound && ConfigManager.config.alertSounds) {
            mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 0.4f))
        }
    }
}
