package io.github.frankix20.cobbleverseplus.ui

import com.mojang.blaze3d.vertex.PoseStack
import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.compat.Reflect
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.resources.ResourceLocation
import org.joml.Quaternionf
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Dibuja el modelo 3D real de un Pokémon en la interfaz usando la misma función que usa Cobblemon
 * en su resumen ("drawProfilePokemon"). Cobblemon tiene dos versiones de esa función: una recibe un
 * RenderablePokemon y otra recibe (especie, aspectos). Se buscan ambas y los argumentos se rellenan
 * por TIPO. Si algo falla, se desactiva solo y el motivo aparece en la pestaña Equipo y en la sonda.
 */
object ModelRenderer {
    private val UTIL_CLASSES = listOf(
        "com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt",
        "com.cobblemon.mod.common.client.gui.GuiUtilsKt",
        "com.cobblemon.mod.common.client.gui.PokemonGuiUtils",
    )
    private val NAMES = listOf("drawProfilePokemon", "drawPortraitPokemon")
    private const val RENDERABLE = "com.cobblemon.mod.common.pokemon.RenderablePokemon"
    private val STATE_CLASSES = listOf(
        "com.cobblemon.mod.common.client.render.models.blockbench.FloatingState",
        "com.cobblemon.mod.common.client.entity.FloatingState",
        "com.cobblemon.mod.common.client.render.models.blockbench.repository.FloatingState",
        "com.cobblemon.mod.common.client.render.models.FloatingState",
    )

    private var method: Method? = null
    private var bySpecies = false
    private var stateClass: Class<*>? = null
    private var resolved = false
    private var disabled = false
    private var lastError: String? = null
    private val states = HashMap<String, Any>()

    val failed: Boolean get() = disabled || (resolved && method == null)
    val error: String? get() = lastError

    fun status(): String = when {
        disabled -> "desactivado: ${lastError ?: "?"}"
        method != null -> "OK (${method!!.declaringClass.simpleName}.${method!!.name}, ${method!!.parameterCount} parámetros" +
            (if (bySpecies) ", por especie" else ", por RenderablePokemon") + ", estado ${stateClass?.simpleName})"
        resolved -> "no encontrado: ${lastError ?: "?"}"
        else -> "aún no usado"
    }

    private fun resolve() {
        if (resolved) return
        resolved = true
        val renderableClass = try { Class.forName(RENDERABLE) } catch (_: Throwable) { null }
        val all = UTIL_CLASSES.flatMap { name ->
            val cls = try { Class.forName(name) } catch (_: Throwable) { null } ?: return@flatMap emptyList<Method>()
            cls.methods.filter { it.name in NAMES && Modifier.isStatic(it.modifiers) }
        }
        // 1) Preferir la versión que recibe un RenderablePokemon
        method = all.filter { m -> renderableClass != null && m.parameterTypes.any { it.isAssignableFrom(renderableClass) && it != Any::class.java } }
            .maxByOrNull { it.parameterCount }
        // 2) Si no existe, la versión (especie, aspectos)
        if (method == null) {
            method = all.filter { m -> m.parameterTypes.any { it == ResourceLocation::class.java } && m.parameterTypes.any { Set::class.java.isAssignableFrom(it) } }
                .maxByOrNull { it.parameterCount }
            bySpecies = method != null
        }
        val m = method
        if (m == null) {
            lastError = "no se encontró drawProfilePokemon (${all.size} candidatos)"
            return
        }
        // Clase de estado: la del parámetro si se puede crear; si no, FloatingState
        val stateParam = m.parameterTypes.firstOrNull { it.simpleName.endsWith("State") && !it.isPrimitive && !it.isEnum }
        stateClass = sequenceOf(stateParam)
            .plus(STATE_CLASSES.asSequence().map { n -> try { Class.forName(n) } catch (_: Throwable) { null } })
            .plus(stateParam?.let { sequenceOf(try { Class.forName(it.packageName + ".FloatingState") } catch (_: Throwable) { null }) } ?: emptySequence())
            .filterNotNull()
            .firstOrNull { c ->
                !Modifier.isAbstract(c.modifiers) && !c.isInterface &&
                    (stateParam == null || stateParam.isAssignableFrom(c)) &&
                    c.constructors.any { it.parameterCount == 0 }
            }
        if (stateClass == null) lastError = "no se pudo crear el estado de animación (${stateParam?.name})"
    }

    /** Dibuja un Pokémon del equipo (objeto Pokemon de Cobblemon). */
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

    /** Dibuja un RenderablePokemon (vitrina, deseos, comparador). */
    fun drawRenderable(
        g: GuiGraphics, renderable: Any?, key: String, x: Float, y: Float, size: Float,
        yawDeg: Float = 35f, partialTicks: Float = 0f,
    ): Boolean {
        if (disabled || renderable == null) return false
        resolve()
        val m = method ?: return false
        val sc = stateClass ?: return false
        try {
            val state = states.getOrPut(key) { sc.getConstructor().newInstance() }
            val speciesId: ResourceLocation? = if (bySpecies) {
                Reflect.get(Reflect.get(renderable, "species"), "resourceIdentifier") as? ResourceLocation
            } else null
            val aspects: Set<*> = if (bySpecies) (Reflect.get(renderable, "aspects") as? Set<*>) ?: emptySet<String>() else emptySet<String>()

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
                    !bySpecies && p.isInstance(renderable) -> renderable
                    bySpecies && p == ResourceLocation::class.java -> speciesId
                    bySpecies && Set::class.java.isAssignableFrom(p) -> aspects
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
            lastError = "$cause · firma: ${m.parameterTypes.joinToString { it.simpleName }}"
            disabled = true
            CobbleversePlusClient.LOGGER.warn("[modelos] No se pudo dibujar el modelo; se desactiva. {}", status(), cause)
            return false
        }
    }

    /** Libera estados de animación de Pokémon que ya no están. */
    fun retain(keys: Set<String>) {
        states.keys.retainAll(keys)
    }
}
