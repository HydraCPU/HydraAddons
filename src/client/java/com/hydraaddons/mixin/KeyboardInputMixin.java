package com.hydraaddons.mixin;

import com.hydraaddons.combat.AutoSprintService;
import com.hydraaddons.dungeon.AutoGyroService;
import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.gui.UiErrors;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin extends ClientInput {
	@ModifyExpressionValue(
		method = "tick",
		slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;keySprint:Lnet/minecraft/client/KeyMapping;")),
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 0)
	)
	private boolean hydraaddons_sprintInput(boolean manual) {
		return AutoSprintService.INSTANCE.sprintInput(manual);
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void hydraaddons_autoMove(CallbackInfo callback) {
		try {
			Input override = AutoGyroService.INSTANCE.applyMovementInput(this.keyPresses);
			if (override == null) {
				override = BloodCampService.INSTANCE.applyMovementInput(this.keyPresses);
			}
			if (override != null) {
				this.keyPresses = override;
				float forward = (override.forward() ? 1.0f : 0.0f) - (override.backward() ? 1.0f : 0.0f);
				float left = (override.left() ? 1.0f : 0.0f) - (override.right() ? 1.0f : 0.0f);
				this.moveVector = new Vec2(left, forward).normalized();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("auto move", error);
		}
	}
}
