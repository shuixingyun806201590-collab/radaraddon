package com.yourname.radaraddon.bread;

import net.minecraft.world.entity.Entity;

/**
 * 航弹下落尖啸。巡航弹、毒气弹、小炸弹不播；入水后停。
 * 客户端跟弹循环，不再每 12 tick 重播一段。
 */
public final class BombFallAudio {

	private BombFallAudio() {}

	public static boolean isCruiseClass(Entity e) {
		if (e == null) return false;
		String n = e.getClass().getName().toLowerCase();
		return n.contains("cruise") || n.contains("groundmissile");
	}

	public static boolean isBombClass(Entity e) {
		if (e == null || isCruiseClass(e)) return false;
		String n = e.getClass().getName().toLowerCase();
		return n.contains("bomb") || n.contains("jdam") || n.contains("earthpenetrator")
				|| n.contains("glide");
	}

	public static void tick(Entity e) {
		if (e == null || !wantsWhistle(e)) return;
		if (!e.level().isClientSide()) return;
		if (e.isAlive() && !inWater(e)) {
			com.yourname.radaraddon.client.JdamFallLoopSound.ensure(e);
		}
	}

	private static boolean wantsWhistle(Entity e) {
		if (!isBombClass(e)) return false;
		String n = e.getClass().getName().toLowerCase();
		if (n.contains("gas") || n.contains("little")) return false;
		return true;
	}

	private static boolean inWater(Entity e) {
		return e.isInWater() || e.isUnderWater() || e.isInWaterOrBubble();
	}
}
