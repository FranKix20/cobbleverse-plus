package io.github.frankix20.cobbleverseplus.input

import com.mojang.blaze3d.platform.InputConstants
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.HubScreen
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

object Keybinds {
    private const val CATEGORY = "key.categories.cobbleverseplus"

    /** Teclas de respaldo, en orden de preferencia, si la por defecto choca con otro mod. */
    private val HUB_CANDIDATES = intArrayOf(
        GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_APOSTROPHE, GLFW.GLFW_KEY_SEMICOLON,
        GLFW.GLFW_KEY_BACKSLASH, GLFW.GLFW_KEY_KP_0, GLFW.GLFW_KEY_KP_5,
    )
    private val RADIAL_CANDIDATES = intArrayOf(
        GLFW.GLFW_KEY_U, GLFW.GLFW_KEY_COMMA, GLFW.GLFW_KEY_PERIOD,
        GLFW.GLFW_KEY_KP_1, GLFW.GLFW_KEY_KP_2,
    )

    lateinit var openHub: KeyMapping
        private set
    lateinit var radial: KeyMapping
        private set

    fun register() {
        openHub = KeyBindingHelper.registerKeyBinding(
            KeyMapping("key.cobbleverseplus.hub", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY)
        )
        radial = KeyBindingHelper.registerKeyBinding(
            KeyMapping("key.cobbleverseplus.radial", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY)
        )

        // Cuando ya cargaron todos los mods y options.txt: revisar conflictos una sola vez.
        ClientLifecycleEvents.CLIENT_STARTED.register { mc -> resolveConflicts(mc) }

        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            while (openHub.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(HubScreen(null))
            }
            while (radial.consumeClick()) {
                // Etapa 1: menú radial de Poké Balls. Por ahora solo confirma que la tecla funciona.
                CvpToasts.show(
                    Component.translatable("cobbleverseplus.radial.title"),
                    Component.translatable("cobbleverseplus.radial.soon"),
                    Themes.current().accent2,
                    durationMs = 2500L,
                )
            }
        }
    }

    private fun resolveConflicts(mc: Minecraft) {
        if (ConfigManager.config.keysAutoResolved) return
        var changed = false
        changed = fix(mc, openHub, HUB_CANDIDATES) or changed
        changed = fix(mc, radial, RADIAL_CANDIDATES) or changed
        if (changed) {
            KeyMapping.resetMapping()
            mc.options.save()
        }
        ConfigManager.update { keysAutoResolved = true }
    }

    /** Si [km] comparte tecla con otra acción, la mueve a la primera candidata libre. */
    private fun fix(mc: Minecraft, km: KeyMapping, candidates: IntArray): Boolean {
        val others = mc.options.keyMappings.filter { it !== km }
        if (km.isUnbound || others.none { it.same(km) }) return false

        val clashWith = others.filter { it.same(km) }.joinToString { it.name }
        val free = candidates
            .map { InputConstants.Type.KEYSYM.getOrCreate(it) }
            .firstOrNull { key -> others.none { o -> o.saveString() == key.name } }

        if (free == null) {
            CobbleversePlusClient.LOGGER.warn("Tecla {} en conflicto con [{}] y sin alternativa libre", km.name, clashWith)
            return false
        }
        CobbleversePlusClient.LOGGER.info("Tecla {} chocaba con [{}]; reasignada a {}", km.name, clashWith, free.name)
        km.setKey(free)
        return true
    }
}
