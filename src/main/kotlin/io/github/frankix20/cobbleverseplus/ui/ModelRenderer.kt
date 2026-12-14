package io.github.frankix20.cobbleverseplus.ui

import com.mojang.blaze3d.vertex.PoseStack
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.compat.Reflect
import net.minecraft.client.gui.GuiGraphics
import org.joml.Quaternionf
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Dibuja el modelo 3D real de un Pokémon en la interfaz usando la misma función que usa Cobblemon
 * en su resumen ("drawProfilePokemon"). Los argumentos se rellenan por TIPO, así un cambio menor
 * de firma no lo rompe. Si algo falla, se desactiva solo y la sonda informa el motivo.
 */
object ModelRenderer {
    private val UTIL_CLASSES = listOf(
        "com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt",
        "com.cobblemon.mod.common.client.gui.GuiUtilsKt",
    )
    private val STATE_CLASSES = listOf(
        "com.cobblemon.mod.common.client.render.models.blockbench.FloatingState",
        "com.cobblemon.mod.common.client.entity.FloatingState",
        "com.cobblemon.mod.common.client.render.models.blockbench.repository.FloatingState",
    )

    private var method: Method? = null
    private var stateClass: Class<*>? = null
    private var resolved = false
    private var disabled = false
    private var lastError: String? = null
    private val states = HashMap<String, Any>()

    fun status(): String = when {
        disabled -> "desactivado: ${lastError ?: "?"}"
        method != null -> "OK (${method!!.declaringClass.simpleName}.${method!!.name}, ${method!!.parameterCount} parámetros)"
        resolved -> "no encontrado: ${lastError ?: "?"}"
        else -> "aún no usado"
    }

    private fun resolve() {
        if (resolved) return
        resolved = true
        for (name in UTIL_CLASSES) {
            val cls = try { Class.forName(name) } catch (_: Throwable) { continue }
            val m = cls.methods
                .filter { it.name == "drawProfilePokemon" && Modifier.isStatic(it.modifiers) && !it.name.contains("$") }
                .maxByOrNull { it.parameterCount }
            if (m != null) {
                method = m
                break
            }
        }
        stateClass = STATE_CLASSES.firstNotNullOfOrNull { n -> try { Class.forName(n) } catch (_: Throwable) { null } }
        if (method == null) lastError = "drawProfilePokemon no existe en esta versión de Cobblemon"
        else if (stateClass == null) lastError = "FloatingState no encontrado"
    }

    /**
     * Dibuja el Pokémon centrado horizontalmente en [x], con los pies en [y].
     * [size] es la altura aproximada en píxeles de GUI. Devuelve false si no se pudo.
     */
    fun draw(
        g: GuiGraphics, pokemon: Any?, key: String, x: Float, y: Float, size: Float,
        yawDeg: Float = 35f, partialTicks: Float = 0f,
    ): Boolean {
        if (disabled || pokemon == null) return false
        val renderable = try { Reflect.call(pokemon, "asRenderablePokemon") } catch (_: Throwable) { null }
        if (renderable == null) {
            lastError = "asRenderablePokemon no disponible"
            return false
        }
        return drawRenderable(g, renderable, key, x, y, size, yawDeg, partialTicks)
    }

    /** Igual que [draw] pero con un RenderablePokemon ya construido (vitrina, deseos). */
    fun drawRenderable(
        g: GuiGraphics, renderable: Any?, key: String, x: Float, y: Float, size: Float,
        yawDeg: Float = 35f, partialTicks: Float = 0f,
    ): Boolean {
        if (disabled || renderable == null) return false
        resolve()
        val m = method ?: return false
        val sc = stateClass ?: return false
        try {
            val state = states.getOrPut(key) { sc.getDeclaredConstructor().newInstance() }

            g.flush()
            val pose = g.pose()
            pose.pushPose()
            pose.translate(x, y, 100f)
            pose.scale(2.5f, 2.5f, 1f)

            val rotation = Quaternionf().rotationXYZ(Math.toRadians(13.0).toFloat(), Math.toRadians(yawDeg.toDouble()).toFloat(), 0f)
            val floats = ArrayDeque(listOf(partialTicks, size / 5.5f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, 0f))
            val bools = ArrayDeque(listOf(true, false, false, false))
            val args = m.parameterTypes.map { p ->
                when {
                    p.isInstance(renderable) -> renderable
                    p == PoseStack::class.java -> pose
                    p == Quaternionf::class.java -> rotation
                    p.isEnum -> p.enumConstants?.firstOrNull { it.toString() == "PROFILE" } ?: p.enumConstants?.firstOrNull()
                    p.isInstance(state) -> state
                    p == java.lang.Float.TYPE -> floats.removeFirstOrNull() ?: 0f
                    p == java.lang.Boolean.TYPE -> bools.removeFirstOrNull() ?: false
                    p == Integer.TYPE -> 0
                    else -> null
                }
            }
            try {
                m.invoke(null, *args.toTypedArray())
            } finally {
                pose.popPose()
                g.flush()
            }
            return true
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            lastError = cause.toString()
            disabled = true
            CobbleversePlusClient.LOGGER.warn("[modelos] No se pudo dibujar el modelo; se desactiva", cause)
            return false
        }
    }

    /** Libera estados de animación de Pokémon que ya no están. */
    fun retain(keys: Set<String>) {
        states.keys.retainAll(keys)
    }
}
