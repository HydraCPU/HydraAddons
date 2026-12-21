package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_onButton(long window, MouseButtonInfo info, int action, CallbackInfo callback) {
		try {
			if (GuiController.INSTANCE.onMouseButton(info.button(), action) ||
				AutoClickerService.INSTANCE.onMouseButton(info.button(), action)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("onButton", error);
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_onScroll(long window, double xOffset, double yOffset, CallbackInfo callback) {
		if (!GuiController.INSTANCE.isOpen()) return;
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
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}
}
