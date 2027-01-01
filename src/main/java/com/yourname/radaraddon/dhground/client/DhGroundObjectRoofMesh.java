package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectRoof;
import static com.yourname.radaraddon.dhground.DhGroundObjectRoof.*;

/** Full horizontal resolution for the surface, with an optional detached canopy. */
final class DhGroundObjectRoofMesh {
    private DhGroundObjectRoofMesh() {}

    static int bit(int x, int z) { return 1 << ((x >> 4) * 4 + (z >> 4)); }

    static DhGroundObjectQuads.Data bake(DhGroundObjectRoof page) {
        var faces = new DhGroundObjectQuads();
        int used = 0;
        for (int x = 0; x < 64; x++) {
            int start = 0;
            for (int z = 0; z < 64; z++) {
                if ((page.mask & bit(x,z)) == 0) { start = z + 1; continue; }
                int i = x * 64 + z, color = page.material[i], light = page.light[i] & 255;
                if ((z & 15) == 15 || page.material[i+1] != color || page.light[i+1] != page.light[i]
                        || page.y[i+1] != page.y[i]) {
                    faces.quadLit(3, page.y[i], x, start, x+1, z+1, color, color >>> 24, light, 15);
                    used++;
                    start = z+1;
                }
                if (page.bed[i] != 0) {
                    faces.quadLit(3, page.floor[i], x, z, x+1, z+1, page.bed[i], page.bed[i] >>> 24, light, 15);
                    used++;
                }
                used += side(faces, page, i, x-1, z, 0, x, z);
                used += side(faces, page, i, x+1, z, 1, x+1, z);
                used += side(faces, page, i, x, z-1, 4, z, x);
                used += side(faces, page, i, x, z+1, 5, z+1, x);
            }
        }
        if (page.hasCrowns()) crowns(faces, page, DhGroundObjectMeshBuild.MAX_VERTICES / 6 - used);
        return faces.finish();
    }

    private static int ground(DhGroundObjectRoof page, int i) {
        return page.bed[i] != 0 ? page.floor[i] : page.y[i];
    }

    private static int side(DhGroundObjectQuads faces, DhGroundObjectRoof page, int i,
            int x, int z, int axis, int plane, int u) {
        int j = x * 64 + z, high = ground(page, i), count = 0;
        boolean known = x >= 0 && x < 64 && z >= 0 && z < 64 && (page.mask & bit(x,z)) != 0;
        // Compare submerged banks with their neighbour's bed, not its water or canopy.
        int low = known ? ground(page,j) : Math.max(page.minimum, high - 16);
        if (low < high) {
            int color = page.bed[i] != 0 ? page.bed[i] : page.material[i];
            faces.quadLit(axis, plane, u, low, u+1, high, color, color >>> 24, page.light[i] & 255, 15);
            count++;
        }
        if (page.bed[i] != 0) {
            low = known ? Math.max(high, page.y[j]) : high;
            if (low < page.y[i]) {
                faces.quadLit(axis, plane, u, low, u+1, page.y[i], page.material[i],
                        DhGroundObjectChunk.WATER, page.light[i] & 255, 15);
                count++;
            }
        }
        return count;
    }

    private static void crowns(DhGroundObjectQuads faces, DhGroundObjectRoof page, int budget) {
        // Reserve complete columns only. Two caps and at most two exposed strips per
        // shared edge (both directions together) fit within six quads per column.
        int end = page.y.length;
        if (budget < 6 * end) {
            for (int i = 0; i < end; i++) {
                if (page.crown(i) == 0 || (page.mask & bit(i >> 6, i & 63)) == 0) continue;
                if (budget < 6) { end = i; break; }
                budget -= 6;
            }
        }
        for (int i = 0; i < end; i++) {
            long span = page.crown(i);
            if (span == 0) continue;
            int x = i >> 6, z = i & 63;
            if ((page.mask & bit(x,z)) == 0) continue;
            int top = crownTop(span), bottom = crownBottom(span);
            leaf(faces, span, 3, top, x, z, z+1);
            if (bottom > page.y[i]) leaf(faces, span, 2, bottom, x, z, z+1);
            edge(faces, page, span, i-64, end, 0, x, z);
            edge(faces, page, span, i+64, end, 1, x+1, z);
            edge(faces, page, span, i-1, end, 4, z, x);
            edge(faces, page, span, i+1, end, 5, z+1, x);
        }
    }

    private static void edge(DhGroundObjectQuads faces, DhGroundObjectRoof page, long span,
            int j, int end, int axis, int plane, int u) {
        int low = crownBottom(span), high = crownTop(span);
        // Each chunk can hand over to a fine mesh alone. Keep its cut faces, but
        // never extrude a leaf below its own measured base, even at a page edge.
        if ((plane & 15) != 0) {
            low = Math.max(low, ground(page, j));
            long next = j < end ? page.crown(j) : 0;
            if (next != 0 && crownBottom(next) < high && crownTop(next) > low) {
                if (crownBottom(next) > low) leaf(faces, span, axis, plane, u, low, crownBottom(next));
                low = crownTop(next);
            }
        }
        if (low < high) leaf(faces, span, axis, plane, u, low, high);
    }

    private static void leaf(DhGroundObjectQuads faces, long span, int axis, int plane, int u, int v, int end) {
        faces.quadLit(axis, plane, u, v, u+1, end, (int)span, DhGroundObjectChunk.LEAVES, crownLight(span), 15);
    }
}
