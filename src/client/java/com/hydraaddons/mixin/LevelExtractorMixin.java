package com.hydraaddons.mixin;

import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.SlayerFocusService;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {
	@Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_hideEntities(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> callback) {
		try {
			if (SlayerFocusService.INSTANCE.shouldHideEntity(entity)) {
				callback.setReturnValue(false);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("hideEntities", error);
		}
	}
}
