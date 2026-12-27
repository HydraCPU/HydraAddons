package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.ChestProfitService;
import com.hydraaddons.dungeon.LeapMenuService;
import com.hydraaddons.gui.UiErrors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public class AbstractContainerScreenMixin {
	@Shadow protected int leftPos;
	@Shadow protected int topPos;
	@Shadow protected int imageWidth;
	@Shadow protected int imageHeight;

	@Inject(method = "extractSlot", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_chestProfitSlotPre(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo callback) {
		try {
			if (ChestProfitService.INSTANCE.onSlotPre((AbstractContainerScreen<?>) (Object) this, graphics, slot)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("chest profit slot", error);
		}
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_leapMenuRender(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo callback) {
		try {
			if (LeapMenuService.INSTANCE.renderCustomMenu((AbstractContainerScreen<?>) (Object) this, graphics, mouseX, mouseY)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("leap menu render", error);
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_leapMenuMouseClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> callback) {
		try {
			if (LeapMenuService.INSTANCE.onMouseClick((AbstractContainerScreen<?>) (Object) this, event)) {
				callback.setReturnValue(true);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("leap menu click", error);
		}
	}

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_leapMenuKeyPress(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
		try {
			if (LeapMenuService.INSTANCE.onKeyPressed((AbstractContainerScreen<?>) (Object) this, event)) {
				callback.setReturnValue(true);
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("leap menu key", error);
		}
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void hydraaddons_chestProfitOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo callback) {
		try {
			ChestProfitService.INSTANCE.render((AbstractContainerScreen<?>) (Object) this, graphics, leftPos, topPos, imageWidth, imageHeight);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("chest profit overlay", error);
		}
	}

	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_chestProfitSlotClick(Slot slot, int slotId, int button, ContainerInput input, CallbackInfo callback) {
		try {
			if (ChestProfitService.INSTANCE.onSlotClick((AbstractContainerScreen<?>) (Object) this, slot, slotId)) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("chest profit reroll guard", error);
		}
	}
}
