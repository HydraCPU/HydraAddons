package com.hydraaddons.mixin;

import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.general.info.ForeignBossEvents;
import com.hydraaddons.slayer.SlayerChatPipeline;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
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
		if (packet.overlay()) return;
		try {
			SlayerChatPipeline.INSTANCE.systemPacket(packet.content());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("system chat", error);
		}
	}

	@Inject(method = "handleSystemChat", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleOverlay(Lnet/minecraft/network/chat/Component;)V"))
	private void hydraaddons_overlayActionBar(ClientboundSystemChatPacket packet, CallbackInfo callback) {
		Component content = packet.content();
		if (content == null) return;
		try {
			SlayerChatPipeline.INSTANCE.overlayActionBar(content);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("overlay action bar", error);
		}
	}

	@Inject(method = "handleDamageEvent", at = @At("TAIL"))
	private void hydraaddons_bossDamage(ClientboundDamageEventPacket packet, CallbackInfo callback) {
		try {
			ForeignBossEvents.INSTANCE.damage(packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("damage event", error);
		}
	}

	@Inject(method = "handleEntityEvent", at = @At("TAIL"))
	private void hydraaddons_bossDeath(ClientboundEntityEventPacket packet, CallbackInfo callback) {
		try {
			ForeignBossEvents.INSTANCE.death(packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("entity event", error);
		}
	}

	@Inject(method = "setActionBarText", at = @At("TAIL"))
	private void hydraaddons_soulcryActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo callback) {
		Component text = packet.text();
		if (text == null) return;
		try {
			SlayerChatPipeline.INSTANCE.actionBar(text);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("action bar", error);
		}
	}

	@Inject(method = "handleSoundEvent", at = @At("TAIL"))
	private void hydraaddons_soulcrySound(ClientboundSoundPacket packet, CallbackInfo callback) {
		try {
			SlayerAutoSwapService.INSTANCE.sound(packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("sound event", error);
		}
	}
}
