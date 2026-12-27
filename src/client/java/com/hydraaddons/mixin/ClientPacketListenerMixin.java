package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.ArchitectDraftService;
import com.hydraaddons.dungeon.AutoCloseChestService;
import com.hydraaddons.dungeon.AutoGfsService;
import com.hydraaddons.dungeon.AutoRequeueService;
import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.dungeon.DoorKeysService;
import com.hydraaddons.dungeon.DungeonAbilitiesService;
import com.hydraaddons.dungeon.DungeonMapService;
import com.hydraaddons.dungeon.DungeonWaypointsService;
import com.hydraaddons.dungeon.IHateDoorsService;
import com.hydraaddons.dungeon.LeapMenuService;
import com.hydraaddons.dungeon.MageBeamService;
import com.hydraaddons.dungeon.MaskTimersService;
import com.hydraaddons.dungeon.PartyHelperService;
import com.hydraaddons.dungeon.RagnarockService;
import com.hydraaddons.dungeon.RunSplitsService;
import com.hydraaddons.dungeon.SecretsService;
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.general.info.ForeignBossEvents;
import com.hydraaddons.slayer.SlayerChatPipeline;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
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
			Minecraft mc = Minecraft.getInstance();
			Component content = packet.content();
			SlayerChatPipeline.INSTANCE.systemPacket(content);
			DungeonMapService.INSTANCE.chat(content);
			PuzzleSolversService.INSTANCE.onChat(mc, content);
			DungeonAbilitiesService.INSTANCE.onChat(mc, content);
			MaskTimersService.INSTANCE.onChat(mc, content);
			BloodCampService.INSTANCE.onChat(content);
			LeapMenuService.INSTANCE.onChat(mc, content);
			ArchitectDraftService.INSTANCE.onChat(mc, content);
			AutoGfsService.INSTANCE.onChat(mc, content);
			RunSplitsService.INSTANCE.onChat(mc, content);
			PartyHelperService.INSTANCE.onChat(mc, content);
			AutoRequeueService.INSTANCE.onChat(mc, content);
			RagnarockService.INSTANCE.onChat(mc, content);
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
			DungeonMapService.INSTANCE.actionBar(content);
			RagnarockService.INSTANCE.onActionBar(Minecraft.getInstance(), content);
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
			DungeonMapService.INSTANCE.entityEvent(packet);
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
			DungeonMapService.INSTANCE.actionBar(text);
			RagnarockService.INSTANCE.onActionBar(Minecraft.getInstance(), text);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("action bar", error);
		}
	}

	@Inject(method = "handleSoundEvent", at = @At("TAIL"))
	private void hydraaddons_soulcrySound(ClientboundSoundPacket packet, CallbackInfo callback) {
		try {
			Minecraft mc = Minecraft.getInstance();
			SlayerAutoSwapService.INSTANCE.sound(packet);
			DungeonWaypointsService.INSTANCE.onSoundPacket(packet);
			SecretsService.INSTANCE.onSoundPacket(mc, packet);
			RagnarockService.INSTANCE.onSoundPacket(mc, packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("sound event", error);
		}
	}

	@Inject(method = "handleSoundEntityEvent", at = @At("TAIL"))
	private void hydraaddons_soundEntity(ClientboundSoundEntityPacket packet, CallbackInfo callback) {
		try {
			RagnarockService.INSTANCE.onSoundEntityPacket(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("sound entity event", error);
		}
	}

	@Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER))
	private void hydraaddons_takeItem(ClientboundTakeItemEntityPacket packet, CallbackInfo callback) {
		try {
			DungeonWaypointsService.INSTANCE.onTakeItemEntity(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("take item event", error);
		}
	}

	@Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER))
	private void hydraaddons_movePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo callback) {
		try {
			PuzzleSolversService.INSTANCE.onPlayerPositionPacket(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("move player event", error);
		}
	}

	@Inject(method = "handleAddEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER), cancellable = true)
	private void hydraaddons_addEntityPre(ClientboundAddEntityPacket packet, CallbackInfo callback) {
		try {
			if (MageBeamService.INSTANCE.onAddEntity(packet)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("add entity pre", error);
		}
	}

	@Inject(method = "handleAddEntity", at = @At("TAIL"))
	private void hydraaddons_addEntity(ClientboundAddEntityPacket packet, CallbackInfo callback) {
		try {
			PuzzleSolversService.INSTANCE.onAddEntity(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("add entity event", error);
		}
	}

	@Inject(method = "handleOpenScreen", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER), cancellable = true)
	private void hydraaddons_openScreen(ClientboundOpenScreenPacket packet, CallbackInfo callback) {
		try {
			if (AutoCloseChestService.INSTANCE.onOpenScreen(Minecraft.getInstance(), packet)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("open screen event", error);
		}
	}

	@Inject(method = "handleSetEntityData", at = @At("TAIL"))
	private void hydraaddons_setEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo callback) {
		try {
			DoorKeysService.INSTANCE.onEntityData(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("entity data event", error);
		}
	}

	@Inject(method = "handleBlockUpdate", at = @At("TAIL"))
	private void hydraaddons_blockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo callback) {
		try {
			IHateDoorsService.INSTANCE.onBlockUpdate(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("block update event", error);
		}
	}

	@Inject(method = "handleChunkBlocksUpdate", at = @At("TAIL"))
	private void hydraaddons_chunkBlocksUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo callback) {
		try {
			IHateDoorsService.INSTANCE.onSectionBlocksUpdate(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("chunk blocks update event", error);
		}
	}

	@Inject(method = "handleBlockChangedAck", at = @At("TAIL"))
	private void hydraaddons_blockChangedAck(ClientboundBlockChangedAckPacket packet, CallbackInfo callback) {
		try {
			IHateDoorsService.INSTANCE.onBlockChangedAck(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("block changed ack event", error);
		}
	}

	@Inject(method = "handleSetTime", at = @At("TAIL"))
	private void hydraaddons_setTime(ClientboundSetTimePacket packet, CallbackInfo callback) {
		try {
			MaskTimersService.INSTANCE.onSetTime(packet);
			BloodCampService.INSTANCE.onSetTime(packet);
			RunSplitsService.INSTANCE.onSetTime(packet);
			PartyHelperService.INSTANCE.onSetTime(packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("set time event", error);
		}
	}

	@Inject(method = "handleSetEquipment", at = @At("TAIL"))
	private void hydraaddons_setEquipment(ClientboundSetEquipmentPacket packet, CallbackInfo callback) {
		try {
			BloodCampService.INSTANCE.onSetEquipment(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("set equipment event", error);
		}
	}

	@Inject(method = "handleMoveEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER))
	private void hydraaddons_moveEntity(ClientboundMoveEntityPacket packet, CallbackInfo callback) {
		try {
			BloodCampService.INSTANCE.onMoveEntity(Minecraft.getInstance(), packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("move entity event", error);
		}
	}

	@Inject(method = "handleRemoveEntities", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER))
	private void hydraaddons_removeEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo callback) {
		try {
			BloodCampService.INSTANCE.onRemoveEntities(packet);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("remove entities event", error);
		}
	}

	@Inject(method = "handleParticleEvent", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
		shift = At.Shift.AFTER), cancellable = true)
	private void hydraaddons_particleEvent(ClientboundLevelParticlesPacket packet, CallbackInfo callback) {
		try {
			if (MageBeamService.INSTANCE.onParticle(Minecraft.getInstance(), packet)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("particle event", error);
		}
	}
}
