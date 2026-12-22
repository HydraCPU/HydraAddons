package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public class WindowMixin {
	@Inject(method = {"onFocus", "onIconify"}, at = @At("TAIL"))
	private void hydraaddons_updateFocus(long handle, boolean value, CallbackInfo callback) {
		try {
			GuiController.INSTANCE.updateFocus((Window) (Object) this);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("window focus", error);
		}
	}
}
