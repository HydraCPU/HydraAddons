package com.hydraaddons.mixin;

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
		if (!GuiController.INSTANCE.isOpen()) return;
		try {
			int button = info.button();
			if (button >= 0 && button <= 2) {
				GuiController.INSTANCE.onMouseButton(button, action == 1);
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
