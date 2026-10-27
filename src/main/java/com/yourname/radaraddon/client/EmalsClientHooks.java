package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.EmalsControllerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** 弹射控制台开屏（EM-1）。必须独立顶层类，禁止挂在 Block 内部。 */
@OnlyIn(Dist.CLIENT)
public final class EmalsClientHooks {
	private EmalsClientHooks() {}

	public static void openConsole(BlockPos pos) {
		Minecraft.getInstance().setScreen(new EmalsControllerScreen(pos));
	}
}
