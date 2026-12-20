package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public class WindowMixin {
	@Inject(method = {"onFocus", "onIconify"}, at = @At("TAIL"))
	private void hydraaddons_updateFocus(long handle, boolean value, CallbackInfo callback) {
		GuiController.INSTANCE.updateFocus((Window) (Object) this);
	}
}
