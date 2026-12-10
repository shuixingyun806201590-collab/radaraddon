package com.yourname.radaraddon.dhground.client;

/** Immutable six-face texture albedo. Biome tint affects only model quads marked as tinted. */
final class DhGroundObjectFaceMaterial {
    final boolean valid;
    private final float[][] faces;
    DhGroundObjectFaceMaterial(float[][] faces) {
        this(faces, true);
    }
    DhGroundObjectFaceMaterial(float[][] faces, boolean valid) {
        this.valid = valid;
        this.faces = new float[6][];
        for (int i = 0; i < 6; i++) this.faces[i] = faces[i].clone();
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
