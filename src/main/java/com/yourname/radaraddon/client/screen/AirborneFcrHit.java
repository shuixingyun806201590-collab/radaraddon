package com.yourname.radaraddon.client.screen;

/**
 * 机载 FCR 屏点击区。必须独立顶层类，禁止 {@code AirborneFcrScreen$MHit}。
 */
public record AirborneFcrHit(String id, int x0, int y0, int x1, int y1, byte extra) {
	public boolean contains(int x, int y) {
		return x >= x0 && x < x1 && y >= y0 && y < y1;
	}
}
