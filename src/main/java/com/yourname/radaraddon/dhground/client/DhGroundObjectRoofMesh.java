package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectRoof;

/** Full horizontal resolution for the first visible surface. Never bridge an unknown column. */
final class DhGroundObjectRoofMesh {
    private DhGroundObjectRoofMesh() {}

    static int bit(int x, int z) { return 1 << ((x >> 4) * 4 + (z >> 4)); }

    static DhGroundObjectQuads.Data bake(DhGroundObjectRoof page) {
        var faces = new DhGroundObjectQuads();
        for (int x = 0; x < 64; x++) {
            int start = 0;
            for (int z = 0; z < 64; z++) {
                if ((page.mask & bit(x,z)) == 0) { start = z + 1; continue; }
                int i = x * 64 + z, color = page.material[i], light = page.light[i] & 255;
                if ((z & 15) == 15 || page.material[i+1] != color || page.light[i+1] != page.light[i]
                        || page.y[i+1] != page.y[i]) {
                    faces.quadLit(3, page.y[i], x, start, x+1, z+1, color, color >>> 24, light, 15);
                    start = z+1;
                }
                if (page.bed[i] != 0)
                    faces.quadLit(3, page.floor[i], x, z, x+1, z+1, page.bed[i], page.bed[i] >>> 24, light, 15);
                side(faces, page, i, x-1, z, 0, x, z);
                side(faces, page, i, x+1, z, 1, x+1, z);
                side(faces, page, i, x, z-1, 4, z, x);
                side(faces, page, i, x, z+1, 5, z+1, x);
            }
        }
        return faces.finish();
    }

    private static void side(DhGroundObjectQuads faces, DhGroundObjectRoof page, int i,
            int x, int z, int axis, int plane, int u) {
        int high = page.y[i];
        boolean known = x >= 0 && x < 64 && z >= 0 && z < 64 && (page.mask & bit(x,z)) != 0;
        // Cut edges need a short skirt. Across chunk boundaries the neighbour can
        // be replaced independently by a fine group between two frames.
        int low = known ? page.y[x*64+z] : Math.max(page.minimum, high - 16);
        if (low >= high) return;
        int color = page.material[i];
        if (page.bed[i] != 0) low = Math.max(low, page.floor[i]);
        if (low < high)
            faces.quadLit(axis, plane, u, low, u+1, high, color, color >>> 24, page.light[i] & 255, 15);
    }
}
