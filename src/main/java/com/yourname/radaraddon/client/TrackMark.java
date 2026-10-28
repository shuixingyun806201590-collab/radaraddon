package com.yourname.radaraddon.client;

/**
 * TR-2 一段履带印（世界坐标的四边形条带一节，客户端）。顶层类，可复用（环形缓冲里循环覆盖）。
 * 起端两角 = 上一节的末端两角（条带不断缝）；v = 沿履带走过的距离 / 0.25 m（贴图一行一块履带板）。
 */
public final class TrackMark {
	/** 起端左 / 右角、末端左 / 右角（x, y, z）。 */
	public double ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz;
	public float v0, v1;
	public float r, g, b, alpha;
	public boolean skid;
	public int light;
	public long born;
	public Object level;
}
