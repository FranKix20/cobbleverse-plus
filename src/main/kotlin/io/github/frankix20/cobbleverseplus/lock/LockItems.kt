package io.github.frankix20.cobbleverseplus.lock

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
import net.minecraft.ChatFormatting
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag

/** Candado de bonguri: se usa en un cofre para ponerle código. */
class LockItem(val color: String, props: Item.Properties) : Item(props) {
    override fun appendHoverText(stack: ItemStack, context: Item.TooltipContext, lines: MutableList<Component>, flag: TooltipFlag) {
        lines += Component.translatable("item.cobbleverseplus.lock.tip1").withStyle(ChatFormatting.GRAY)
        lines += Component.translatable("item.cobbleverseplus.lock.tip2").withStyle(ChatFormatting.DARK_GRAY)
    }
}

/** Llave del candado: agachado + clic derecho en un cofre tuyo para quitarle el candado. */
class LockKeyItem(props: Item.Properties) : Item(props) {
    override fun appendHoverText(stack: ItemStack, context: Item.TooltipContext, lines: MutableList<Component>, flag: TooltipFlag) {
        lines += Component.translatable("item.cobbleverseplus.lock_key.tip1").withStyle(ChatFormatting.GRAY)
        lines += Component.translatable("item.cobbleverseplus.lock_key.tip2").withStyle(ChatFormatting.DARK_GRAY)
    }
}

object LockItems {
    /** Los 7 colores de bonguri de Cobblemon y el color que usa la interfaz. */
    val COLORS: Map<String, Int> = linkedMapOf(
        "red" to 0xFFE53935.toInt(),
        "yellow" to 0xFFFDD835.toInt(),
        "green" to 0xFF43A047.toInt(),
        "blue" to 0xFF1E88E5.toInt(),
        "pink" to 0xFFF06292.toInt(),
        "black" to 0xFF37474F.toInt(),
        "white" to 0xFFECEFF1.toInt(),
    )

    val LOCKS = LinkedHashMap<String, LockItem>()
    lateinit var KEY: LockKeyItem
        private set

    fun register() {
        for (color in COLORS.keys) {
            val item = LockItem(color, Item.Properties().stacksTo(16))
            Registry.register(BuiltInRegistries.ITEM, id("${color}_apricorn_lock"), item)
            LOCKS[color] = item
        }
        KEY = Registry.register(BuiltInRegistries.ITEM, id("lock_key"), LockKeyItem(Item.Properties().stacksTo(1)))

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register { entries ->
            LOCKS.values.forEach { entries.accept(it) }
            entries.accept(KEY)
        }
    }

    fun stackFor(color: String): ItemStack = ItemStack(LOCKS[color] ?: LOCKS.values.first())

    fun colorOf(color: String): Int = COLORS[color] ?: 0xFFE53935.toInt()

    private fun id(path: String) = ResourceLocation.fromNamespaceAndPath("cobbleverseplus", path)
}
