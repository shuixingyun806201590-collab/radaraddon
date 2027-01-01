package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import java.util.Arrays;
import static com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.*;

/**
 * Bake first into the existing 128 KiB plan page. At most 75 instanced strips per span, including
 * both sides, with priority by distance to the segment. Kinds 202..224 are deck widths, 225..255
 * camera-facing beam widths in quarters of a block. No chunk queries, independent of the tile cache.
 */
final class DhGroundBridgeProxy {
    static final int MAX_QUADS = 75;
    private static final int STONE = 0xa99e87, CONCRETE = 0xbbb9b2, STEEL = 0x525960;
    private final DhGroundProxyGeometry page;
    private TrunkBridgeSpan span;
    private int length, deck, half, base;
    private double dx, dz;
    private int quads, spacing = 1;

    DhGroundBridgeProxy(DhGroundProxyGeometry page) { this.page = page; }

    void bake(TrunkBridgeSpan[] bridges) {
        if (bridges.length == 0) return;
        long[] order = new long[bridges.length];
        int count = 0;
        for (int i = 0; i < bridges.length; i++) {
            var s = bridges[i];
            double x = (double)s.x0() - page.cx, z = (double)s.z0() - page.cz;
            double u = (double)s.x1() - s.x0(), v = (double)s.z1() - s.z0();
            if (Math.max(Math.abs(x),Math.abs(z)) > 16000 || Math.max(Math.abs(x+u),Math.abs(z+v)) > 16000) continue;
            double len2 = u*u + v*v;
            if (len2 < 1) continue;
            double t = Math.max(0, Math.min(1, -(x*u + z*v) / len2));
            double distance = (x + u*t)*(x + u*t) + (z + v*t)*(z + v*t);
            if (distance <= 4608 * 4608) order[count++] = (long)distance << 32 | i;
        }
        Arrays.sort(order, 0, count);
        for (int i = 0; i < count && page.bridgeRoom(); i++) {
            // Avoid stacking several subpixel stays or truss diagonals into one pixel.
            // The silhouette, towers, piers, and last stay remain at the same coordinates.
            long distance2 = order[i] >>> 32;
            spacing = distance2 > 3000*3000 ? 3 : distance2 > 1500*1500 ? 2 : 1;
            build(bridges[(int)order[i]]);
        }
        spacing = 1;
    }

    int build(TrunkBridgeSpan s) {
        span = s;
        length = s.length();
        if (length < 1 || !page.bridgeRoom()) return 0;
        dx = ((double)s.x1()-s.x0()) / length;
        dz = ((double)s.z1()-s.z0()) / length;
        deck = s.deckY() + 1;
        base = deck - Math.max(8, s.depth() + 4);
        half = s.deckHalfWidth();
        quads = 0;
        page.reserve(s.x0(), s.z0(), s.x1(), s.z1(), s.halfWidth() + 8);
        line(0, deck, 0, length, deck, 0, 202 + half*2, s.rail() ? 0x686157 : 0x373a3d);
        for (int side = -1; side <= 1; side += 2) {
            beam(0, deck-1, side*half, length, deck-1, side*half, 2.3, s.rail() ? STEEL : 0x908f8d);
            int offset = side * (s.rail() ? 1 : half);
            beam(0, deck+.28, offset, length, deck+.28, offset, .62, s.rail() ? 0xb6ada2 : CONCRETE);
        }
        switch (s.kind()) {
            case H2 -> stays();
            case H3, R3 -> ribs();
            case R1 -> arcade();
            case R2 -> truss();
            default -> piers(30);
        }
        return quads;
    }

    private void pier(int x, int colour) {
        beam(x, base, 0, x, deck-1, 0, 4.25, colour);
        beam(x, deck-3, -half, x, deck-3, half, 2.0, colour);
    }

    private void piers(int max) {
        int count = span.pierCount();
        for (int i = 0; i < Math.min(max, count); i++)
            pier(span.pierAlong(count <= max ? i : (int)((long)i*count/max)), CONCRETE);
    }

