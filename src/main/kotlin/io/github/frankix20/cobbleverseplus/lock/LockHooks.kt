package io.github.frankix20.cobbleverseplus.lock

import net.minecraft.world.level.block.entity.BlockEntity
import java.util.Collections
import java.util.WeakHashMap

/** Registro débil de cofres con candado cargados (el cliente lo usa para dibujar los candados). */
object LockHooks {
    private val known: MutableSet<BlockEntity> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    @JvmStatic
    fun track(be: BlockEntity, locked: Boolean) {
        if (locked) known.add(be) else known.remove(be)
    }

    fun snapshot(): List<BlockEntity> = synchronized(known) { known.toList() }
}
