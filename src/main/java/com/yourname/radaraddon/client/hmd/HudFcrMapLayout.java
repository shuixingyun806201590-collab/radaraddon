package com.yourname.radaraddon.client.hmd;

import java.util.ArrayList;
import java.util.List;

/**
 * 机载 GPS 图布局。必须独立顶层类，禁止 {@code HudFcrMapPanel$Layout}。
 */
public final class HudFcrMapLayout {
	public int x, y, w, h;
	public int gx, gy, gw, gh;
	public final List<HudFcrMapHit> hits = new ArrayList<>();
}
