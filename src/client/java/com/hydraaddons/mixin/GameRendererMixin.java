package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.SlayerWorldTracers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void hydraaddons_bloodCampFrame(DeltaTracker deltaTracker, CallbackInfo callback) {
		try {
			BloodCampService.INSTANCE.onFrameRender(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("blood camp frame", error);
		}
	}

	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
	private Matrix4f hydraaddons_emitSlayerTracers(Matrix4f projection) {
		var mc = Minecraft.getInstance();
		var state = ((GameRenderer) (Object) this).gameRenderState();
		SlayerWorldTracers.INSTANCE.emit(mc.levelRenderer, state, projection);
		return projection;
	}
}
