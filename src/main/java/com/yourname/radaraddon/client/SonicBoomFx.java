package com.yourname.radaraddon.client;

/** A single pending crack, with its emission position and the game tick at which it reaches the listener. */
public final class SonicBoomFx {
	public long dueTick;
	SonicVapourState sourceCloud;
	public double x, y, z;
	public byte band;
	public float volume, shake;
}
