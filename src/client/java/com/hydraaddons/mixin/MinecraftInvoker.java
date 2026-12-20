package com.hydraaddons.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftInvoker {
	@Invoker("startUseItem")
	void hydraaddons_use();

	@Invoker("pick")
	void hydraaddons_pick(float partialTick);
}
