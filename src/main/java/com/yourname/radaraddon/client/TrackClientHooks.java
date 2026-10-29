package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.TrackConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** TR-3 履带悬挂界面开屏。必须独立顶层类，禁止挂在 Block 内部。 */
@OnlyIn(Dist.CLIENT)
public final class TrackClientHooks {
	private TrackClientHooks() {}

	public static void openConfig(BlockPos pos) {
		Minecraft.getInstance().setScreen(new TrackConfigScreen(pos));
	}
}
