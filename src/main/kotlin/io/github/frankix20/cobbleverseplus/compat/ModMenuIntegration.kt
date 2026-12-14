package io.github.frankix20.cobbleverseplus.compat

import com.terraformersmc.modmenu.api.ConfigScreenFactory
import com.terraformersmc.modmenu.api.ModMenuApi
import io.github.frankix20.cobbleverseplus.ui.HubScreen
import io.github.frankix20.cobbleverseplus.ui.HubTab

/** Solo se carga si Mod Menu está instalado (entrypoint "modmenu"). */
class ModMenuIntegration : ModMenuApi {
    override fun getModConfigScreenFactory(): ConfigScreenFactory<*> =
        ConfigScreenFactory<HubScreen> { parent -> HubScreen(parent, HubTab.SETTINGS) }
}
