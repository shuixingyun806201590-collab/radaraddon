package com.yourname.radaraddon.dhground.client;

/** Immutable six-face texture albedo. Biome tint affects only model quads marked as tinted. */
final class DhGroundObjectFaceMaterial {
    final boolean valid;
    private final float[][] faces;
    // Only liquid water has a separate straight-alpha sample for the DH column bridge.
    private final int straightWater;
    DhGroundObjectFaceMaterial(float[][] faces) {
        this(faces, true);
    }
    DhGroundObjectFaceMaterial(float[][] faces, boolean valid) {
        this(faces, valid, null);
    }
    DhGroundObjectFaceMaterial(float[][] faces, boolean valid, float[] water) {
        this.straightWater = water == null ? 0 :
                (channel(water[3]*255) << 24) | ((int)water[0] << 16) | ((int)water[1] << 8) | (int)water[2];
        this.valid = valid;
        this.faces = new float[6][];
        for (int i = 0; i < 6; i++) this.faces[i] = faces[i].clone();
    }
    // RGB 0..2 is literal; 3..5 is multiplied by the per-column biome tint at mesh build time.
    // Water is opaque in this pass: fold in the sprite opacity just as for the deep-water atlas.
    static void particle(float[] sum, float[] rgba, boolean leaves, boolean water) {
        int offset = leaves || water ? 3 : 0;
        float weight = water ? rgba[3] : 1;
        for (int i = 0; i < 3; ++i) sum[offset + i] = rgba[i] * weight;
        sum[6] = 1;
    }

    // DH multiplies the particle by biome RGB with integer division, then applies opacity itself.
    int airWater(int tint) {
        int c = straightWater;
        return (c & 0xff000000)
                | (((c >>> 16 & 255) * (tint >>> 16 & 255) / 255) << 16)
                | (((c >>> 8 & 255) * (tint >>> 8 & 255) / 255) << 8)
                | ((c & 255) * (tint & 255) / 255);
    }

    int color(int face, int tint, boolean hasTint) {
        float[] c = faces[face];
        float r = hasTint ? ((tint >>> 16) & 255) / 255f : 1;
        float g = hasTint ? ((tint >>> 8) & 255) / 255f : 1;
        float b = hasTint ? (tint & 255) / 255f : 1;
        return (channel(c[0] + c[3] * r) << 16) | (channel(c[1] + c[4] * g) << 8) | channel(c[2] + c[5] * b);
    }
    private static int channel(float value) { return Math.max(0, Math.min(255, Math.round(value))); }
}
