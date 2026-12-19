package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_keyPress(long window, int action, KeyEvent event, CallbackInfo callback) {
		try {
			if (GuiController.INSTANCE.onKey(event.input(), action)) {
				callback.cancel();
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_charTyped(long window, CharacterEvent event, CallbackInfo callback) {
		if (!GuiController.INSTANCE.isOpen()) return;
		try {
			GuiController.INSTANCE.onChar(event.codepoint());
		} catch (Throwable ignored) {
		}
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}
}
