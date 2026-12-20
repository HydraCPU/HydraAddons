package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoSprintService;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {
	@ModifyExpressionValue(
		method = "tick",
		slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;keySprint:Lnet/minecraft/client/KeyMapping;")),
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 0)
	)
	private boolean hydraaddons_sprintInput(boolean manual) {
		return AutoSprintService.INSTANCE.sprintInput(manual);
	}
}
