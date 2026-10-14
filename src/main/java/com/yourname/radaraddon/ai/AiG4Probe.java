package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/**
 * G4 回归已打完。仅 19 需开吊舱 HUD 泡 10 分钟看内存。顶层类。
 */
public final class AiG4Probe {

	private AiG4Probe() {
	}

	public static int setup(CommandSourceStack src) {
		src.sendSuccess(() -> Component.literal(
				"G4 1–3/6–18/20–22 已过（4/5 雪藏）。仅剩 19：开激光吊舱 HUD 泡 10 分钟，看进程内存是否持续上涨。"), false);
		return 1;
	}
}
