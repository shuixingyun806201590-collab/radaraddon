package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

/** Minimal client descriptor. No guide, chunk, server, name strings or seed leave the planner. */
public record WonderLandmark(int id, int x, int y, int z, int radius, int height,
        int beaconX, int beaconY, int beaconZ, int effectX, int effectY, int effectZ) {
    public WonderLandmark(int id, int x, int y, int z, int radius, int height,
            int beaconX, int beaconY, int beaconZ) {
        this(id, x, y, z, radius, height, beaconX, beaconY, beaconZ, x, 0, z);
    }
    public String name() { return id < 32 ? WonderMassifs.NAMES[id] : WonderWilds.NAMES[id - 32]; }
    public String note() { return id < 32 ? WonderMassifs.NOTES[id] : WonderWilds.NOTES[id - 32]; }

    public static WonderLandmark[] all(ContinentGuide g) {
        if (g == null || !g.v9() || !g.hasWater()) return new WonderLandmark[0];
        WonderLayout layout = WonderLayout.forGuide(g);
        WonderLandmark[] result = new WonderLandmark[layout.size()];
        int count = 0;
        WonderColumn col = new WonderColumn();
        for (int i = 0; i < layout.size(); i++) {
            WonderSite s = layout.site(i);
            if (s == null) continue;
            WonderVantage v = layout.vantage(s);
            int bx = 0, by = 0, bz = 0;
            if (v != null && v.type() == WonderVantage.LIGHT) {
                bx = v.x(); by = v.level() + WonderVantage.LANTERN; bz = v.z();
            }
            int x = s.x(), z = s.z(), y = 0;
            if (s.index() / 8 == 1) {
                // Centre the plume in a real vent, including the off-axis double cone.
                double u = s.index() == 9 ? -.288 : s.index() == 14 ? .14 : 0;
                double t = s.index() == 9 ? -.15 : s.index() == 14 ? -.16 : s.index() == 12 ? -.065 : 0;
                x += (int)Math.round(s.radius() * (u * s.cos() - t * s.sin()));
                z += (int)Math.round(s.radius() * (u * s.sin() + t * s.cos()));
                col.sample(s, x, z, 1);
                y = Math.max(s.base(), col.top);
            } else if (s.haven() != null && s.haven().kind == 3) {
                // Mill spillway, immediately downstream of the second drop in WonderHaven.
                var h = s.haven();
                x = h.wx(68,-2);
                z = h.wz(68,-2);
                y = h.level + 1;
            }
            result[count++] = new WonderLandmark(s.index(), s.x(), s.base(), s.z(), s.radius(), s.height(),
                    bx, by, bz, x, y, z);
        }
        return Arrays.copyOf(result, count);
    }
}
