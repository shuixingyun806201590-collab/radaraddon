package com.yourname.radaraddon.wingman;

import net.minecraft.world.level.ChunkPos;

/**
 * 一座站台当前挂着的 GPS/盘旋锚点票。顶层类，禁止塞进 EventBus。
 */
public final class WingmanGpsTrack {

	public static final int MAX = 8;

	public final ChunkPos[] pos = new ChunkPos[MAX];
	public int n;
	public int dimKey;
	public long lastPulse;

	public WingmanGpsTrack() {}
}
