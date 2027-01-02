package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.dungeon.DoorEspService;
import com.hydraaddons.dungeon.DoorKeysService;
import com.hydraaddons.dungeon.DungeonWaypointsService;
import com.hydraaddons.dungeon.LeapMenuService;
import com.hydraaddons.dungeon.LividSolverService;
import com.hydraaddons.dungeon.MageBeamService;
import com.hydraaddons.dungeon.SecretsService;
import com.hydraaddons.dungeon.StarMobEspService;
import com.hydraaddons.dungeon.TeammateEspService;
import com.hydraaddons.dungeon.TerracottaTimerService;
import com.hydraaddons.dungeon.f7.F7HubService;
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService;
import com.hydraaddons.general.GyroHelperService;
import com.hydraaddons.gui.UiErrors;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.hydraaddons.slayer.general.SlayerEspService;
import com.hydraaddons.slayer.general.SlayerFocusService;
import com.hydraaddons.slayer.general.SlayerTracersService;
import com.hydraaddons.slayer.tarantula.CocoonEspService;
import com.hydraaddons.slayer.voidgloom.BeaconEspService;
import com.hydraaddons.slayer.voidgloom.BeaconTracerService;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {
	@Shadow private ClientLevel level;
	@Shadow @Final private LevelRenderState levelRenderState;

	@Inject(method = "extractGizmos", at = @At("HEAD"))
	private void hydraaddons_captureBeaconTracer(CallbackInfo callback) {
		if (level == null || level != Minecraft.getInstance().level) return;
		try {
			BeaconTracerService.INSTANCE.capture(levelRenderState);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon tracer collection", error);
		}
		try {
			DoorKeysService.INSTANCE.captureTracers(levelRenderState);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("door key tracer collection", error);
		}
		try {
			LividSolverService.INSTANCE.captureTracers(levelRenderState);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("livid tracer collection", error);
		}
		try {
			F7HubService.INSTANCE.captureTracers(levelRenderState);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("f7 tracer collection", error);
		}
	}

	@Inject(method = "extractGizmos", at = @At("HEAD"))
	private void hydraaddons_slayerEsp(CallbackInfo callback) {
		try {
			SlayerEspService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("slayer esp", error);
		}
		try {
			BeaconEspService.INSTANCE.emit();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("beacon esp", error);
		}
		try {
			CocoonEspService.INSTANCE.emit();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("cocoon esp", error);
		}
		try {
			DoorEspService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("door esp", error);
		}
		try {
			DungeonWaypointsService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("dungeon waypoints", error);
		}
		try {
			PuzzleSolversService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("puzzle solvers", error);
		}
		try {
			StarMobEspService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("star mob esp", error);
		}
		try {
			DoorKeysService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("door keys esp", error);
		}
		try {
			BloodCampService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("blood camp esp", error);
		}
		try {
			SecretsService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("secrets esp", error);
		}
		try {
			TeammateEspService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("teammate esp", error);
		}
		try {
			MageBeamService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("mage beam", error);
		}
		try {
			GyroHelperService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("gyro helper", error);
		}
		try {
			TerracottaTimerService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("terracotta timer", error);
		}
		try {
			LividSolverService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("livid solver", error);
		}
		try {
			F7HubService.INSTANCE.emit(Minecraft.getInstance());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("f7 hub esp", error);
		}
	}

	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
	private EntityRenderState hydraaddons_collectSlayerTracer(EntityRenderState rendered, @Local Entity entity,
		@Local(argsOnly = true) Camera camera, @Local(argsOnly = true) LevelRenderState frame) {
		try {
			SlayerTracersService.INSTANCE.collect(frame, camera, entity, rendered);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("slayer tracer collection", error);
		}
		return rendered;
	}

	@Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_hideEntities(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> callback) {
		try {
			if (SlayerFocusService.INSTANCE.shouldHideEntity(entity)
				|| LeapMenuService.INSTANCE.shouldHidePlayer(entity)
				|| LividSolverService.INSTANCE.shouldHideEntity(Minecraft.getInstance(), entity)) {
				callback.setReturnValue(false);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("hideEntities", error);
		}
	}
}
