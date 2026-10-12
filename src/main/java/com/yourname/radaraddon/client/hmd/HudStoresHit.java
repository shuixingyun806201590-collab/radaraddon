package com.yourname.radaraddon.client.hmd;

/**
 * STORES 条点击区。必须独立顶层类，禁止 {@code HudStoresBar$Hit}。
 */
public record HudStoresHit(int index, int x0, int y0, int x1, int y1) {
	public boolean contains(int x, int y) {
		return x >= x0 && x < x1 && y >= y0 && y < y1;
	}
}
