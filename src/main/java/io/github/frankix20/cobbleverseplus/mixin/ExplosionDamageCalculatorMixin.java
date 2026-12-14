package io.github.frankix20.cobbleverseplus.mixin;

import io.github.frankix20.cobbleverseplus.lock.LockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Los cofres con candado resisten explosiones (TNT, creepers, etc.). */
@Mixin(ExplosionDamageCalculator.class)
public abstract class ExplosionDamageCalculatorMixin {
    @Inject(method = "getBlockExplosionResistance", at = @At("HEAD"), cancellable = true)
    private void cvp$lockedResists(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state,
                                   FluidState fluid, CallbackInfoReturnable<Optional<Float>> cir) {
        if (state.getBlock() instanceof ChestBlock && LockManager.isLocked(level, pos)) {
            cir.setReturnValue(Optional.of(3_600_000f));
        }
    }
}
