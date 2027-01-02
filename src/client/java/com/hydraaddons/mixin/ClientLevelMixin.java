package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.f7.LightsDeviceService;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.voidgloom.BeaconTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public class ClientLevelMixin {
	@Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_lightsDeviceBlock(BlockPos pos, BlockState state, int flags, CallbackInfo callback) {
		try {
			if (LightsDeviceService.INSTANCE.onServerBlockState(pos, state)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("lights device block", error);
		}
	}

	@Inject(method = "setServerVerifiedBlockState", at = @At("TAIL"))
	private void hydraaddons_beaconBlock(BlockPos pos, BlockState state, int flags, CallbackInfo callback) {
		try {
			BeaconTracker.INSTANCE.blockChanged(pos, state);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon block", error);
		}
	}
}
