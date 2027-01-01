package com.yourname.radaraddon.campaign.rail;

import java.util.List;

/** V2–V8 only. Old in-progress lines save route nodes and completed chunks, not block plans.
 * Restoring their original pitch and palette keeps both sides of a chunk seam identical. */
final class LegacyRailBridge {
    private static final double ARCH_PITCH = 12, PIER = 3;
    private final double[] arc, runA, runPitch;
    private final List<double[]> line;
    private final int n;

    LegacyRailBridge(List<double[]> line, double[] arc) {
        this.line = line;
        this.arc = arc;
        n = line.size();
        runA = new double[n]; runPitch = new double[n];
        for (int i = 0; i < n; ) {
            if (line.get(i)[3] != 1) { i++; continue; }
            int j = i;
            while (j + 1 < n && line.get(j + 1)[3] == 1) j++;
            int k = Math.max(1, (int) Math.round((arc[j] - arc[i]) / ARCH_PITCH));
            for (int q = i; q <= j; q++) { runA[q] = arc[i]; runPitch[q] = (arc[j] - arc[i]) / k; }
            i = j + 1;
        }
    }

    void column(RailBuild out, int i, int x, int y, int z, int top, int gr, int lat, int hw, boolean half, int clear) {
        double[] c = line.get(i);
        int flags = (int) c[3];
        if (flags == 5) {   // CITY-28: a bridge over the road: a stone deck, a brick parapet under a coping, the road kept under it
            if (lat > hw + 1) return;
            out.ops.add(new int[]{x, top, z, lat <= hw ? RailBuild.DECK : RailBuild.BAND});
            if (half && lat <= hw) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
            if (lat == hw + 1) { out.ops.add(new int[]{x, y, z, RailBuild.BRICK}); out.ops.add(new int[]{x, y + 1, z, RailBuild.CORNICE}); }
            for (int yy = y + (lat == hw + 1 ? 2 : 0); yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
            return;
        }
        if (flags == 1) {
            // viaduct (user 11-03 "还是很丑啊 主要是桥墩 和桥"): a Dutch brick arch viaduct. Its deck 7 wide, ballasted, a stone string
            // course along its edges under a brick parapet; piers as wide as the deck and 3 thick on a stone plinth, a stone cap
            // where the arches spring; between them semicircular brick arches, their soffit rounded by upside-down stairs, solid
            // brickwork above to the deck; an abutment at each end.
            if (lat > hw + 1) return;
            out.ops.add(new int[]{x, top, z, lat <= hw ? (lat <= 1 ? RailBuild.BALLAST : RailBuild.SHOULDER) : RailBuild.BAND});
            if (half && lat <= hw) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
            // the parapet: a course of brick under a stone coping (solid: it stays one line where a slope steps the deck)
            if (lat == hw + 1) { out.ops.add(new int[]{x, y, z, RailBuild.BRICK}); out.ops.add(new int[]{x, y + 1, z, RailBuild.CORNICE}); }
            for (int yy = y + (lat == hw + 1 ? 2 : 0); yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
            double pitch = runPitch[i], u = arc[i] - runA[i], m = pitch <= 0 ? 0 : u - Math.round(u / pitch) * pitch;   // from the nearest pier
            double r = Math.max(1.5, (pitch - PIER) / 2), fromPier = Math.abs(m);
            int bed = gr;
            if (fromPier <= PIER / 2.0 || pitch < PIER + 3) {   // a pier (or an abutment): down to the ground, plinth and cap
                int spring = top - 1 - (int) Math.round(r);
                for (int yy = top - 1; yy > bed; yy--) out.ops.add(new int[]{x, yy, z, yy == spring && fromPier <= PIER / 2.0 - 0.5 ? RailBuild.BAND : RailBuild.BRICK});
                return;
            }
            // in an arch: the soffit at distance d from the crown is r - sqrt(r^2 - d^2) under the crown (top - 2)
            double dc = pitch / 2 - fromPier;   // from the arch's crown
            double h = dc >= r ? r : r - Math.sqrt(r * r - dc * dc);
            double soffit = top - 1 - h;
            int low = (int) Math.round(soffit);
            if (low <= bed) { for (int yy = top - 1; yy > bed; yy--) out.ops.add(new int[]{x, yy, z, RailBuild.BRICK}); return; }
            for (int yy = top - 1; yy > low; yy--) out.ops.add(new int[]{x, yy, z, RailBuild.BRICK});
            // the lowest course: a stair whose low half faces the pier where the soffit steps down, else a full brick
            double dx = (i + 1 < n ? line.get(i + 1)[0] : c[0]) - (i > 0 ? line.get(i - 1)[0] : c[0]), dz = (i + 1 < n ? line.get(i + 1)[2] : c[2]) - (i > 0 ? line.get(i - 1)[2] : c[2]);
            double sg = Math.signum(m == 0 ? 1 : m);   // toward the pier this column is nearer to: back along the line when m > 0
            double fx = -dx * sg, fz = -dz * sg;
            int facing = Math.abs(fx) >= Math.abs(fz) ? (fx > 0 ? 1 : 3) : (fz > 0 ? 2 : 0);
            boolean step = dc > 1.2;   // off the crown the soffit climbs: the stair's low half on the pier's side
            out.ops.add(new int[]{x, low, z, step ? RailBuild.STAIR + facing : RailBuild.BRICK});
            return;
        }
    }
}
