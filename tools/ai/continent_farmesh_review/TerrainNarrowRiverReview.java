package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.util.List;

/** An eight-block-wide river lies between lattice corners, crosses a negative-coordinate tile edge at its midpoint. */
public final class TerrainNarrowRiverReview {
    private static int checks;
    private static void require(boolean ok, String why) { checks++; if (!ok) throw new AssertionError(why); }
    private static short[] fill(int n, int value) { short[] a = new short[n]; Arrays.fill(a, (short) value); return a; }

    private static DhGroundTile river(int tx) {
        short[] h = fill(100, 110), cw = fill(121, DhGroundTile.NO_WATER), hw = fill(100, DhGroundTile.NO_WATER);
        for (int i = -1; i <= DhGroundTile.N; i++) { h[DhGroundTile.at(i, 0)] = 90; hw[DhGroundTile.at(i, 0)] = 100; }
        DhGroundTile t = new DhGroundTile(0, tx, 0, (short) 63, (short) -64, h, fill(64, 1), null, null, null, fill(121, 110))
                .withWater(cw, hw);
        boolean[] split = new boolean[100]; Arrays.fill(split, true);
        short[] ex = fill(72, 110), ez = fill(72, 110), sub = fill(256, 110);
        short[] wx = fill(72, DhGroundTile.NO_WATER), wz = fill(72, DhGroundTile.NO_WATER);
        for (int i = 0; i <= DhGroundTile.N; i++) { ez[DhGroundFine.edgeZAt(i, 0)] = 90; wz[DhGroundFine.edgeZAt(i, 0)] = 100; }
        for (int i = 0; i < DhGroundTile.N; i++) for (int k = 0; k < 4; k++) sub[DhGroundFine.subAt(i, 0, k)] = 90;
        return t.withFine(new DhGroundFine(split, ex, ez, sub, wx, wz));
    }

    private static boolean drawnAt(DhGroundTile t, int i, int j, double x, double z) {
        double[] points = new double[DhGroundWater.VERTEX_DOUBLES];
        int n = DhGroundWater.vertices(t, i, j, points);
        for (int q = 0; q < n * 3; q += 9) {
            double ax = points[q], az = points[q + 2], bx = points[q + 3], bz = points[q + 5], cx = points[q + 6], cz = points[q + 8];
            double det = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz);
            if (Math.abs(det) < 1e-12) continue;
            double a = ((bz - cz) * (x - cx) + (cx - bx) * (z - cz)) / det;
            double b = ((cz - az) * (x - cx) + (ax - cx) * (z - cz)) / det;
            if (a >= -1e-9 && b >= -1e-9 && a + b <= 1 + 1e-9) return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        DhGroundTile left = river(-1), right = river(0);
        require(drawnAt(left, 7, 0, 8, 0.5) && drawnAt(right, 0, 0, 0, 0.5),
                "narrow river geometry breaks at the tile's shared edge midpoint");
        require(Math.abs(DhGroundWater.surface(left, 8, 0.5) - 101.05) < 1e-9
                        && Math.abs(DhGroundWater.surface(right, 0, 0.5) - 101.05) < 1e-9,
                "surface queries disagree with actual wet edge geometry");
        require(Math.abs(DhGroundColours.height(left, 8, 0.5) - 90) < 1e-9,
                "water colour/depth queried coarse bank height instead of the actual fine river bed");
        for (int q = 1; q < 160; q++) {
            double across = q / 10.0;
            DhGroundTile t = across <= 8 ? left : right;
            double x = across <= 8 ? across : across - 8;
            require(Double.isFinite(DhGroundWater.surface(t, x, 0.5)), "narrow river has an internal dry gap at " + across);
        }
        require(Double.isNaN(DhGroundWater.surface(left, 7, 0)), "strict dry corner acquired water");
        DhGroundTile roundTrip = DhGroundDiskCache.decode(DhGroundDiskCache.encode(left));
        require(roundTrip.fine != null && Arrays.equals(left.fine.waterX, roundTrip.fine.waterX)
                        && Arrays.equals(left.fine.waterZ, roundTrip.fine.waterZ), "disk round trip lost sampled edge water");
        require(drawnAt(roundTrip, 7, 0, 8, 0.5), "river disconnected after disk reopen decode");
        int x = left.tx * left.size() + 7 * left.cell() + left.cell() / 2, z = left.cell() / 2;
        var trueDry = new DhGroundTruthApply.Column(x, z, 90, DhGroundSurfaceRule.NO_WATER, DhGroundTruthApply.L0);
        DhGroundTile corrected = DhGroundTruthApply.apply(List.of(trueDry), key -> key == left.key() ? left : null, 0).get(left.key());
        require(corrected != null && corrected.fine == null, "water-only real dry update retained stale predicted fine water");
        require(Double.isNaN(DhGroundWater.surface(corrected, 7.5, 0.5)), "actual dry midpoint was flooded by predicted river");
        System.out.println("NARROW_RIVER_RESULT checks=" + checks + " failed=0; exact shared-edge geometry and query coverage");
    }
}
