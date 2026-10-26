package com.yourname.radaraddon.vehicle.wheel;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 程序驾驶接口（AI / 指令 / 以后的 CC 外设）：按船 id 写一份带有效期的输入。顶层类。
 * <p>
 * 优先级：座位上的玩家 &gt; 程序输入 &gt; 空档。有效期按游戏 tick 算，过期自动回空档（AI 掉线不会一直油门到底）。
 */
public final class WheelDriveInputs {
	private WheelDriveInputs() {}

	public static final int MAX_TTL_TICKS = 100;

	private static final ConcurrentHashMap<Long, WheelInput> INPUTS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> EXPIRES = new ConcurrentHashMap<>();

	/** 写入程序输入，{@code ttlTicks} 后失效（1..100）。 */
	public static void setProgram(long shipId, WheelInput input, long gameTime, int ttlTicks) {
		if (shipId <= 0 || input == null) return;
		int ttl = Math.max(1, Math.min(MAX_TTL_TICKS, ttlTicks));
		INPUTS.put(shipId, new WheelInput(input.throttle(), input.steer(), input.brake(), input.park(), "program"));
		EXPIRES.put(shipId, gameTime + ttl);
	}

	public static void clearProgram(long shipId) {
		INPUTS.remove(shipId);
		EXPIRES.remove(shipId);
	}

	/** 当前有效的程序输入；没有返回 null。 */
	public static WheelInput program(long shipId, long gameTime) {
		Long until = EXPIRES.get(shipId);
		if (until == null) return null;
		if (gameTime > until) {
			clearProgram(shipId);
			return null;
		}
		return INPUTS.get(shipId);
	}
}
