package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.dungeon.LividSolverService;
import com.hydraaddons.dungeon.MaskTimersService;
import com.hydraaddons.dungeon.RunSplitsService;
import com.hydraaddons.dungeon.TerracottaTimerService;
import com.hydraaddons.dungeon.f7.F7HubService;
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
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
			Minecraft mc = Minecraft.getInstance();
			int id = packet.getId();
			PuzzleSolversService.INSTANCE.onServerPing(mc, id);
			MaskTimersService.INSTANCE.onServerPing(id);
			BloodCampService.INSTANCE.onServerPing(id);
			RunSplitsService.INSTANCE.onServerPing(id);
			TerracottaTimerService.INSTANCE.onServerPing(id);
			LividSolverService.INSTANCE.onServerPing(mc, id);
			F7HubService.INSTANCE.onServerPing(mc, id);
			SlayerAutoSwapService.INSTANCE.onServerPing(id);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("server ping", error);
		}
	}
}
