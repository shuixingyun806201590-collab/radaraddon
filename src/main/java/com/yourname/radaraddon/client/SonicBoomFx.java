package com.yourname.radaraddon.client;

/**
 * A crack of an N-wave waiting to play (SonicBoomClient): the tail crack, or both cracks of a vapour-onset boom that is still
 * travelling (SB-02). Holds the source point; the sound is placed toward it from wherever the camera is at play time. A source
 * on the camera (the pilot's own boom) plays at the camera. Top-level class, not on the event bus.
 */
public final class SonicBoomFx {
	public long dueTick;
	public double x, y, z;
	public byte band;
	public float volume, pitch, shake;
}
