package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "setScreenAndShow", at = @At("HEAD"))
	private void hydraaddons_closeOnScreen(Screen screen, CallbackInfo callback) {
		if (screen == null) return;
		try {
			GuiController.INSTANCE.setOpen(false);
		} catch (Throwable ignored) {
		}
	}
}
