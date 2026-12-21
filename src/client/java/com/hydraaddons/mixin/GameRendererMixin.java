package com.hydraaddons.mixin;

import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.slayer.general.SlayerTracersService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
	private Matrix4f hydraaddons_emitSlayerTracers(Matrix4f projection) {
		try {
			var state = ((GameRenderer) (Object) this).gameRenderState();
			SlayerTracersService.INSTANCE.emit(Minecraft.getInstance().levelRenderer, state, projection);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("slayer tracer render", error);
		}
		return projection;
	}
}
