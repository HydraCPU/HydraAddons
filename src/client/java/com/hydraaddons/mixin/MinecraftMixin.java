package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.combat.AutoSprintService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.SlayerFocusService;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
		AutoClickerService.INSTANCE.tick(mc);
		GuiController.INSTANCE.tick();
		try {
			AutoSprintService.INSTANCE.tick(mc);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("auto sprint", error);
		}
		try {
			SlayerFocusService.INSTANCE.tick(mc);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("tick", error);
		}
	}

	@Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
	private void hydraaddons_queueAttack(CallbackInfo callback) {
		AutoClickerService.INSTANCE.queueClick((Minecraft) (Object) this);
	}

	@ModifyArg(method = "handleKeybinds", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;continueAttack(Z)V"))
	private boolean hydraaddons_heldAttack(boolean held) {
		return held && !AutoClickerService.INSTANCE.suppressHeldAttack((Minecraft) (Object) this);
	}

	@Inject(method = "setScreenAndShow", at = @At("HEAD"))
	private void hydraaddons_closeOnScreen(Screen screen, CallbackInfo callback) {
		if (screen == null) return;
		try {
			GuiController.INSTANCE.setOpen(false);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("closeOnScreen", error);
		}
	}
}
