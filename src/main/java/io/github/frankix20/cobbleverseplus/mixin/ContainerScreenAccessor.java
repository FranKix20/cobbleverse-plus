package io.github.frankix20.cobbleverseplus.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Único mixin del mod: solo LEE la posición y el tamaño de las pantallas de inventario
 * para dibujar paneles alrededor. No modifica ningún comportamiento.
 */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Accessor("leftPos")
    int cvpLeftPos();

    @Accessor("topPos")
    int cvpTopPos();

    @Accessor("imageWidth")
    int cvpImageWidth();

    @Accessor("imageHeight")
    int cvpImageHeight();

    @Accessor("hoveredSlot")
    Slot cvpHoveredSlot();
}
