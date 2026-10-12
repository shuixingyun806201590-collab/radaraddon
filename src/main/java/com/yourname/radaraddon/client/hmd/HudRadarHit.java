package com.yourname.radaraddon.client.hmd;

/**
 * B-scope 点击区。必须独立顶层类，禁止 {@code HudRadarScope$Hit}。
 */
public record HudRadarHit(String id, int x0, int y0, int x1, int y1, long shipId) {
	public boolean contains(int x, int y) {
		return x >= x0 && x < x1 && y >= y0 && y < y1;
	}
}
