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
    private static final int CONCRETE = 0xbbb9b2, STEEL = 0x525960;
    private static final int RED = 0xdf4239;
    private final DhGroundProxyGeometry page;
    private TrunkBridgeSpan span;
    private int length, deck, half, base;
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
            // Avoid stacking several subpixel truss diagonals into one pixel.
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
        deck = s.deckY() + 1;
        // The catalogue's depth is representative, not the floor at each pier.
        base = -64;
        half = s.deckHalfWidth();
        quads = 0;
        page.reserve(s.x0(), s.z0(), s.x1(), s.z1(), s.halfWidth() + 8);
        boolean trussed = s.kind() == R1 || s.kind() == R2;
        line(0, deck, 0, length, deck, 0, 202 + half*2, trussed ? STEEL : s.rail() ? 0x686157 : 0x373a3d);
        for (int side = -1; side <= 1; side += 2) {
            beam(0, deck-1, side*half, length, deck-1, side*half, 2.3, s.rail() ? STEEL : 0x908f8d);
            if (trussed) continue;
            int offset = side * half;
            beam(0, deck+.28, offset, length, deck+.28, offset, .62, s.kind() == R3 ? 0xb6ada2 : CONCRETE);
        }
        switch (s.kind()) {
            case H2 -> towers();
            case H3, R3 -> ribs();
            case R1, R2 -> truss();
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

    private void towers() {
        // Only structure yields to loaded columns. DhGroundStays owns the cables at every range.
        int road = span.deckY(), top = span.topY();
        for (int tower = 0; tower < 2; tower++) {
            int x = span.pierAlong(tower);
            for (int side = -1; side <= 1; side += 2) {
                // The socket row sits one block outboard of the parapet. Under the distant
                // stays the first and last projected bolts bound one slim edge strip per fan.
                for (int dir=-1; dir<=1; dir+=2)
                    beam(x+dir*stayArm(0),road+STAY_RISE,side*STAY_SIDE,
                            x+dir*stayArm(STAYS-1),road+STAY_RISE,side*STAY_SIDE,1.5,CONCRETE);
                int foot = side * legCentre(0), below = span.proxyFootY();
                if (below > base) beam(x,base,side*LEG_BASE,x,below,side*LEG_BASE,3.0,CONCRETE);
                beam(x,below,side*LEG_BASE,x,road,foot,3.0,CONCRETE);
                beam(x,road,foot,x,road+LEG_KNEE,foot,3.0,CONCRETE);
                // Pass through every projected socket, even when the two legs converge on a skew grid.
                int last = LEG_KNEE;
                for (int j=0; j<STAYS; j++) {
                    int h = stayHeight(j);
                    beam(x,road+last,side*legCentre(last),x,road+h,side*legCentre(h),3.0,CONCRETE);
                    last = h;
                }
                beam(x,road+last,side*legCentre(last),x,top-1,side,2.0,CONCRETE);
                beam(x,top-1,side,x,top,side,1.0,RED);
            }
            beam(x, road+26, -legCentre(26), x, road+26, legCentre(26), 2.0, CONCRETE);
            beam(x, road+37, -legCentre(37), x, road+37, legCentre(37), 2.0, CONCRETE);
        }
    }

    private void ribs() {
        int colour = span.rail() ? 0x494c51 : CONCRETE;
        for (int side = -1; side <= 1; side += 2) {
            int r = span.archSide()*side;
            for (int k = 0; k < 14; k++) {
                int a = length*k/14, b = length*(k+1)/14;
                beam(a, span.archY(a), r, b, span.archY(b), r, 2.5, colour);
                if (k != 0 && k%2 == 0)
                    beam(a, span.archY(a), r, a, deck, r, 1.3, colour);
            }
        }
    }

    private void truss() {
        // Keep joints on the block grid. Only exceptionally long spans need
        // a coarser multiple to keep both sides in the same fixed-size page.
        // Reserve both chords and all four end posts before decimating any long web.
        int pairs = (MAX_QUADS-quads-6)/2;
        int limit = pairs - Math.min(4, span.pierCount());
        int joint = span.diagonal() ? 12 : 8;
        int pitch = joint * Math.max(spacing, 1+(length-1)/(joint*limit));
        piers(Math.min(10, pairs - (length+pitch-1)/pitch));
        int top = span.topY(), bottom = span.deckY();
        for (int side = -1; side <= 1; side += 2) {
            int r = side*half;
            beam(0, base, r, 0, top, r, 1.5, STEEL);
            beam(length, base, r, length, top, r, 1.5, STEEL);
            beam(0, top, r, length, top, r, 1.0, STEEL);
            for (int a = 0; a < length; a += pitch) {
                boolean down = (a/pitch & 1) == 0;
                int b = Math.min(length, a+pitch);
                int step = down ? b-a : pitch-(b-a);
                int end = top - Math.round((top-bottom) * step / (float)pitch);
                beam(a, down ? top : bottom, r, b, end, r, 1.0, STEEL);
            }
        }
    }

    private void beam(int x, double y, int r, int u, double v, int s, double width, int rgb) {
        line(x,y,r,u,v,s,224 + Math.max(1, (int)Math.round(width*4)), rgb);
    }

    private void line(int a, double y, int r, int b, double h, int s, int style, int rgb) {
        int x0 = span.blockX(a,r), z0 = span.blockZ(a,r);
        int x1 = span.blockX(b,s), z1 = span.blockZ(b,s);
        if (++quads > MAX_QUADS) throw new IllegalStateException("Bridge face budget");
        page.bridge(x0,z0,y,x1,z1,h,rgb,style);
    }
}
