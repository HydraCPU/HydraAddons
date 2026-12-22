package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.voidgloom.BeaconAssistService;
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class GuiMixin {
	@Inject(method = "setScreen", at = @At("HEAD"))
	private void hydraaddons_closeOnScreen(Screen screen, CallbackInfo callback) {
		if (screen == null) return;
		try {
			AutoClickerService.INSTANCE.stop();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("auto clicker stop on screen", error);
		}
		try {
			SlayerAutoSwapService.INSTANCE.cancelPending();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("swap cancel on screen", error);
		}
		try {
			BeaconAssistService.INSTANCE.cancelPending();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon cancel on screen", error);
		}
		try {
			GuiController.INSTANCE.closeForScreen();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("closeOnScreen", error);
		}
	}
}
