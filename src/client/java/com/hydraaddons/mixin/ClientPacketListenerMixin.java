package com.hydraaddons.mixin;

import com.hydraaddons.slayer.general.info.ForeignBossEvents;
import com.hydraaddons.slayer.general.info.SlayerInfoService;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
	@Inject(method = "handleSystemChat", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
	private void hydraaddons_slayerMessage(ClientboundSystemChatPacket packet, CallbackInfo callback) {
		SlayerInfoService.INSTANCE.receive(packet.content());
	}

	@Inject(method = "handleDamageEvent", at = @At("TAIL"))
	private void hydraaddons_bossDamage(ClientboundDamageEventPacket packet, CallbackInfo callback) {
		ForeignBossEvents.INSTANCE.damage(packet);
	}

	@Inject(method = "handleEntityEvent", at = @At("TAIL"))
	private void hydraaddons_bossDeath(ClientboundEntityEventPacket packet, CallbackInfo callback) {
		ForeignBossEvents.INSTANCE.death(packet);
	}

	@Inject(method = "setActionBarText", at = @At("TAIL"))
	private void hydraaddons_soulcryActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo callback) {
		SlayerAutoSwapService.INSTANCE.actionBar(packet.text().getString());
	}

	@Inject(method = "handleSoundEvent", at = @At("TAIL"))
	private void hydraaddons_soulcrySound(ClientboundSoundPacket packet, CallbackInfo callback) {
		SlayerAutoSwapService.INSTANCE.sound(packet);
	}
}
