package io.github.frankix20.cobbleverseplus.lock

import net.minecraft.nbt.CompoundTag
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Datos de un candado. El código NUNCA se guarda: solo una sal aleatoria y un hash PBKDF2.
 * Al cliente se le envía una versión sin sal ni hash (solo para dibujar el candado).
 */
class LockData(
    val id: UUID,
    val owner: UUID,
    val ownerName: String,
    val color: String,
    val salt: String?,
    val hash: String?,
) {
    fun toTag(full: Boolean): CompoundTag {
        val tag = CompoundTag()
        tag.putUUID("id", id)
        tag.putUUID("owner", owner)
        tag.putString("ownerName", ownerName)
        tag.putString("color", color)
        if (full && salt != null && hash != null) {
            tag.putString("salt", salt)
            tag.putString("hash", hash)
        }
        return tag
    }

    /** Compara en tiempo constante para no filtrar información por tiempos de respuesta. */
    fun matches(code: String): Boolean {
        val s = salt ?: return false
        val h = hash ?: return false
        return MessageDigest.isEqual(hash(code, s).toByteArray(), h.toByteArray())
    }

    companion object {
        private const val ITERATIONS = 20_000
        private val random = SecureRandom()

        /** Códigos válidos: solo dígitos, de 4 a 8. */
        val CODE_REGEX = Regex("^[0-9]{4,8}$")

        @JvmStatic
        fun fromTag(tag: CompoundTag): LockData? = try {
            LockData(
                id = tag.getUUID("id"),
                owner = tag.getUUID("owner"),
                ownerName = tag.getString("ownerName"),
                color = tag.getString("color").ifEmpty { "red" },
                salt = tag.getString("salt").ifEmpty { null },
                hash = tag.getString("hash").ifEmpty { null },
            )
        } catch (_: Exception) {
            null
        }

        fun create(owner: UUID, ownerName: String, color: String, code: String): LockData {
            val saltBytes = ByteArray(16).also { random.nextBytes(it) }
            val salt = Base64.getEncoder().encodeToString(saltBytes)
            return LockData(UUID.randomUUID(), owner, ownerName, color, salt, hash(code, salt))
        }

        private fun hash(code: String, salt: String): String {
            val spec = PBEKeySpec(code.toCharArray(), Base64.getDecoder().decode(salt), ITERATIONS, 256)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            spec.clearPassword()
            return Base64.getEncoder().encodeToString(bytes)
        }
    }
}
