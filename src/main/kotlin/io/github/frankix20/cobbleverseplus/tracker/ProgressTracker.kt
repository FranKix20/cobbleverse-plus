package io.github.frankix20.cobbleverseplus.tracker

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.config.BadgeStore
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.data.AchievementContext
import io.github.frankix20.cobbleverseplus.data.Achievements
import io.github.frankix20.cobbleverseplus.fx.Effects
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack

/** Medalla del pack (CobbleverseBadges) detectada en el registro de objetos. */
data class BadgeInfo(val id: String, val stack: ItemStack)

/**
 * Medallas sin el Badges Album: lista todas las medallas registradas, detecta cuando entran al inventario
 * y lanza la celebración. También lleva logros, tiempo de juego y el guardado periódico.
 */
object ProgressTracker {
    private const val BADGE_NS = "cobbleversebadges"
    private val EXCLUDE = listOf("case", "album", "box", "bag", "holder")

    /** Celebración de medalla en curso (la dibuja el HUD). */
    var celebration: Pair<ItemStack, Long>? = null
        private set

    private var badgeCache: List<BadgeInfo>? = null
    private var ticks = 0
    private var firstScanDone = false
    private var achievementsPrimed = false

    /** Pokédex combinada: la de Cobblemon + especies vistas y capturadas que registra el mod. */
    fun dex() = CobblemonBridge.dexSummary(
        extraSeen = StatsStore.stats.seenSpecies.toSet(),
        extraCaught = StatsStore.stats.caughtSpecies.toSet(),
    )

    fun badges(): List<BadgeInfo> {
        badgeCache?.let { return it }
        val list = ArrayList<BadgeInfo>()
        for (item in BuiltInRegistries.ITEM) {
            val id = BuiltInRegistries.ITEM.getKey(item)
            if (id.namespace != BADGE_NS) continue
            if (EXCLUDE.any { id.path.contains(it) }) continue
            list += BadgeInfo(id.toString(), ItemStack(item))
        }
        badgeCache = list
        return list
    }

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            firstScanDone = false
            achievementsPrimed = false
            celebration = null
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> StatsStore.flush() }
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (mc.player == null) return@register
            ticks++
            if (ticks % 20 == 0) StatsStore.touch { playSeconds += 1 }
            if (ticks % 40 == 0) scanBadges(mc)
            if (ticks % 100 == 0) checkAchievements()
            if (ticks % 1200 == 0) StatsStore.flush()
            celebration?.let { if (System.currentTimeMillis() - it.second > 4000L) celebration = null }
        }
    }

    private fun scanBadges(mc: Minecraft) {
        val player = mc.player ?: return
        val inv = player.inventory
        for (i in 0 until inv.containerSize) {
            val stack = inv.getItem(i)
            if (stack.isEmpty) continue
            val id = BuiltInRegistries.ITEM.getKey(stack.item)
            if (id.namespace != BADGE_NS || EXCLUDE.any { id.path.contains(it) }) continue
            if (BadgeStore.record(id.toString()) && firstScanDone) onNewBadge(stack)
        }
        firstScanDone = true
    }

    private fun onNewBadge(stack: ItemStack) {
        Journal.add("badge", stack.hoverName.string)
        if (!ConfigManager.config.medalCelebration) return
        celebration = stack.copyWithCount(1) to System.currentTimeMillis()
        Effects.sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 0.6f)
        Effects.sound(SoundEvents.PLAYER_LEVELUP, 0.8f, 0.4f)
        Minecraft.getInstance().player?.let { Effects.burst(it, Themes.current().gold, 70, gold = true) }
    }

    private fun checkAchievements() {
        val s = StatsStore.stats
        val dexSum = dex()
        val ctx = AchievementContext(
            s.captures, s.shiniesSeen, s.legendariesSeen, s.battles, s.levelUps, s.evolutions,
            BadgeStore.obtained().size, dexSum?.seen ?: 0, dexSum?.caught ?: 0,
        )
        val unlocked = Achievements.ALL.filter { it.id !in s.achievements && it.check(ctx) }
        if (unlocked.isEmpty()) {
            achievementsPrimed = true
            return
        }
        StatsStore.update { unlocked.forEach { achievements[it.id] = System.currentTimeMillis() } }
        val theme = Themes.current()
        if (unlocked.size > 3) {
            CvpToasts.show(
                Component.translatable("cobbleverseplus.achievement.many", unlocked.size),
                Component.translatable("cobbleverseplus.achievement.see_card"),
                theme.gold, durationMs = 6000L, icon = Icons.stack("minecraft:nether_star"), special = true,
            )
        } else {
            for (a in unlocked) {
                CvpToasts.show(
                    Component.translatable("cobbleverseplus.achievement.unlocked"),
                    Component.translatable("cobbleverseplus.achievement.${a.id}"),
                    theme.gold, durationMs = 6000L, icon = Icons.stack(a.icon), special = true,
                    sound = achievementsPrimed,
                )
                Journal.add("achievement", Component.translatable("cobbleverseplus.achievement.${a.id}").string)
            }
        }
        achievementsPrimed = true
    }
}
