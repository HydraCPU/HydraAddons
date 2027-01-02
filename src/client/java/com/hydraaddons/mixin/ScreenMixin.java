package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.LeapMenuService;
import com.hydraaddons.dungeon.f7.TerminalSolverService;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public class ScreenMixin {
	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_leapMenuRender(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo callback) {
		if (!((Object) this instanceof AbstractContainerScreen<?> container)) return;
		try {
			if (LeapMenuService.INSTANCE.renderCustomMenu(container, graphics, mouseX, mouseY)
				|| TerminalSolverService.INSTANCE.renderCustomMenu(container, graphics, mouseX, mouseY)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("leap menu render", error);
		}
	}
}
