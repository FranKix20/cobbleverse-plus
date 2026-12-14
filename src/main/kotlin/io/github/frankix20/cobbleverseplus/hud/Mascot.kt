package io.github.frankix20.cobbleverseplus.hud

import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.ModelRenderer
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import kotlin.math.abs
import kotlin.math.sin

/**
 * Mascota del HUD: tu líder en miniatura en una esquina.
 * Salta de alegría con capturas, niveles y victorias; se pone triste con poca vida; duerme de noche.
 */
object Mascot {
    private var happyUntil = 0L

    fun cheer(durationMs: Long = 2500L) {
        happyUntil = System.currentTimeMillis() + durationMs
    }

    fun render(g: GuiGraphics, w: Int, h: Int) {
        val cfg = ConfigManager.config
        if (!cfg.mascot) return
        val mc = Minecraft.getInstance()
        if (mc.screen != null) return
        val lead = PartyTracker.lead() ?: return
        val theme = Themes.current()
        val now = System.currentTimeMillis()
        val t = Anim.now()

        val size = 30f
        val (x, y) = when (cfg.mascotCorner) {
            1 -> 26f to h - 30f
            2 -> w - 26f to 70f
            3 -> 26f to 70f
            else -> w - 26f to h - 30f
        }

        val happy = now < happyUntil
        val sad = lead.hpFraction < 0.25f
        val time = (mc.level?.dayTime ?: 0L) % 24000L
        val sleeping = !happy && time in 13000L..23000L && (mc.player?.deltaMovement?.horizontalDistanceSqr() ?: 0.0) < 0.0001

        val animate = theme.animMs > 0L
        val bounce = when {
            !animate -> 0f
            happy -> abs(sin(t / 110.0)).toFloat() * 9f
            sleeping -> 0f
            else -> sin(t / 650.0).toFloat() * 1.2f
        }
        val yaw = when {
            !animate -> 30f
            happy -> 30f + (t / 6L % 360L).toFloat()
            sad -> 60f
            else -> 30f + sin(t / 1800.0).toFloat() * 20f
        }

        // Sombra en el suelo
        val shadowW = (16 - bounce).toInt().coerceAtLeast(8)
        Draw.roundedRect(g, (x - shadowW).toInt(), (y - 1).toInt(), shadowW * 2, 3, 1, 0x50000000)

        ModelRenderer.draw(g, lead.raw, (lead.uuid ?: "lead") + "#mascot", x, y - bounce, size, yaw)

        val font = mc.font
        when {
            happy && animate -> {
                // Corazones que suben
                for (i in 0 until 3) {
                    val phase = ((t + i * 300L) % 900L) / 900f
                    val hx = x - 10 + i * 10
                    val hy = y - size - 6 - phase * 14
                    if (phase > 0.94f) continue
                    g.drawString(font, "♥", hx.toInt(), hy.toInt(), Colors.withAlpha(0xFFFF5C9E.toInt(), 1f - phase), true)
                }
            }
            sad -> g.drawString(font, "!", (x + 10).toInt(), (y - size - 4).toInt(), 0xFFF87171.toInt(), true)
            sleeping && animate -> {
                for (i in 0 until 3) {
                    val phase = ((t + i * 600L) % 1800L) / 1800f
                    if (phase > 0.94f) continue
                    g.drawString(
                        font, "z", (x + 8 + phase * 10).toInt(), (y - size - phase * 16).toInt(),
                        Colors.withAlpha(0xFFBFDBFE.toInt(), 1f - phase), true,
                    )
                }
            }
        }
    }
}
