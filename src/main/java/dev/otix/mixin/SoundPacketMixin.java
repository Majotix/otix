package dev.otix.mixin;

import dev.otix.OtixClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class SoundPacketMixin {
	@Inject(method = "handleSoundEvent", at = @At("TAIL"))
	private void otix$onSound(ClientboundSoundPacket packet, CallbackInfo ci) {
		if (packet.getSound().value() == SoundEvents.FISHING_BOBBER_SPLASH) {
			OtixClient.onSplash(packet.getX(), packet.getY(), packet.getZ());
		}
	}
}
