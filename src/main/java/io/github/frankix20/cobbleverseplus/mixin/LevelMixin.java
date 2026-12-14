package io.github.frankix20.cobbleverseplus.mixin;

import io.github.frankix20.cobbleverseplus.lock.LockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entidades que rompen bloques (por ejemplo el Wither) no pueden destruir cofres con candado. */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
    private void cvp$protectLocked(BlockPos pos, boolean drop, Entity entity, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        if (entity != null && !(entity instanceof Player) && LockManager.isLocked((Level) (Object) this, pos)) {
            cir.setReturnValue(false);
        }
    }
}
