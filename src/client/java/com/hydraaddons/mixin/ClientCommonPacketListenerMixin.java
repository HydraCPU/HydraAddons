package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommonPacketListenerMixin {
	@Inject(method = "handlePing", at = @At("TAIL"))
	private void hydraaddons_serverPing(ClientboundPingPacket packet, CallbackInfo callback) {
		try {
			PuzzleSolversService.INSTANCE.onServerPing(Minecraft.getInstance(), packet.getId());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("server ping", error);
		}
	}
}
