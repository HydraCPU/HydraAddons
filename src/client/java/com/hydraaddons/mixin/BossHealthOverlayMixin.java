package com.hydraaddons.mixin;

import com.hydraaddons.dungeon.BossbarHealthService;
import com.hydraaddons.dungeon.f7.F7HubService;
import com.hydraaddons.gui.UiErrors;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

@Mixin(BossHealthOverlay.class)
public class BossHealthOverlayMixin {
	@Shadow @Final private Map<UUID, LerpingBossEvent> events;

	@Inject(method = "update", at = @At("TAIL"))
	private void hydraaddons_onBossEventUpdate(ClientboundBossEventPacket packet, CallbackInfo callback) {
		try {
			F7HubService.INSTANCE.onBossEventPacket(Minecraft.getInstance(), packet, this.events);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("boss event update", error);
		}
	}
	@Inject(method = "extractBar", at = @At("HEAD"), cancellable = true)
	private void hydraaddons_hideBossBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent event, CallbackInfo callback) {
		try {
			if (BossbarHealthService.INSTANCE.shouldHideBar()) {
				callback.cancel();
			}
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("hide boss bar", error);
		}
	}

	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/LerpingBossEvent;getName()Lnet/minecraft/network/chat/Component;"))
	private Component hydraaddons_bossBarHealth(Component original, @Local LerpingBossEvent event) {
		try {
			return BossbarHealthService.INSTANCE.formatName(original, event.getProgress());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("boss bar health", error);
			return original;
		}
	}
}
