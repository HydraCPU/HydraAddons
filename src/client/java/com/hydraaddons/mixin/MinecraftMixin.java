package com.hydraaddons.mixin;

import com.hydraaddons.client.VanillaClickController;
import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.dungeon.AutoGyroService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.SlayerTracker;
import com.hydraaddons.slayer.voidgloom.BeaconAssistService;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "pauseIfInactive", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;pauseGame(Z)V"), cancellable = true)
	private void hydraaddons_autoPause(CallbackInfo callback) {
		if (GuiController.INSTANCE.onAutoPause()) callback.cancel();
	}

	@ModifyExpressionValue(method = "runTick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/Gui;isPausing()Z"))
	private boolean hydraaddons_pauseWorld(boolean paused) {
		return paused || GuiController.INSTANCE.pausesWorld();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void hydraaddons_tick(CallbackInfo callback) {
		Minecraft mc = (Minecraft) (Object) this;
		try {
			AutoClickerService.INSTANCE.tick(mc);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("auto clicker tick", error);
		}
		try {
			GuiController.INSTANCE.tick();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("gui tick", error);
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void hydraaddons_slayerTick(CallbackInfo callback) {
		try {
			SlayerTracker.INSTANCE.tick((Minecraft) (Object) this);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("slayer tick", error);
		}
	}

	@Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
	private void hydraaddons_queueAttack(CallbackInfo callback) {
		try {
			VanillaClickController.INSTANCE.onHandleKeybinds((Minecraft) (Object) this);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("vanilla click controller", error);
		}
	}

	@ModifyExpressionValue(method = "startUseItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;useItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
	private InteractionResult hydraaddons_beaconBlockUse(InteractionResult result, @Local InteractionHand hand) {
		Minecraft mc = (Minecraft) (Object) this;
		try {
			BeaconAssistService.INSTANCE.onUse(mc, hand, result, true);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon block use", error);
		}
		try {
			SlayerAutoSwapService.INSTANCE.onUse(mc, hand, result, true);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("soulcry block use", error);
		}
		return result;
	}

	@ModifyExpressionValue(method = "startUseItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;useItem(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"))
	private InteractionResult hydraaddons_beaconItemUse(InteractionResult result, @Local InteractionHand hand) {
		Minecraft mc = (Minecraft) (Object) this;
		try {
			BeaconAssistService.INSTANCE.onUse(mc, hand, result, false);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon item use", error);
		}
		try {
			SlayerAutoSwapService.INSTANCE.onUse(mc, hand, result, false);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("soulcry item use", error);
		}
		return result;
	}

	@Inject(method = "startAttack", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;isHandsBusy()Z"))
	private void hydraaddons_manualGyroAttack(CallbackInfoReturnable<Boolean> callback) {
		try {
			AutoGyroService.INSTANCE.onManualLeftClick((Minecraft) (Object) this);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("manual gyro attack", error);
		}
	}

	@ModifyArg(method = "handleKeybinds", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;continueAttack(Z)V"))
	private boolean hydraaddons_heldAttack(boolean held) {
		try {
			return held && !AutoClickerService.INSTANCE.suppressHeldAttack((Minecraft) (Object) this);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("held attack", error);
			return held;
		}
	}
}
