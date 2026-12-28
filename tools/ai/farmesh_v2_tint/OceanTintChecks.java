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
        var nativeWater = new DhGroundObjectFaceMaterial(new float[6][6], true, new float[]{178.9f,178.9f,178.9f,.7f});
        int rgba = nativeWater.airWater(0x3f76e4);
        check((rgba & 0xffffff) == 0x2b529f, "water not premultiplied in DH");
        check(DhGroundObjectAirColumns.material(DhGroundObjectChunk.WATER, rgba) == 0xcb2b529f00000000L,
                "captured native water material, alpha and RGB");
        check(DhGroundObjectAirColumns.material(DhGroundObjectChunk.SOLID, rgba) == 0x0f2b529f00000000L,
                "solid is opaque and unclassified");
        int[] offsets = new int[257];
        for (int i = 0; i <= 256; ++i) offsets[i] = i;
        short[] bottoms = new short[256], tops = new short[256];
        byte[] kinds = new byte[256];
        Arrays.fill(tops,(short)63);
        Arrays.fill(kinds,(byte)DhGroundObjectChunk.WATER);
        for (int i = 0; i < 4; ++i) {
            bottoms[255] = (short)(i == 1 ? 48 : 0);
            tops[255] = (short)(i == 2 ? 62 : 63);
            kinds[255] = (byte)(i == 3 ? DhGroundObjectChunk.SOLID : DhGroundObjectChunk.WATER);
            var column = new DhGroundObjectChunk(0,0,-64,320,1L,offsets,bottoms,tops,new int[256],kinds);
            check(DhGroundObjectAirColumns.openSea(column,63) == (i == 0), "only uniform deep sea");
        }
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
