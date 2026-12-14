package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.ChatFormatting
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component

/**
 * Tooltips contextuales: en piedras y objetos de evolución indica qué Pokémon de TU equipo
 * evolucionaría con ese objeto. Se añade al final del tooltip sin tocar el de otros mods.
 */
object TooltipHandler {
    private var hints: Map<String, List<Pair<String, String>>> = emptyMap()
    private var hintsRevision = -1

    fun register() {
        ItemTooltipCallback.EVENT.register { stack, _, _, lines ->
            if (!ConfigManager.config.tooltips || stack.isEmpty) return@register
            // En inventarios, la ficha visual ya muestra esto
            if (ConfigManager.config.itemCards &&
                net.minecraft.client.Minecraft.getInstance().screen is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>
            ) return@register
            if (PartyTracker.revision != hintsRevision) {
                hints = CobblemonBridge.evolutionHints()
                hintsRevision = PartyTracker.revision
            }
            if (hints.isEmpty()) return@register
            val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
            val matches = hints[id] ?: return@register
            lines += Component.translatable("cobbleverseplus.tooltip.evolves").withStyle(ChatFormatting.GOLD)
            for ((from, to) in matches.distinct().take(6)) {
                lines += Component.literal("  ✦ ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(from).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" → ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(to).withStyle(ChatFormatting.AQUA))
            }
        }
    }
}
