package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * 机载雷达 HUD 的起落架手柄（客户端）：按键 {@code HUD_GEAR}（默认 '）或点 HUD 上的 GR 钮 → 发 "GEAR" 给服务端切换本机手柄；
 * 钮上显示本机起落架状态（DN 放好 / UP 收好 / 正在放、收时闪 v ^）。顶层类。
 */
public final class HudGearClient {
	private HudGearClient() {}

	public static void toggle(BlockPos radarPos) {
		if (radarPos == null) return;
		RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "GEAR", 0f, 0f, true));
	}

	public static int state(BlockPos radarPos) {
		Minecraft mc = Minecraft.getInstance();
		return LandingGearClientIndex.state(mc.level, radarPos);
	}

	public static String label(int state) {
		boolean blink = (System.currentTimeMillis() / 400L) % 2L == 0L;
		if (state == LandingGearClientIndex.DOWN) return "DN";
		if (state == LandingGearClientIndex.UP) return "UP";
		if (state == LandingGearClientIndex.MOVING_DOWN) return blink ? "v" : "DN";
		if (state == LandingGearClientIndex.MOVING_UP) return blink ? "^" : "UP";
		return "";
	}
}
