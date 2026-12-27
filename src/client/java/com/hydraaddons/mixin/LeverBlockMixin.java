package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.SecretsService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LeverBlock.class)
public class LeverBlockMixin {
	@Inject(method = "getShape", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_leverShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
		VoxelShape shape = SecretsService.INSTANCE.leverShape(state, pos);
		if (shape != null) {
			callback.setReturnValue(shape);
		}
	}
}
