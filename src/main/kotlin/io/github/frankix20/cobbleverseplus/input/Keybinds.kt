package io.github.frankix20.cobbleverseplus.input

import com.mojang.blaze3d.platform.InputConstants
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.HubScreen
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

/** O y U son las únicas letras libres en el keybindings.txt del modpack. */
object Keybinds {
    private const val CATEGORY = "key.categories.cobbleverseplus"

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
}
