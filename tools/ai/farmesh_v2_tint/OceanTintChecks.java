package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.util.Arrays;
import java.util.List;

/** Run with main classes on the class path. No client or OpenGL context required. */
public final class OceanTintChecks {
    private static int checks;

    private static void check(boolean ok, String name) {
        ++checks;
        if (!ok) throw new AssertionError(name);
    }

    private static DhGroundObjectFaceMaterial particle(boolean leaves, boolean water) {
        float[] texel = {180, 180, 180, 0.7f};
        float[][] faces = new float[6][7];
        for (float[] face : faces) DhGroundObjectFaceMaterial.particle(face, texel, leaves, water);
        return new DhGroundObjectFaceMaterial(faces);
    }

    public static void main(String[] args) {
        var ocean = particle(false, true);
        var foliage = particle(true, false);
        var stone = particle(false, false);
        for (int face = 0; face < 6; ++face) {
            check(ocean.color(face, 0x3f76e4, true) == 0x1f3a71, "ocean tint over grey water sprite");
            check(ocean.color(face, 0x40ff00, true) == 0x207e00, "same cached face, different water");
            check(foliage.color(face, 0x00ff00, true) == 0x00b400, "leaves keep original brightness");
            check(stone.color(face, 0x3f76e4, true) == 0xb4b4b4, "solid retains untinted particle");
        }

        // Turn a generator tile into a local-water tile in two distinct batches, also at a negative key.
        int n = DhGroundTile.N, cell = DhGroundTile.cell(0);
        short[] h = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE];
        short[] c = new short[DhGroundTile.CORNERS * DhGroundTile.CORNERS];
        Arrays.fill(h, (short) -59);
        Arrays.fill(c, (short) -59);
        var tile = new DhGroundTile(0, -1, 0, (short) 63, (short) -64, h, new short[n * n], null, null, null, c);
        check(!DhGroundWater.local(tile), "starts at sea fallback");
        int[] before = DhGroundColours.kinds(tile);
        for (int offset : new int[]{0, cell / 2}) {
            var in = tile;
            var sample = new DhGroundTruthApply.Column(-cell + offset, offset, -59, 62, DhGroundTruthApply.L0);
            tile = DhGroundTruthApply.apply(List.of(sample), k -> k == in.key() ? in : null, 0).get(in.key());
            check(DhGroundWater.local(tile), "received authoritative samples");
            check(Arrays.equals(before, DhGroundColours.kinds(tile)), "wet classification unchanged");
            double[] xyz = new double[DhGroundWater.VERTEX_DOUBLES];
            for (int i = 0; i < n; ++i) for (int j = 0; j < n; ++j) {
                int count = DhGroundWater.vertices(tile, i, j, xyz);
                check(count == 6, "two water triangles per flat cell");
                for (int k = 1; k < count * 3; k += 3)
                    check(xyz[k] == DhGroundColours.waterFace(63), "water surface height");
            }
        }
        System.out.println("OceanTintChecks " + checks + " passed");
    }
}
