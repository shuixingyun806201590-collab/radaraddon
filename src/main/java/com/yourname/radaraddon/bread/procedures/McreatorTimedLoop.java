package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

/**
 * MCreator {@code timedLoop}。必须独立顶层类：Procedure 里 {@code new Object(){ timedLoop }} 会生成 {@code $1} 崩端。
 */
public final class McreatorTimedLoop {
	private McreatorTimedLoop() {}

	@FunctionalInterface
	public interface Body {
		void run();
	}

	public static void run(int total, int ticks, Body body) {
		step(0, total, ticks, body);
	}

	private static void step(int i, int total, int ticks, Body body) {
		body.run();
		if (total > i + 1) {
			MianbaosModernwarfareMod.queueServerWork(ticks, () -> step(i + 1, total, ticks, body));
		}
	}
}
