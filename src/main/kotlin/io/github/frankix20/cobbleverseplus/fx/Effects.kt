package io.github.frankix20.cobbleverseplus.fx

import io.github.frankix20.cobbleverseplus.config.ConfigManager
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.Entity
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Efectos visuales con partículas vanilla (las entienden Sodium, Iris y los shaders del pack).
 * Todo respeta el presupuesto de partículas de la configuración.
 */
object Effects {
    private val budget: Float
        get() = when (ConfigManager.config.particleBudget) {
            0 -> 0.3f
            1 -> 0.6f
            else -> 1f
        }

    fun dust(color: Int, scale: Float = 1f): DustParticleOptions {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return DustParticleOptions(Vector3f(r, g, b), scale)
    }

    private fun add(p: ParticleOptions, x: Double, y: Double, z: Double, vx: Double, vy: Double, vz: Double) {
        Minecraft.getInstance().level?.addParticle(p, x, y, z, vx, vy, vz)
    }

    /** Explosión circular de color alrededor de una entidad (capturas, evoluciones). */
    fun burst(entity: Entity, color: Int, count: Int = 40, gold: Boolean = false) {
        val n = (count * budget).toInt().coerceAtLeast(6)
        val cx = entity.x
        val cy = entity.y + entity.bbHeight * 0.6
        val cz = entity.z
        val main = dust(color, 1.3f)
        for (i in 0 until n) {
            val a = i * (Math.PI * 2 / n)
            val speed = 0.12 + Random.nextDouble() * 0.12
            add(main, cx, cy, cz, cos(a) * speed, 0.05 + Random.nextDouble() * 0.15, sin(a) * speed)
        }
        val extra = if (gold) ParticleTypes.END_ROD else ParticleTypes.FIREWORK
        for (i in 0 until n / 3) {
            add(
                extra, cx, cy, cz,
                (Random.nextDouble() - 0.5) * 0.3, Random.nextDouble() * 0.3, (Random.nextDouble() - 0.5) * 0.3
            )
        }
    }

    /** Destello suave y continuo (auras de shiny y legendarios). Se llama pocas veces por segundo. */
    fun sparkle(entity: Entity, color: Int, chance: Float) {
        if (Random.nextFloat() > chance * budget) return
        val w = entity.bbWidth.toDouble()
        val h = entity.bbHeight.toDouble()
        val x = entity.x + (Random.nextDouble() - 0.5) * w * 1.4
        val y = entity.y + Random.nextDouble() * h * 1.1
        val z = entity.z + (Random.nextDouble() - 0.5) * w * 1.4
        add(dust(color, 0.9f), x, y, z, 0.0, 0.02, 0.0)
        if (Random.nextFloat() < 0.25f) add(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0, 0.03, 0.0)
    }

    /** Espiral ascendente (subida de nivel). */
    fun spiral(entity: Entity, color: Int) {
        val n = (18 * budget).toInt().coerceAtLeast(5)
        val p = dust(color, 1f)
        for (i in 0 until n) {
            val a = i * 0.7
            val y = entity.y + i * (entity.bbHeight / n)
            add(p, entity.x + cos(a) * 0.6, y, entity.z + sin(a) * 0.6, 0.0, 0.04, 0.0)
        }
    }

    fun sound(event: SoundEvent, pitch: Float = 1f, volume: Float = 0.5f) {
        if (!ConfigManager.config.alertSounds) return
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(event, pitch, volume))
    }
}
