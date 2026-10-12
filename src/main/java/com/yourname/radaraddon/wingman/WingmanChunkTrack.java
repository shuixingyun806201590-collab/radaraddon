package com.yourname.radaraddon.wingman;

import net.minecraft.world.level.ChunkPos;

/**
 * 僚机跨块票状态。顶层类，禁止塞进 EventBus。
 */
public final class WingmanChunkTrack {

	public ChunkPos here;
	public ChunkPos ahead;
	public int hereRadius;
	public int aheadRadius;
	public double x;
	public double y;
	public double z;
	public float yaw;
	public int dimKey;
	public int missing;
	public long lastHoldTime;

	public WingmanChunkTrack() {}
}
