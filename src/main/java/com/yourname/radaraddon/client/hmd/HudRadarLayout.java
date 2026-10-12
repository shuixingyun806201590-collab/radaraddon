package com.yourname.radaraddon.client.hmd;

import java.util.ArrayList;
import java.util.List;

/**
 * B-scope 布局。必须独立顶层类，禁止 {@code HudRadarScope$Layout}。
 */
public final class HudRadarLayout {
	public int x, y, w, h;
	public int gx, gy, gw, gh;
	public final List<HudRadarHit> hits = new ArrayList<>();
}
