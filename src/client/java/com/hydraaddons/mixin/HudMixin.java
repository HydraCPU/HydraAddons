package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BloodCampService;
import com.hydraaddons.dungeon.ChestProfitService;
import com.hydraaddons.dungeon.DungeonMapTabLayer;
import com.hydraaddons.dungeon.LividSolverService;
import com.hydraaddons.dungeon.MaskTimersService;
import com.hydraaddons.dungeon.PartyHelperService;
import com.hydraaddons.dungeon.RagnarockService;
import com.hydraaddons.dungeon.RoomAlertsService;
import com.hydraaddons.dungeon.RunSplitsService;
import com.hydraaddons.dungeon.SecretsService;
import com.hydraaddons.dungeon.f7.F7HubService;
import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void hydraaddons_beginHud(GuiGraphicsExtractor extractor, DeltaTracker delta, CallbackInfo callback) {
		DungeonMapTabLayer.INSTANCE.beginFrame();
	}

	@Inject(method = "extractTabList", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;nextStratum()V"))
	private void hydraaddons_beforeTab(GuiGraphicsExtractor extractor, DeltaTracker delta, CallbackInfo callback) {
		try {
			DungeonMapTabLayer.INSTANCE.submit(extractor);
		} catch (RuntimeException | LinkageError error) {
			DungeonMapTabLayer.INSTANCE.clear();
			UiErrors.report("Dungeon Map before TAB", error);
		}
	}

	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_hideCrosshair(GuiGraphicsExtractor extractor, DeltaTracker delta, CallbackInfo callback) {
		try {
			if (GuiController.INSTANCE.isOpen()) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("hideCrosshair", error);
		}
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void hydraaddons_roomAlerts(GuiGraphicsExtractor extractor, DeltaTracker delta, CallbackInfo callback) {
		Minecraft mc = Minecraft.getInstance();
		try {
			RoomAlertsService.INSTANCE.render(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("room alerts", error);
		}
		try {
			MaskTimersService.INSTANCE.render(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("mask timers", error);
		}
		try {
			ChestProfitService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("chest profit hud", error);
		}
		try {
			BloodCampService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("blood camp hud", error);
		}
		try {
			SecretsService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("secrets hud", error);
		}
		try {
			RunSplitsService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("run splits hud", error);
		}
		try {
			RagnarockService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("ragnarock hud", error);
		}
		try {
			PartyHelperService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("party helper hud", error);
		}
		try {
			LividSolverService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("livid solver hud", error);
		}
		try {
			F7HubService.INSTANCE.renderHud(mc, extractor);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("f7 hub hud", error);
		}
	}
}
