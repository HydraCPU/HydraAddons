package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoClickerService;
import com.hydraaddons.gui.UiErrors;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
public class KeyMappingMixin {
	@Inject(method = "set", at = @At("TAIL"))
	private static void hydraaddons_onBinding(InputConstants.Key key, boolean pressed, CallbackInfo callback) {
		try {
			AutoClickerService.INSTANCE.onBinding(key, pressed);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("key binding", error);
		}
	}
}
