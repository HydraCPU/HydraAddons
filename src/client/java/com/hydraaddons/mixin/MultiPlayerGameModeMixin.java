package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BreakerHelperService;
import com.hydraaddons.dungeon.DungeonWaypointsService;
import com.hydraaddons.dungeon.SecretsService;
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_useItemOn(
		LocalPlayer player,
		InteractionHand hand,
		BlockHitResult hitResult,
		CallbackInfoReturnable<InteractionResult> callback
	) {
		if (hitResult == null || hand != InteractionHand.MAIN_HAND) return;
		BlockPos pos = hitResult.getBlockPos();
		if (pos == null) return;
		try {
			if (PuzzleSolversService.INSTANCE.onRightClickBlock(Minecraft.getInstance(), pos)) {
				callback.setReturnValue(InteractionResult.FAIL);
				return;
			}
			DungeonWaypointsService.INSTANCE.onRightClickBlock(Minecraft.getInstance(), pos);
			SecretsService.INSTANCE.onRightClickBlock(Minecraft.getInstance(), pos);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("block interaction", error);
		}
	}

	@Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_startDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> callback) {
		if (pos == null) return;
		try {
			if (BreakerHelperService.INSTANCE.onStartDestroyBlock(Minecraft.getInstance(), pos)) {
				callback.setReturnValue(false);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("breaker helper", error);
		}
	}
}
