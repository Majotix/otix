package dev.otix.mixin;

import dev.otix.MacroEngine;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Zeichnet Container-Klicks für den Live-Makro-Rekorder auf. */
@Mixin(MultiPlayerGameMode.class)
public class ContainerInputMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"))
	private void otix$onContainerInput(int containerId, int slotId, int button, ContainerInput input, Player player, CallbackInfo ci) {
		MacroEngine.onRecordedContainerClick(slotId, input);
	}
}
