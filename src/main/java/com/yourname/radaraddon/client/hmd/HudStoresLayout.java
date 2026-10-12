package com.yourname.radaraddon.client.hmd;

/**
 * STORES 条布局。必须独立顶层类，禁止 {@code HudStoresBar$Layout}。
 */
public final class HudStoresLayout {
	public int x, y, w, h;
	public final java.util.ArrayList<HudStoresHit> hits = new java.util.ArrayList<>();
}
