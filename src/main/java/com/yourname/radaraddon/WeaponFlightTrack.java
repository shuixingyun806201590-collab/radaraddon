package com.yourname.radaraddon;

import net.minecraft.world.level.ChunkPos;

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
}
