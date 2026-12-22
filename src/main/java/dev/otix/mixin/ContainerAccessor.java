package dev.otix.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerAccessor {
	@Accessor("leftPos") int otix$left();
	@Accessor("topPos") int otix$top();
	@Accessor("imageHeight") int otix$height();
}
