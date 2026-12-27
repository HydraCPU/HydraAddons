package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.dungeon.DungeonAbilitiesService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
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
		Minecraft mc = Minecraft.getInstance();
		if (window != mc.getWindow().handle()) return;
		try {
			if (GuiController.INSTANCE.onKey(event.input(), action) ||
				AutoClickerService.INSTANCE.onKey(event, action) ||
				DungeonAbilitiesService.INSTANCE.onKey(event.input(), action)) {
				mc.getFramerateLimitTracker().onInputReceived();
				callback.cancel();
				return;
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("keyPress", error);
		}
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}

	@Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_charTyped(long window, CharacterEvent event, CallbackInfo callback) {
		Minecraft mc = Minecraft.getInstance();
		if (window != mc.getWindow().handle() || !GuiController.INSTANCE.isOpen()) return;
		mc.getFramerateLimitTracker().onInputReceived();
		try {
			GuiController.INSTANCE.onChar(event.codepoint());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("charTyped", error);
		}
		if (GuiController.INSTANCE.isOpen()) {
			callback.cancel();
		}
	}
}
