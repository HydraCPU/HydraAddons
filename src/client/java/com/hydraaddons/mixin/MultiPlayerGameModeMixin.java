package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BreakerHelperService;
import com.hydraaddons.dungeon.DungeonWaypointsService;
import com.hydraaddons.dungeon.SecretsService;
import com.hydraaddons.dungeon.f7.F7HubService;
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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
			if (PuzzleSolversService.INSTANCE.onRightClickBlock(Minecraft.getInstance(), pos)
				|| F7HubService.INSTANCE.onBlockClick(Minecraft.getInstance(), pos)) {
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
			if (BreakerHelperService.INSTANCE.onStartDestroyBlock(Minecraft.getInstance(), pos)
				|| F7HubService.INSTANCE.onBlockClick(Minecraft.getInstance(), pos)) {
				callback.setReturnValue(false);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("breaker helper", error);
		}
	}

	@Inject(method = "interact", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_interactEntity(
		Player player,
		Entity entity,
		EntityHitResult hitResult,
		InteractionHand hand,
		CallbackInfoReturnable<InteractionResult> callback
	) {
		if (entity == null) return;
		try {
			Minecraft mc = Minecraft.getInstance();
			if (hand != InteractionHand.MAIN_HAND) {
				if (F7HubService.INSTANCE.shouldBlockEntityInteract(mc, entity)) {
					callback.setReturnValue(InteractionResult.CONSUME);
				}
				return;
			}
			if (F7HubService.INSTANCE.onEntityInteract(mc, entity, false)) {
				callback.setReturnValue(InteractionResult.CONSUME);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("f7 entity interact", error);
		}
	}

	@Inject(method = "attack", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_attackEntity(Player player, Entity entity, CallbackInfo callback) {
		if (entity == null) return;
		try {
			if (F7HubService.INSTANCE.onEntityInteract(Minecraft.getInstance(), entity, true)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("f7 entity attack", error);
		}
	}
}
