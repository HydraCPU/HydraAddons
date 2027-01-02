package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.dungeon.AutoGyroService;
import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.dungeon.DungeonAbilitiesService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.voidgloom.BeaconAssistService;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_onButton(long window, MouseButtonInfo info, int action, CallbackInfo callback) {
		Minecraft mc = Minecraft.getInstance();
		if (window != mc.getWindow().handle()) return;
		try {
			if (GuiController.INSTANCE.onMouseButton(info.button(), action) ||
				AutoClickerService.INSTANCE.onMouseButton(info.button(), action) ||
				DungeonAbilitiesService.INSTANCE.onMouseButton(info.button(), action)) {
				mc.getFramerateLimitTracker().onInputReceived();
				callback.cancel();
				return;
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("onButton", error);
		}
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_onScroll(long window, double xOffset, double yOffset, CallbackInfo callback) {
		Minecraft mc = Minecraft.getInstance();
		if (window != mc.getWindow().handle() || !GuiController.INSTANCE.isOpen()) return;
		mc.getFramerateLimitTracker().onInputReceived();
		try {
			GuiController.INSTANCE.onScroll(yOffset);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("onScroll", error);
		}
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}

	@Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_onMove(long window, double x, double y, CallbackInfo callback) {
		Minecraft mc = Minecraft.getInstance();
		if (window != mc.getWindow().handle() || !GuiController.INSTANCE.isOpen()) return;
		mc.getFramerateLimitTracker().onInputReceived();
		callback.cancel();
	}

	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void hydraaddons_beaconAssistTurn(LocalPlayer player, double dx, double dy, Operation<Void> original) {
		try {
			BloodCampService.INSTANCE.onUserMouseMove(dx, dy);
			AutoGyroService.INSTANCE.onUserMouseMove(dx, dy);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("mouse priority", error);
		}
		boolean adjusted = false;
		try {
			adjusted = BeaconAssistService.INSTANCE.adjustTurn(player, dx, dy);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon assist turn", error);
		}
		if (adjusted) {
			original.call(player, BeaconAssistService.INSTANCE.getAdjustedDx(), BeaconAssistService.INSTANCE.getAdjustedDy());
		} else {
			original.call(player, dx, dy);
		}
	}
}
