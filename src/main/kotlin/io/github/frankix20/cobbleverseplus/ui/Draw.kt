package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.ui.theme.Theme
import net.minecraft.client.gui.GuiGraphics

/** Primitivas de dibujo. Solo usa GuiGraphics (compatible con Sodium, Iris e ImmediatelyFast). */
object Draw {

    /** Rectángulo con esquinas en escalera (estilo pixel). */
    fun roundedRect(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, r: Int, color: Int) {
        if (w <= 0 || h <= 0 || Colors.alpha(color) == 0) return
        val rr = r.coerceIn(0, minOf(w, h) / 2)
        if (rr == 0) {
            g.fill(x, y, x + w, y + h, color)
            return
        }
        g.fill(x, y + rr, x + w, y + h - rr, color)
        for (k in 0 until rr) {
            val inset = rr - k
            g.fill(x + inset, y + k, x + w - inset, y + k + 1, color)
            g.fill(x + inset, y + h - k - 1, x + w - inset, y + h - k, color)
        }
    }

    /** Borde que sigue la misma forma que roundedRect. */
    fun roundedBorder(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, r: Int, bw: Int, color: Int) {
        if (w <= 0 || h <= 0 || bw <= 0 || Colors.alpha(color) == 0) return
        val rr = r.coerceIn(0, minOf(w, h) / 2)
        g.fill(x + rr, y, x + w - rr, y + bw, color)
        g.fill(x + rr, y + h - bw, x + w - rr, y + h, color)
        g.fill(x, y + rr, x + bw, y + h - rr, color)
        g.fill(x + w - bw, y + rr, x + w, y + h - rr, color)
        for (k in 1 until rr) {
            val lx = x + rr - k
            val rx = x + w - rr + k - bw
            val ty = y + k
            val by = y + h - k - bw
            g.fill(lx, ty, lx + bw, ty + bw, color)
            g.fill(rx, ty, rx + bw, ty + bw, color)
            g.fill(lx, by, lx + bw, by + bw, color)
            g.fill(rx, by, rx + bw, by + bw, color)
        }
    }

    /**
     * Panel completo: sombra, fondo, cabecera opcional, brillo superior y borde de acento.
     * [alphaMul] permite desvanecer el panel entero en las animaciones de entrada.
     */
    fun panel(
        g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, theme: Theme,
        accent: Int = theme.border, alphaMul: Float = 1f, headerHeight: Int = 0,
    ) {
        for (i in 1..3) {
            roundedRect(
                g, x - i + 1, y - i + 3, w + 2 * i - 2, h + 2 * i - 2, theme.radius + i,
                Colors.withAlpha(0x50000000, alphaMul / i)
            )
        }
        roundedRect(g, x, y, w, h, theme.radius, Colors.withAlpha(theme.panelBg, alphaMul))

        if (headerHeight > 0) {
            val bw = theme.borderWidth
            val r = theme.radius
            val top = Colors.withAlpha(theme.header, alphaMul)
            val bottom = Colors.withAlpha(theme.headerEnd, alphaMul)
            roundedRect(g, x + bw, y + bw, w - 2 * bw, r * 2, r, top)
            g.fillGradient(x + bw, y + bw + r, x + w - bw, y + headerHeight, top, bottom)
        }

        val bw = theme.borderWidth
        g.fill(
            x + theme.radius + 1, y + bw, x + w - theme.radius - 1, y + bw + 1,
            Colors.withAlpha(theme.highlight, alphaMul)
        )
        roundedBorder(g, x, y, w, h, theme.radius, bw, Colors.withAlpha(accent, alphaMul))
    }

    /** Destello diagonal que recorre un rectángulo cada [periodMs] (cartas shiny, medallas). */
    fun glint(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, periodMs: Long = 2600L, color: Int = 0x70FFFFFF) {
        val phase = (Anim.now() % periodMs).toFloat() / periodMs
        if (phase > 0.45f) return
        val travel = w + h + 12
        val head = x - h - 6 + (travel * (phase / 0.45f)).toInt()
        g.enableScissor(x, y, x + w, y + h)
        for (row in 0 until h) {
            val sx = head + (h - row)
            g.fill(sx, y + row, sx + 5, y + row + 1, color)
            g.fill(sx + 7, y + row, sx + 8, y + row + 1, Colors.withAlpha(color, 0.6f))
        }
        g.disableScissor()
    }

    /** Resplandor en los bordes de la pantalla (avisos legendarios). */
    fun edgeGlow(g: GuiGraphics, w: Int, h: Int, color: Int, intensity: Float) {
        if (intensity <= 0.01f) return
        val layers = 8
        for (i in 0 until layers) {
            val a = Colors.withAlpha(color, intensity * (1f - i / layers.toFloat()) * 0.35f)
            g.fill(0, i * 2, w, i * 2 + 2, a)
            g.fill(0, h - i * 2 - 2, w, h - i * 2, a)
            g.fill(i * 2, 0, i * 2 + 2, h, a)
            g.fill(w - i * 2 - 2, 0, w - i * 2, h, a)
        }
    }

    /** Barra con "fantasma": la parte clara se vacía con retraso detrás de la real. */
    fun bar(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, fraction: Float, ghost: Float, color: Int) {
        g.fill(x, y, x + w, y + h, 0xC0000000.toInt())
        val gw = (w * ghost.coerceIn(0f, 1f)).toInt()
        val fw = (w * fraction.coerceIn(0f, 1f)).toInt()
        if (gw > fw) g.fill(x + fw, y, x + gw, y + h, 0xD0FFFFFF.toInt())
        if (fw > 0) {
            g.fill(x, y, x + fw, y + h, color)
            g.fill(x, y, x + fw, y + 1, Colors.mix(color, 0xFFFFFFFF.toInt(), 0.45f))
        }
    }
}