    private void stays() {
        int top = span.topY();
        for (int tower = 0; tower < 2; tower++) {
            int x = span.pierAlong(tower);
            pier(x, CONCRETE);
            for (int side = -1; side <= 1; side += 2) {
                beam(x, deck-4, side*7, x, top, side, 3.0, CONCRETE);
                beam(x, base, side*7, x, deck-4, side*7, 3.5, 0x969795);
                for (int dir = -1; dir <= 1; dir += 2) {
                    int run = Math.min(length/4 - 2, dir < 0 ? x : length - x);
                    int count = spacing == 1 ? 6 : spacing == 2 ? 4 : 3;
                    for (int k = 1; k <= count; k++) {
                        int y = deck + 32 + 24*k/count;
                        beam(x, y, side*2, x + dir*run*k/count, deck+.5, side*6, .53, 0xd5cfc2);
                    }
                }
            }
            beam(x, top-9, -3, x, top-9, 3, 2, CONCRETE);
            beam(x, top, -1, x, top, 1, 1.25, 0xc34835);
        }
    }

    private void ribs() {
        int colour = span.rail() ? 0x494c51 : CONCRETE;
        for (int side = -1; side <= 1; side += 2) {
            int r = (half - 1)*side;
            for (int k = 0; k < 14; k++) {
                int a = length*k/14, b = length*(k+1)/14;
                beam(a, span.archY(a), r, b, span.archY(b), r, 2.5, colour);
                if (k != 0 && k%2 == 0)
                    beam(a, span.archY(a), r, a, deck, r, 1.3, colour);
            }
        }
    }

    private void arcade() {
        int start = 0, piers = Math.min(7, span.pierCount());
        for (int i = 0; i <= piers; i++) {
            int end = i < piers ? span.pierAlong(i) : length;
            if (i < piers) pier(end, STONE);
            int parts = Math.min(7, (MAX_QUADS - 5 - 2*piers)/(piers+1));
            double radius = Math.min(10.0, (end-start)*.5);
            double x = start, y = deck - 2 - radius;
            for (int k = 1; k <= parts; k++) {
                double angle = k * Math.PI / parts;
                double nx = start + (end-start)*.5*(1-Math.cos(angle));
                double ny = deck - 2 - radius*(1-Math.sin(angle));
                beam(x, y, 0, nx, ny, 0, 3.0, STONE);
                x = nx; y = ny;
            }
            start = end;
        }
    }

    private void truss() {
        piers(10);
        int pitch = 7*spacing;
        int panels = Math.min((MAX_QUADS-quads-2)/2, Math.max(4, (length+pitch/2)/pitch));
        for (int side = -1; side <= 1; side += 2) {
            int r = side*half;
            beam(0, deck+9, r, length, deck+9, r, 1.55, STEEL);
            for (int k = 0; k < panels; k++) {
                int a = length*k/panels, b = length*(k+1)/panels;
                beam(a, deck + (k%2)*9, r, b, deck + (1-k%2)*9, r, 1.25, STEEL);
            }
        }
    }

    private void beam(double x, double y, double r, double u, double v, double s, double width, int rgb) {
        line(x,y,r,u,v,s,224 + Math.max(1, (int)Math.round(width*4)), rgb);
    }

    private void line(double a, double y, double r, double b, double h, double s, int style, int rgb) {
        int x0 = (int)Math.round(span.x0() + a*dx - r*dz), z0 = (int)Math.round(span.z0() + a*dz + r*dx);
        int x1 = (int)Math.round(span.x0() + b*dx - s*dz), z1 = (int)Math.round(span.z0() + b*dz + s*dx);
        if (++quads > MAX_QUADS) throw new IllegalStateException("Bridge face budget");
        page.bridge(x0,z0,y,x1,z1,h,rgb,style);
    }
}
