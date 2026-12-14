package io.github.frankix20.cobbleverseplus.mixin;

import io.github.frankix20.cobbleverseplus.lock.LockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChestBlock.class)
public abstract class ChestBlockMixin {

    /**
     * Tolvas, vagonetas tolva, comparadores y la API de almacenamiento de Fabric obtienen el inventario
     * del cofre con este método. Si el cofre (o su otra mitad) tiene candado, no hay inventario accesible.
     */
    @Inject(method = "getContainer", at = @At("HEAD"), cancellable = true)
    private static void cvp$lockedContainer(ChestBlock chest, BlockState state, Level level, BlockPos pos,
                                            boolean ignoreBlocked, CallbackInfoReturnable<Container> cir) {
        if (LockManager.isLocked(level, pos)) cir.setReturnValue(null);
    }

    /**
     * Impide que otro jugador "pegue" un cofre al lado de uno con candado para formar un cofre doble.
     * El dueño sí puede ampliar su cofre.
     */
    @Inject(method = "candidatePartnerFacing", at = @At("HEAD"), cancellable = true)
    private void cvp$noForeignMerge(BlockPlaceContext context, Direction direction, CallbackInfoReturnable<Direction> cir) {
        if (!LockManager.canMerge(context, direction)) cir.setReturnValue(null);
    }
}
