package io.github.frankix20.cobbleverseplus.compat

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Lectura tolerante de objetos de OTROS mods (nunca de clases de Minecraft, que en producción
 * tienen nombres ofuscados). Si un nombre cambia en una actualización, devuelve null en vez de crashear.
 */
object Reflect {
    private val methodCache = ConcurrentHashMap<String, Method?>()
    private val fieldCache = ConcurrentHashMap<String, Field?>()

    fun kotlinObject(className: String): Any? = try {
        Class.forName(className).getField("INSTANCE").get(null)
    } catch (_: Throwable) {
        null
    }

    /** Prueba cada nombre como getX(), isX(), x() y como campo x. Devuelve el primer valor no nulo. */
    fun get(target: Any?, vararg names: String): Any? {
        if (target == null) return null
        for (name in names) {
            val cap = name.replaceFirstChar { it.uppercaseChar() }
            for (candidate in arrayOf("get$cap", "is$cap", name)) {
                val m = method(target.javaClass, candidate) ?: continue
                val value = try { m.invoke(target) } catch (_: Throwable) { null }
                if (value != null) return value
            }
            val f = field(target.javaClass, name)
            if (f != null) {
                val value = try { f.get(target) } catch (_: Throwable) { null }
                if (value != null) return value
            }
        }
        return null
    }

    /** true si existe algún getter o campo con ese nombre (aunque su valor sea null). */
    fun has(target: Any?, name: String): Boolean {
        if (target == null) return false
        val cap = name.replaceFirstChar { it.uppercaseChar() }
        return method(target.javaClass, "get$cap") != null ||
            method(target.javaClass, "is$cap") != null ||
            field(target.javaClass, name) != null
    }

    fun string(target: Any?, vararg names: String): String? {
        val v = get(target, *names) ?: return null
        return if (v is net.minecraft.network.chat.Component) v.string else v.toString()
    }

    /** Lista los métodos sin parámetros de un objeto (para diagnosticar nombres cambiados). */
    fun describe(target: Any?, limit: Int = 40): String {
        if (target == null) return "null"
        val names = sortedSetOf<String>()
        var c: Class<*>? = target.javaClass
        while (c != null && c != Any::class.java) {
            c.declaredMethods
                .filter { it.parameterCount == 0 && !it.isSynthetic && !it.name.contains('$') }
                .mapTo(names) { it.name }
            c = c.superclass
        }
        val shown = names.take(limit).joinToString(", ")
        return if (names.size > limit) "$shown …(+${names.size - limit})" else shown
    }

    fun int(target: Any?, vararg names: String): Int? = (get(target, *names) as? Number)?.toInt()

    fun bool(target: Any?, vararg names: String): Boolean? = get(target, *names) as? Boolean

    private fun method(cls: Class<*>, name: String): Method? =
        methodCache.computeIfAbsent("${cls.name}#$name") {
            var c: Class<*>? = cls
            var found: Method? = null
            while (c != null && found == null) {
                found = c.declaredMethods.firstOrNull { it.name == name && it.parameterCount == 0 }
                c = c.superclass
            }
            found?.also { try { it.isAccessible = true } catch (_: Throwable) {} }
        }

    private fun field(cls: Class<*>, name: String): Field? =
        fieldCache.computeIfAbsent("${cls.name}.$name") {
            var c: Class<*>? = cls
            var found: Field? = null
            while (c != null && found == null) {
                found = c.declaredFields.firstOrNull { it.name == name }
                c = c.superclass
            }
            found?.also { try { it.isAccessible = true } catch (_: Throwable) {} }
        }
}
