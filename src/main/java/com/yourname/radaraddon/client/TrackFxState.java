package com.yourname.radaraddon.client;

import org.joml.Vector3d;

/** TR-2 一格履带的客户端特效状态（上一 tick 的接地点、履带印条带末端）。顶层类。 */
public final class TrackFxState {
	// Client tick only. No reference back to the BE, world, or ship.
	final Vector3d transformed = new Vector3d(), heading = new Vector3d();

	public boolean hasLast;
	public double lastX, lastY, lastZ;
	/** 条带末端：中心点、左右角、累计 v。 */
	public boolean hasMark;
	public double markX, markZ, lx, ly, lz, rx, ry, rz;
	public float markV;
}
