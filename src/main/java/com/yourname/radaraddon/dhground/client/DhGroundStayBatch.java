package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import java.util.Arrays;
import static com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.*;

/** One 16-byte instance per cable, in tower order. Only rebuilt on catalogue or cell changes. */
final class DhGroundStayBatch {
    static final int REBUILD = 256;
    private static final int RADIUS = 4608;
    static final int CABLES = STAYS * 4, PER_TOWER = CABLES + 2;
    private static final int MAX_TOWERS = 8192 / PER_TOWER;

    private DhGroundStayBatch() {}

    static DhGroundObjectQuads.Data build(TrunkBridgeSpan[] spans, int cx, int cz) {
        long[] keys = null;
        int n = 0;
        for (int k = 0; k < spans.length; ++k) {
            var s = spans[k];
            if (s.kind() != H2) continue;
            for (int tower = 0; tower < 2; ++tower) {
                int p = s.pierAlong(tower);
                long x = (long)s.blockX(p,0)-cx, z = (long)s.blockZ(p,0)-cz;
                if (Math.abs(x) > RADIUS || Math.abs(z) > RADIUS || x*x+z*z > RADIUS*RADIUS) continue;
                if (keys == null) keys = new long[spans.length*2];
                keys[n++] = (x*x+z*z) << 32 | (k*2 + tower);
            }
        }
        if (n == 0) return null;
        if (n > MAX_TOWERS) {
            Arrays.sort(keys,0,n);
            n = MAX_TOWERS;
        }
        int[] words = new int[n*PER_TOWER*4];
        int used = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int k = 0; k < n; ++k) {
            int code = (int)keys[k];
            var s = spans[code >>> 1];
            int p = s.pierAlong(code & 1), deck = s.deckY();
            int below = s.proxyFootY();
            lo = Math.min(lo,below);
            hi = Math.max(hi,deck+stayHeight(STAYS-1));
            for (int side = -1; side <= 1; side += 2)
                for (int dir = -1; dir <= 1; dir += 2)
                    for (int i = 0; i < STAYS; ++i) {
                        int h = stayHeight(i);
                        words[used++] = point(s,p,side*legCentre(h),cx,cz);
                        words[used++] = point(s,p+dir*stayArm(i),side*STAY_SIDE,cx,cz);
                        words[used++] = ((deck+h)&65535) | ((deck+STAY_RISE)<<16);
                        words[used++] = (i<<24) | 0xdbdcda;
                    }
            // A coarse section can omit the short junction above a cutwater.
            // Keep a narrow core inside each tapered leg until the distant bridge takes over.
            for (int side = -1; side <= 1; side += 2) {
                words[used++] = point(s,p,side*legCentre(0),cx,cz);
                words[used++] = point(s,p,side*LEG_BASE,cx,cz);
                words[used++] = (deck&65535) | (below<<16);
                words[used++] = (7<<24) | 0x595b5a;
            }
        }
        return new DhGroundObjectQuads.Data(words,lo,hi,true,false);
    }

    private static int point(TrunkBridgeSpan s,int along,int side,int cx,int cz) {
        return ((s.blockX(along,side)-cx)&65535) | ((s.blockZ(along,side)-cz)<<16);
    }

    // Core GL 3.2 lacks instance divisors. Duplicate attributes once on these machines only.
    static int[] triangles(int[] words) {
        int[] flat = new int[words.length*6];
        int at = 0;
        for (int i = 0; i < words.length; i += 4) {
            for (int v = 0; v < 6; v++) {
                System.arraycopy(words,i,flat,at,4);
                int corner = v < 3 ? v : v == 3 ? 2 : v == 4 ? 1 : 3;
                flat[at+3] |= (1+corner)<<28;
                at += 4;
            }
        }
        return flat;
    }
}
