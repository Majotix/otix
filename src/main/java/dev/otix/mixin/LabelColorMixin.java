package dev.otix.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Vanillas dunkelgraue Container-Beschriftung wäre auf dunklem Grund unlesbar. */
@Mixin(GuiGraphicsExtractor.class)
public class LabelColorMixin {
	@ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 2)
	private int otix$lightLabel(int color) {
		return color == 0xFF404040 ? 0xFFD9C8F5 : color;
	}
}
