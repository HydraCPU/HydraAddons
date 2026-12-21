package com.hydraaddons.mixin;

import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.voidgloom.BeaconEspService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public class ClientLevelMixin {
	@Inject(method = "setServerVerifiedBlockState", at = @At("TAIL"))
	private void hydraaddons_beaconBlock(BlockPos pos, BlockState state, int flags, CallbackInfo callback) {
		try {
			BeaconEspService.INSTANCE.blockChanged(pos, state);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon block", error);
		}
	}
}
