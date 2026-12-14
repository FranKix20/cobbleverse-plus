package io.github.frankix20.cobbleverseplus.tracker

import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.WorldMonView
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.ui.Icons
import io.github.frankix20.cobbleverseplus.data.SpecialSpecies
import io.github.frankix20.cobbleverseplus.fx.Effects
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.phys.HitResult
import java.util.UUID

/** Aviso activo de spawn raro (dibuja una flecha en el HUD mientras dure). */
data class RareAlert(val mon: WorldMonView, val kind: String, val color: Int, val expiresAt: Long, val createdAt: Long = System.currentTimeMillis())

/**
 * Escanea Pokémon cercanos: avisos de spawn raro, auras y el objetivo de la ficha al apuntar.
 * El escaneo pesado corre cada 5 ticks; el rayo de la ficha, cada 2.
 */
object WorldScanner {
    var nearby: List<WorldMonView> = emptyList()
        private set
    var lookTarget: WorldMonView? = null
        private set
    val alerts = ArrayList<RareAlert>()

    private val alerted = HashSet<UUID>()
    private val encountered = HashSet<UUID>()
    private var ticks = 0

    private const val SCAN_RANGE = 64.0
    private const val LOOK_RANGE = 24.0

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> reset() }
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (mc.player == null || mc.level == null) return@register
            ticks++
            if (ticks % 5 == 0) scan(mc)
            if (ticks % 2 == 0) updateLook(mc)
            if (ticks % 4 == 0) auras()
            val now = System.currentTimeMillis()
            alerts.removeIf { it.expiresAt < now || it.mon.entity.isRemoved }
        }
    }

    private fun reset() {
        nearby = emptyList()
        lookTarget = null
        alerts.clear()
        alerted.clear()
        encountered.clear()
    }

    private fun scan(mc: Minecraft) {
        nearby = CobblemonBridge.nearby(mc, SCAN_RANGE)
        val cfg = ConfigManager.config
        val theme = Themes.current()
        val target = StatsStore.stats.huntTarget
        for (m in nearby) {
            if (m.wild == false) continue
            val uuid = m.entity.uuid
            if (encountered.add(uuid)) {
                StatsStore.touch {
                    encounters[m.speciesId] = (encounters[m.speciesId] ?: 0) + 1
                    m.speciesKey?.let { if (it !in seenSpecies) seenSpecies.add(it) }
                }
                if (target != null && m.speciesId.equals(target, ignoreCase = true) && !(m.shiny && cfg.alertShiny)) {
                    alerted += uuid
                    val dist = mc.player!!.distanceTo(m.entity).toInt()
                    CvpToasts.show(
                        Component.translatable("cobbleverseplus.alert.hunt"),
                        Component.translatable("cobbleverseplus.alert.body", m.species, m.level, dist),
                        theme.accent2, durationMs = 7000L, sound = false, icon = Icons.stack("minecraft:spyglass"),
                    )
                    Effects.sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f, 0.8f)
                    if (cfg.alertArrow) alerts += RareAlert(m, "hunt", theme.accent2, System.currentTimeMillis() + 20_000L)
                    continue
                }
                val wishId = m.speciesId.lowercase().filter { it.isLetterOrDigit() }
                if (wishId in StatsStore.stats.wishlist && !(m.shiny && cfg.alertShiny)) {
                    alerted += uuid
                    val dist = mc.player!!.distanceTo(m.entity).toInt()
                    CvpToasts.show(
                        Component.translatable("cobbleverseplus.alert.wish"),
                        Component.translatable("cobbleverseplus.alert.body", m.species, m.level, dist),
                        theme.gold, durationMs = 7000L, sound = false, icon = Icons.stack("minecraft:nether_star"), special = true,
                    )
                    Effects.sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.8f)
                    if (cfg.alertArrow) alerts += RareAlert(m, "hunt", theme.gold, System.currentTimeMillis() + 20_000L)
                    continue
                }
            }
            if (!cfg.rareAlerts) continue
            if (uuid in alerted) continue
            val special = SpecialSpecies.classify(m.speciesId, m.labels)
            val shiny = m.shiny && cfg.alertShiny
            val legendary = special != null && cfg.alertLegendary
            if (!shiny && !legendary) continue
            alerted += uuid

            val kind = when {
                special != null -> special.name.lowercase()
                else -> "shiny"
            }
            val color = when {
                m.shiny -> theme.gold
                else -> TypePalette.color(m.primaryType)
            }
            StatsStore.update {
                if (m.shiny) shiniesSeen++
                if (special != null) legendariesSeen++
            }
            val dist = mc.player!!.distanceTo(m.entity).toInt()
            val title = if (m.shiny && special != null) "cobbleverseplus.alert.shiny_special" else "cobbleverseplus.alert.$kind"
            CvpToasts.show(
                Component.translatable(title),
                Component.translatable("cobbleverseplus.alert.body", m.species, m.level, dist),
                color,
                durationMs = 7000L,
                sound = false,
                icon = Icons.stack(if (m.shiny) "minecraft:glowstone_dust" else "minecraft:nether_star"),
                special = true,
            )
            Journal.add(if (m.shiny) "shiny_seen" else "legend_seen", "${m.species} · Nv. ${m.level}", m.primaryType)
            Effects.sound(SoundEvents.AMETHYST_BLOCK_CHIME, if (m.shiny) 1.6f else 0.8f, 0.9f)
            Effects.sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 0.4f)
            if (cfg.alertArrow) alerts += RareAlert(m, kind, color, System.currentTimeMillis() + 20_000L)
        }
    }

    private fun updateLook(mc: Minecraft) {
        if (!ConfigManager.config.lookCard) {
            lookTarget = null
            return
        }
        val player = mc.player ?: return
        val eye = player.getEyePosition(1f)
        val look = player.getViewVector(1f)
        val blockHit = player.pick(LOOK_RANGE, 1f, false)
        val maxDist = if (blockHit.type != HitResult.Type.MISS) blockHit.location.distanceTo(eye) else LOOK_RANGE
        val end = eye.add(look.scale(maxDist))

        var best: WorldMonView? = null
        var bestDist = Double.MAX_VALUE
        for (m in nearby) {
            val e = m.entity
            if (e.isRemoved || e === player.vehicle) continue
            val box = e.boundingBox.inflate(0.3)
            if (box.contains(eye)) continue
            val hit = box.clip(eye, end)
            if (hit.isPresent) {
                val d = hit.get().distanceTo(eye)
                if (d < bestDist) {
                    bestDist = d
                    best = m
                }
            }
        }
        lookTarget = best
    }

    private fun auras() {
        val cfg = ConfigManager.config
        if (!cfg.auras) return
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val theme = Themes.current()
        for (m in nearby) {
            val e = m.entity
            if (e.isRemoved || e.isInvisible || e.distanceToSqr(player) > 24.0 * 24.0) continue
            if (m.shiny) Effects.sparkle(e, theme.gold, 0.55f)
            if (SpecialSpecies.classify(m.speciesId, m.labels) != null) {
                Effects.sparkle(e, TypePalette.color(m.primaryType), 0.45f)
            }
        }
    }
}
