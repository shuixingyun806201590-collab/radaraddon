package com.yourname.radaraddon;

import net.minecraft.world.level.ChunkPos;

import java.util.HashMap;
import java.util.Map;

/** 弹药跨区块票。独立顶层类，禁止挂在 EventBus 的 {@code WeaponFlightChunkSupport} 上。 */
public final class WeaponFlightTrack {
	public int dimKey;
	public ChunkPos ticket;
	public double x, y, z, vx, vz;
	public int missing;
	public boolean held;
	public int radius;
	public boolean bombLike;
	public boolean fallingBomb;
	public boolean pendingPulse, pendingDrop;
	public boolean skipShipyardReject;
	/** 上次真正 addRegionTicket 的 gameTime；同 chunk 不必每 tick 刷票。 */
	public long lastHoldGameTime;
	/** 跨块时旧票延迟释放，避免先摘后加出现空洞。 */
	public ChunkPos delayDrop;
	public int delayDropRadius;
	public boolean delayDropIgnoreYard;
	public long delayDropAt;
	/** 原地跳舞计时。锚点是开始几乎不动的那一格，stillTicks 只在实体还在时累加。 */
	public double anchorX, anchorY, anchorZ;
	public int stillTicks;
	public boolean anchorSet;

	// Tickets share a position key at each radius. Index at most one entry per live track,
	// only on ticks with a deferred removal. A new UUID can reuse the departing round's ticket.
	static Map<ChunkPos, Integer> claims(Iterable<WeaponFlightTrack> active) {
		Map<ChunkPos, Integer> result = new HashMap<>();
		for (var t : active) {
			if (!t.pendingDrop && t.ticket != null) {
				result.merge(t.ticket, 1 << t.radius, (a, b) -> a | b);
			}
		}
		return result;
	}

	void detachShared(Map<ChunkPos, Integer> claims) {
		if (ticket != null && (claims.getOrDefault(ticket, 0) & (1 << radius)) != 0) ticket = null;
		if (delayDrop != null && (claims.getOrDefault(delayDrop, 0) & (1 << delayDropRadius)) != 0) delayDrop = null;
	}
}
