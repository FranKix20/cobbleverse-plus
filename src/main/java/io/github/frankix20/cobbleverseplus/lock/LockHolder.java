package io.github.frankix20.cobbleverseplus.lock;

/**
 * Interfaz que el mixin añade a los cofres (ChestBlockEntity) para guardar su candado.
 * En Kotlin se usa como la propiedad "cvpLock".
 */
public interface LockHolder {
    LockData getCvpLock();

    void setCvpLock(LockData lock);
}
