package com.hydraaddons.mixin;

import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
	@Inject(method = "setActionBarText", at = @At("TAIL"))
	private void hydraaddons_soulcryActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo callback) {
		SlayerAutoSwapService.INSTANCE.actionBar(packet.text().getString());
	}

	@Inject(method = "handleSoundEvent", at = @At("TAIL"))
	private void hydraaddons_soulcrySound(ClientboundSoundPacket packet, CallbackInfo callback) {
		SlayerAutoSwapService.INSTANCE.sound(packet);
	}
}
