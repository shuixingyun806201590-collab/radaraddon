package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Independent geometric/codec counterexamples for the water channel, invoking the production methods unchanged. */
public final class TerrainWaterGeometryReview {
    private static int checks;

    private static void require(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static short[] fill(int n, int value) {
        short[] a = new short[n]; Arrays.fill(a, (short) value); return a;
    }

    private static DhGroundTile tile(int tx, int ground, int water) {
        return new DhGroundTile(0, tx, 0, (short) 63, (short) -64,
                fill(100, ground), fill(64, 1), null, null, null, fill(121, ground))
                .withWater(fill(121, water), fill(100, water));
    }

    private static int at(int i, int j) { return (i + 1) * DhGroundTile.CORNERS + j + 1; }

    private static double area(DhGroundTile t, int i, int j) {
        double[] v = new double[DhGroundWater.VERTEX_DOUBLES];
        int n = DhGroundWater.vertices(t, i, j, v);
        double total = 0;
        for (int k = 0; k < n * 3; k += 9) {
            double dx1 = v[k + 3] - v[k], dz1 = v[k + 5] - v[k + 2];
            double dx2 = v[k + 6] - v[k], dz2 = v[k + 8] - v[k + 2];
            double signed = dz1 * dx2 - dx1 * dz2;
            require(signed >= -1e-9, "water triangle has downward winding");
            total += signed / 2;
            for (int q = k; q < k + 9; q += 3) {
                require(v[q] >= i && v[q] <= i + 1 && v[q + 2] >= j && v[q + 2] <= j + 1,
                        "water geometry escapes its cell");
            }
        }
        return total;
    }

    public static void main(String[] args) throws Exception {
        DhGroundTile wet = tile(-1, 90, 100);
        require(Math.abs(area(wet, 3, 4) - 1) < 1e-9, "fully wet water overlaps or leaves holes");
        require(Math.abs(DhGroundWater.surface(wet, 3.5, 4.5) - 101.05) < 1e-9,
                "water block top is not converted to the rendered face");
        DhGroundTile dryMid = tile(-1, 90, 100);
        dryMid.heightWater[DhGroundTile.at(3, 4)] = DhGroundTile.NO_WATER;
        require(Math.abs(area(dryMid, 3, 4) - 0.75) < 1e-9, "explicit dry midpoint not clipped once");
        require(Double.isNaN(DhGroundWater.surface(dryMid, 3.5, 4.5)), "known dry midpoint still flooded");
        DhGroundTile wetMid = tile(-1, 90, DhGroundTile.NO_WATER);
        wetMid.heightWater[DhGroundTile.at(3, 4)] = 100;
        require(Math.abs(area(wetMid, 3, 4) - 0.25) < 1e-9, "narrow river sampled at midpoint disappeared");
        require(Double.isFinite(DhGroundWater.surface(wetMid, 3.5, 4.5)), "wet midpoint not queryable");
        DhGroundTile dryBasin = tile(-1, 40, DhGroundTile.NO_WATER);
        require(area(dryBasin, 3, 4) == 0, "explicit dry basin acquired global sea geometry");

        DhGroundTile left = tile(-1, 90, 100), right = tile(0, 90, 100);
        left.cornerWater[at(8, 4)] = right.cornerWater[at(0, 4)] = DhGroundTile.NO_WATER;
        left.corners[at(8, 4)] = right.corners[at(0, 4)] = 130;
        for (int k = 1; k < 100; k++) {
            double z = 3 + k / 100.0;
            double a = DhGroundWater.surface(left, 8, z), b = DhGroundWater.surface(right, 0, z);
            require(Double.isNaN(a) && Double.isNaN(b) || Math.abs(a - b) < 1e-8,
                    "water query seam at negative-coordinate neighboring tiles, z=" + z);
        }

        boolean[] splits = new boolean[DhGroundFine.F * DhGroundFine.F]; Arrays.fill(splits, true);
        DhGroundTile detailed = wet.withFine(new DhGroundFine(splits, fill(72, 92), fill(72, 92), fill(256, 92)));
        int i = 3, j = 4, x = detailed.tx * detailed.size() + i * detailed.cell() + detailed.cell() / 2;
        int z = j * detailed.cell() + detailed.cell() / 2;
        var loaded = new DhGroundTruthApply.Column(x, z, 70, DhGroundSurfaceRule.NO_WATER, DhGroundTruthApply.L0);
        Map<Long, DhGroundTile> changed = DhGroundTruthApply.apply(List.of(loaded), k -> k == detailed.key() ? detailed : null, 0);
        DhGroundTile actual = changed.get(detailed.key());
        int midpoint = DhGroundTile.at(i, j);
        require(actual != null && actual.heightWater[midpoint] == DhGroundTile.NO_WATER,
                "loaded midpoint's no-water mask lost");
        require(actual.heightFrom[midpoint] == DhGroundTruthApply.L0, "loaded midpoint provenance lost");
        require(actual.fine == null, "stale predicted subcells remain above actual loaded ground");
        var lower = new DhGroundTruthApply.Column(x, z, 92, 120, DhGroundTruthApply.L1);
        changed = DhGroundTruthApply.apply(List.of(lower), k -> k == actual.key() ? actual : null, 0);
        DhGroundTile retained = changed.getOrDefault(actual.key(), actual);
        require(retained.heights[midpoint] == 70 && retained.heightWater[midpoint] == DhGroundTile.NO_WATER,
                "L1 replaced a loaded L0 midpoint");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) { DhGroundWater.write(out, actual); }
        DhGroundTile decoded = DhGroundWater.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), detailed);
        require(Arrays.equals(actual.heightWater, decoded.heightWater) && Arrays.equals(actual.cornerWater, decoded.cornerWater),
                "shared packet/disk codec changed water levels");
        require(Arrays.equals(actual.heightFrom, decoded.heightFrom) && Arrays.equals(actual.cornerFrom, decoded.cornerFrom),
                "shared packet/disk codec changed source priorities");
        boolean rejected = false;
        try { DhGroundWater.read(new DataInputStream(new ByteArrayInputStream(new byte[]{16})), wet); }
        catch (IOException expected) { rejected = true; }
        require(rejected, "unknown codec flags accepted");
        byte[] invalid = new byte[1 + 121]; invalid[0] = 4; invalid[1] = 3;
        rejected = false;
        try { DhGroundWater.read(new DataInputStream(new ByteArrayInputStream(invalid)), wet); }
        catch (IOException expected) { rejected = true; }
        require(rejected, "unknown source priority accepted");
        System.out.println("WATER_GEOMETRY_RESULT checks=" + checks + " failed=0");
    }
}
