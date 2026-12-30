package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.weaponecho.WeaponEchoTags;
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
		if (e == null || !e.level().isClientSide()) return;
		if (e.isAlive() && e.getType().is(WeaponEchoTags.FALL_WHISTLE) && !inWater(e)) {
			com.yourname.radaraddon.client.JdamFallLoopSound.ensure(e);
		}
	}

	/** A silent pose closes this UUID's distant voice while keeping its visual track. */
	public static byte whistleCode(Entity e) {
		if (!e.getType().is(WeaponEchoTags.FALL_WHISTLE) || inWater(e)) return 0;
		var tier = BombWhistleTier.of(e);
		return tier == null ? 0 : tier.wire;
	}

	private static boolean inWater(Entity e) {
		if (e.isInWater() || e.isUnderWater()) return true;
		var pos = e.blockPosition();
		var chunk = e.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk != null && chunk.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN);
	}
}
