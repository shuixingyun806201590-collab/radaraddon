package com.yourname.radaraddon.dhground.client;

/** 4x4 patches per 256-block parent. Align switches with the 64-block fine groups.
 * No clock or frame noise: revisiting the same ground always gives the same order. */
final class DhGroundObjectLod {
    static final int ALL = 0xffff;
    private DhGroundObjectLod() {}

    static int radius(int patchX, int patchZ, boolean retaining) {
        int h = patchX * 0x9e3779b9 + patchZ * 0x7f4a7c15;
        h = (h ^ (h >>> 16)) * 0x85ebca6b;
        // Eight bands from 1344 to 1792 on approach, with 128 blocks of hysteresis.
        return (retaining ? 1472 : 1344) + ((h >>> 29) << 6);
    }

    static boolean detailed(int x, int z, double cameraX, double cameraZ, boolean retaining) {
        double dx = x * 64.0 + 32 - cameraX, dz = z * 64.0 + 32 - cameraZ;
        int r = radius(x, z, retaining);
        return dx * dx + dz * dz <= r * r;
    }

    static int mask(int pageX, int pageZ, double cameraX, double cameraZ, int previous) {
        int result = 0;
        for (int bit = 0; bit < 16; bit++) {
            int x = pageX * 4 + (bit >> 2), z = pageZ * 4 + (bit & 3);
            if (detailed(x, z, cameraX, cameraZ, (previous & (1 << bit)) != 0)) result |= 1 << bit;
        }
        return result;
    }
}
