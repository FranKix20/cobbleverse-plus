package io.github.frankix20.cobbleverseplus.lock.client

import io.github.frankix20.cobbleverseplus.lock.LockItems
import io.github.frankix20.cobbleverseplus.lock.LockResultPayload
import io.github.frankix20.cobbleverseplus.lock.SubmitCodePayload
import io.github.frankix20.cobbleverseplus.ui.Anim
import io.github.frankix20.cobbleverseplus.ui.Colors
import io.github.frankix20.cobbleverseplus.ui.Draw
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.ThemedButton
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Teclado del candado con estética Poké Ball: la mitad superior tiene el color del bonguri del candado.
 * mode 0 = crear código (se pide dos veces), mode 1 = abrir.
 * El código viaja al servidor, que es quien decide; aquí solo se valida el formato.
 */
class LockScreen(
    private val pos: BlockPos,
    private val mode: Int,
    private val color: String,
    private val owner: String,
) : Screen(Component.translatable(if (mode == 0) "cobbleverseplus.lock.title_set" else "cobbleverseplus.lock.title_open")) {

    private val openedAt = Anim.now()
    private val digits = StringBuilder()
    private var firstCode: String? = null
    private var shakeAt = 0L
    private var successAt = 0L
    private var waiting = false
    private var cooldownUntil = 0L
    private var status: Component? = null
    private var statusColor = 0xFFFFFFFF.toInt()

    private var px = 0
    private var py = 0
    private val pw = 176
    private val ph = 244

    private val ballColor get() = LockItems.colorOf(color)

    override fun isPauseScreen(): Boolean = false

    override fun init() {
        px = (width - pw) / 2
        py = (height - ph) / 2
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "<", "0", "OK")
        val bw = 44
        val bh = 20
        val gap = 6
        val startX = px + (pw - (bw * 3 + gap * 2)) / 2
        val startY = py + 140
        keys.forEachIndexed { i, k ->
            val accent: () -> Int = when (k) {
                "OK" -> { { 0xFF4ADE80.toInt() } }
                "<" -> { { 0xFFF87171.toInt() } }
                else -> { { ballColor } }
            }
            addRenderableWidget(
                ThemedButton(
                    startX + (i % 3) * (bw + gap), startY + (i / 3) * (bh + 4), bw, bh,
                    labelProvider = { Component.literal(k) },
                    accentProvider = accent,
                    onClick = { press(k) },
                )
            )
        }
        addRenderableWidget(ThemedButton(px + pw - 22, py + 5, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() }))
    }

    private fun press(k: String) {
        if (successAt > 0L) return
        when (k) {
            "<" -> if (digits.isNotEmpty()) digits.deleteCharAt(digits.length - 1)
            "OK" -> submit()
            else -> if (digits.length < 8) digits.append(k)
        }
    }

    private fun submit() {
        if (waiting) return
        val now = System.currentTimeMillis()
        if (cooldownUntil > now) return
        val code = digits.toString()
        if (code.length < 4) {
            fail(Component.translatable("cobbleverseplus.lock.err.format"))
            return
        }
        if (mode == 0 && firstCode == null) {
            firstCode = code
            digits.clear()
            info(Component.translatable("cobbleverseplus.lock.repeat"))
            return
        }
        if (mode == 0 && firstCode != code) {
            firstCode = null
            digits.clear()
            fail(Component.translatable("cobbleverseplus.lock.mismatch"))
            return
        }
        waiting = true
        ClientPlayNetworking.send(SubmitCodePayload(pos, mode, code))
    }

    private fun info(c: Component) {
        status = c
        statusColor = Themes.current().accent2
    }

    private fun fail(c: Component) {
        status = c
        statusColor = 0xFFF87171.toInt()
        shakeAt = Anim.now()
        minecraft?.soundManager?.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.6f))
    }

    /** Respuesta del servidor. */
    fun onResult(p: LockResultPayload) {
        if (p.pos != pos) return
        waiting = false
        when (p.status) {
            0 -> {
                successAt = Anim.now()
                status = Component.translatable(p.message)
                statusColor = 0xFF4ADE80.toInt()
                minecraft?.soundManager?.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.6f, 0.4f))
            }
            1 -> {
                digits.clear()
                fail(Component.translatable("cobbleverseplus.lock.wrong", p.value))
            }
            2 -> {
                digits.clear()
                cooldownUntil = System.currentTimeMillis() + p.value * 1000L
                fail(Component.translatable("cobbleverseplus.lock.cooldown", p.value))
            }
            else -> {
                digits.clear()
                firstCode = null
                fail(Component.translatable(p.message))
            }
        }
    }

    override fun tick() {
        // Tras crear el código se cierra solo; al abrir, el servidor reemplaza esta pantalla por el cofre.
        if (successAt > 0L && Anim.now() - successAt > (if (mode == 0) 900L else 1500L)) onClose()
        val now = System.currentTimeMillis()
        if (cooldownUntil in 1..now) {
            cooldownUntil = 0L
            info(Component.translatable("cobbleverseplus.lock.try_again"))
        }
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        when (keyCode) {
            in 48..57 -> { press((keyCode - 48).toString()); return true }
            in 320..329 -> { press((keyCode - 320).toString()); return true }
            259 -> { press("<"); return true }
            257, 335 -> { press("OK"); return true }
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    // ---------------------------------------------------------------- Dibujo

    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.renderBackground(g, mouseX, mouseY, partialTick)
        val theme = Themes.current()
        val t = Anim.easeOutCubic(Anim.progress(openedAt, theme.animMs))
        val shake = if (shakeAt > 0L && theme.animMs > 0L) {
            val age = (Anim.now() - shakeAt).toFloat()
            if (age < 450f) (sin(age / 25.0) * 6 * exp(-age / 180.0)).toInt() else 0
        } else 0
        val x0 = px + shake
        val y0 = py + ((1f - t) * 16).toInt()

        Draw.panel(g, x0, y0, pw, ph, theme, ballColor, t, headerHeight = 20)
        g.drawString(font, title, x0 + 8, y0 + 6, theme.text, true)

        // Emblema Poké Ball con el color del bonguri
        val cx = x0 + pw / 2
        val bob = if (theme.animMs > 0L && successAt == 0L) (sin(Anim.now() / 500.0) * 1.5).toInt() else 0
        val cy = y0 + 54 + bob
        val open = if (successAt > 0L) Anim.easeOutBack(Anim.progress(successAt, 450L)) else 0f
        drawBall(g, cx, cy, 26, open, shake != 0)
        Icons.item(g, LockItems.stackFor(color), cx - 8f, cy - 8f - open * 14f, 1f)

        // Subtítulo
        val sub = when {
            mode == 1 -> Component.translatable("cobbleverseplus.lock.owner", owner)
            firstCode == null -> Component.translatable("cobbleverseplus.lock.create_hint")
            else -> Component.translatable("cobbleverseplus.lock.repeat")
        }
        g.drawCenteredString(font, sub, cx, y0 + 88, theme.textDim)

        // Casillas del código
        val slots = 8
        val sw = 14
        val sx = cx - (slots * sw) / 2
        for (i in 0 until slots) {
            val filled = i < digits.length
            val minimum = i < 4
            val x = sx + i * sw + 2
            val y = y0 + 102
            Draw.roundedRect(g, x, y, 10, 10, 4, if (filled) ballColor else Colors.withAlpha(theme.panelBgAlt, 1f))
            Draw.roundedBorder(g, x, y, 10, 10, 4, 1, if (filled) 0xFFFFFFFF.toInt() else if (minimum) theme.border else Colors.withAlpha(theme.border, 0.4f))
        }
        g.drawCenteredString(font, Component.translatable("cobbleverseplus.lock.length"), cx, y0 + 116, Colors.withAlpha(theme.textDim, 0.8f))

        // Estado
        val now = System.currentTimeMillis()
        val st = if (cooldownUntil > now) {
            Component.translatable("cobbleverseplus.lock.cooldown", (cooldownUntil - now + 999) / 1000)
        } else if (waiting) Component.translatable("cobbleverseplus.lock.checking") else status
        st?.let { g.drawCenteredString(font, font.plainSubstrByWidth(it.string, pw - 12), cx, y0 + 128, if (waiting) theme.textDim else statusColor) }
    }

    /** Poké Ball dibujada por filas: mitad superior del color del candado, banda negra y botón central. */
    private fun drawBall(g: GuiGraphics, cx: Int, cy: Int, r: Int, open: Float, flashRed: Boolean) {
        val lift = (open * 10).toInt()
        val top = if (flashRed) Colors.mix(ballColor, 0xFFFF0000.toInt(), 0.5f) else ballColor
        for (dy in -r - 1..r + 1) {
            val half = sqrt(maxOf(0.0, ((r + 1) * (r + 1) - dy * dy).toDouble())).toInt()
            val yy = cy + dy - if (dy < 0) lift else 0
            g.fill(cx - half, yy, cx + half, yy + 1, 0xFF101010.toInt())
        }
        for (dy in -r..r) {
            val half = sqrt(maxOf(0.0, (r * r - dy * dy).toDouble())).toInt()
            val c = when {
                dy < -1 -> top
                dy > 1 -> 0xFFF5F5F5.toInt()
                else -> 0xFF101010.toInt()
            }
            val yy = cy + dy - if (dy < 0) lift else 0
            g.fill(cx - half + 1, yy, cx + half - 1, yy + 1, c)
            // Brillo en la parte superior izquierda
            if (dy in -r + 3..-r / 2) g.fill(cx - half + 3, yy, cx - half + 6, yy + 1, Colors.withAlpha(0xFFFFFFFF.toInt(), 0.35f))
        }
        // Botón central
        for (dy in -9..9) {
            val outer = sqrt(maxOf(0.0, (81 - dy * dy).toDouble())).toInt()
            g.fill(cx - outer, cy + dy, cx + outer, cy + dy + 1, 0xFF101010.toInt())
        }
        for (dy in -7..7) {
            val inner = sqrt(maxOf(0.0, (49 - dy * dy).toDouble())).toInt()
            g.fill(cx - inner, cy + dy, cx + inner, cy + dy + 1, if (open > 0f) Colors.mix(0xFFFFFFFF.toInt(), 0xFF4ADE80.toInt(), open) else 0xFFFFFFFF.toInt())
        }
    }
}
