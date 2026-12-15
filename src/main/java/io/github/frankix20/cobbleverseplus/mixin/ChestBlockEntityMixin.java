package io.github.frankix20.cobbleverseplus.mixin;

import io.github.frankix20.cobbleverseplus.lock.LockData;
import io.github.frankix20.cobbleverseplus.lock.LockHolder;
import io.github.frankix20.cobbleverseplus.lock.LockHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guarda el candado dentro del propio cofre (también los cofres trampa, que heredan de este).
 * - En disco: id, dueño, color, sal y hash del código (nunca el código).
 * - Al cliente: solo id, dueño y color (para dibujar el candado), NUNCA la sal ni el hash.
 * Si el cofre se destruye, el candado desaparece con él.
 */
@Mixin(ChestBlockEntity.class)
public abstract class ChestBlockEntityMixin extends RandomizableContainerBlockEntity implements LockHolder {
    @Unique
    private static final String CVP_KEY = "cobbleverseplus_lock";

    @Unique
    private LockData cvpLockData;

    protected ChestBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public LockData getCvpLock() {
        return cvpLockData;
    }

    @Override
    public void setCvpLock(LockData lock) {
        this.cvpLockData = lock;
        LockHooks.track(this, lock != null);
        this.setChanged();
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void cvp$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (cvpLockData != null) tag.put(CVP_KEY, cvpLockData.toTag(true));
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void cvp$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        cvpLockData = tag.contains(CVP_KEY) ? LockData.fromTag(tag.getCompound(CVP_KEY)) : null;
        LockHooks.track(this, cvpLockData != null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        if (cvpLockData != null) tag.put(CVP_KEY, cvpLockData.toTag(false));
        // Marca fija: un paquete vacío es ignorado por el cliente y el candado quitado seguiría dibujándose.
        tag.putBoolean("cobbleverseplus_sync", true);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
