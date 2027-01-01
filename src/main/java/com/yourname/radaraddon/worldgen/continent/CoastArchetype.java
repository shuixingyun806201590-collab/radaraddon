package com.yourname.radaraddon.worldgen.continent;

import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.mix;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.patch;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.smooth;
import static java.lang.Math.*;

/** World-coordinate shoreline shared by FINAL, the springs surface pass and FarMesh.
 * Only the dry side of a river can become a bar. Never narrow a navigable channel.
 * The analytic bed relaxes into the existing shelf and upland, not into a fixed Y. */
public final class CoastArchetype {
    public static final int NONE = 0, BAY = 1, CAPE = 2, DELTA = 3;
    private static final ThreadLocal<double[]> WATER = ThreadLocal.withInitial(() -> new double[6]);
    private static final ThreadLocal<CoastArchetype> LOCAL = ThreadLocal.withInitial(CoastArchetype::new);
    private long guideId;
    private WonderLayout layout;
    private static final int MIN = 35, MAX = 112, FADE = 48;
    // Shared immutable bounds. At full weight, exact inclusive tops also let
    // the distant sampler resolve a stack without another density evaluation.
    private static final ContinentShaping.Bed[] BOUNDS = bounds();

    private CoastArchetype() {}

    private static ContinentShaping.Bed[] bounds() {
        var result = new ContinentShaping.Bed[(MAX - MIN + 1) * FADE];
        for (int y = MIN; y <= MAX; y++) for (int t = 0; t < FADE; t++) {
            int slack = t + max(0, t - 32) * 7;
            result[(y - MIN) * FADE + t] = new ContinentShaping.Bed(y - slack, y + slack);
        }
        return result;
    }

    public static int kind(ContinentGuide guide, int x, int z) {
        if (!guide.v9()) return NONE;
        double d = guide.coast(x, z);
        if (d < -60 || d > 180) return NONE;
        double[] water = WATER.get();
        boolean wet = guide.water(x, z, water);
        return kind(guide, x, z, d, wet, water);
    }

    static int kind(ContinentGuide g, int x, int z, double d, boolean wet, double[] water) {
        if (d < -60 || d > 180) return NONE;
        if (wet && estuary(d, water) > .14) return DELTA;
        if (d > 82 || wet && water[0] < 0) return NONE;
        return cape(g, x, z, d) >= .40 ? CAPE : BAY;
    }

    // A convex headland has less land on its four flanks than at its centre.
    // The 168 m field breaks long, almost straight shores into independent bays.
    static double cape(ContinentGuide g, int x, int z, double d) {
        double convex = d - .25 * (g.coast(x - 96, z) + g.coast(x + 96, z)
                + g.coast(x, z - 96) + g.coast(x, z + 96));
        double rock = .38 - g.erosion(x, z) + .014 * min(14, g.lift(x, z))
                + .11 * max(-1, min(1, convex / 17)) + .39 * (patch(g.seed ^ 4097, x, z, 168) - .5);
        return smooth(.012, .154, rock);
    }

    private static double estuary(double d, double[] water) {
        if (water[5] != 1 || water[2] > 64) return 0;
        return smooth(-92, -25, d) * smooth(180, 80, d)
                * smooth(water[3], .55 * water[3], water[0]);
    }

    /** Single jittered candidate in each 32 m square. Radius < 9 and inset >= 10,
     * so a stack is continuous over chunk edges without extra neighbour queries. */
    static double stack(ContinentGuide g, int x, int z) {
        long k = mix(g.seed ^ 0x78b01af3L, x >> 5, z >> 5);
        if ((k & 7) >= 5) return 0;
        int cx = (x & ~31) + 10 + (int)((k >>> 5 & 255) % 12);
        int cz = (z & ~31) + 10 + (int)((k >>> 13 & 255) % 12);
        int dx = x - cx, dz = z - cz;
        double r = dx*dx + dz*dz;
        if (r >= 81) return 0;
        double centre = g.coast(cx, cz);
        if (centre < -50 || centre > -20) return 0;
        double radius = 4.5 + (k >>> 21 & 7) * .45;
        double shoulder = smooth(radius + .75, .4, sqrt(r) + .9 * (patch(k, x, z, 3) - .5));
        return (11 + (k >>> 25 & 15)) * shoulder;
    }

    /** Reconstruct the continuous waterline under the eighth-block sand slices. */
    static int sandLayers(ContinentGuide g, int x, int z, int y) {
        double d = g.coast(x,z);
        if (d < 0 || cape(g,x,z,d) > .002) return 0;
        double beach = 62.1 + d * .089 + (patch(g.seed ^ 0x970bfe2L, x, z, 22) - .5) * 1.35;
        return round(beach) == y ? max(1, min(8, (int)round((beach-y+.5)*8))) : 0;
    }

    public static ContinentShaping.Bed bed(ContinentGuide g, int x, int z) {
        return bed(g,x,z,true);
    }

    // Called while WonderLayout itself is under construction. All lighthouse
    // candidates have already passed the R+180 minimum distance test.
    static ContinentShaping.Bed foundation(ContinentGuide g, int x, int z) {
        return bed(g,x,z,false);
    }

    private static ContinentShaping.Bed bed(ContinentGuide g, int x, int z, boolean protect) {
        if (!g.v9()) return null;
        double d = g.coast(x, z);
        if (d <= -135 || d >= 180) return null;
        // FINAL applies this bound *after* WonderColumn.union. A sea cliff or
        // arch must never be truncated at the height of an ordinary beach.
        double keep = 1;
        if (protect && g.hasWater()) {
            var local = LOCAL.get();
            if (local.guideId != g.id) {
                local.layout = WonderLayout.forGuide(g);
                local.guideId = g.id;
            }
            WonderSite site = local.layout.at(x,z,76);
            if (site != null) {
                keep = smooth(8,76,WonderApproach.edge(site,x,z));
                if (keep == 0) return null;
            }
        }
        double[] w = WATER.get();
        boolean wet = g.water(x, z, w);
        if (wet && w[0] < 0) return null;
        double delta = wet ? estuary(d, w) : 0;
        double fade = smooth(-135, -64, d) * smooth(122, 56, d);
        double channel = wet ? smooth(0, w[3], w[0]) : 1;
        fade = max(delta, fade * channel) * keep;
        if (fade <= 0) return null;

        double gale = cape(g, x, z, d);
        double grain = patch(g.seed ^ 0x970bfe2L, x, z, 22) - .5;
        double beach = 62.1 + d * (d > 0 ? .089 : .158) + grain * 1.35;
        double crag = (16 + 14 * patch(~g.seed, x, z, 46) + 5 * grain)
                * smooth(-5, 8, d + 5 * grain) * smooth(82, 18, d);
        if (d < -10 && d > -60 && gale > 0) crag += stack(g, x, z);
        double shore = beach + crag * gale;
        if (wet) {
            double rim = w[2] + 1 + min(0, w[4]);
            shore = rim + (shore - rim) * channel;
            double bars = .74 * patch(~g.seed, x, z, 27) + .26 * patch(g.seed, x, z, 7);
            double flats = rim + (bars - .58) * 4.2 * smooth(0, 5, w[0]);
            shore += (flats - shore) * delta;
        }
        int y = max(MIN, min(MAX, (int)round(shore)));
        int t = min(FADE - 1, (int)round((1 - fade) * FADE));
        return BOUNDS[(y - MIN) * FADE + t];
    }
}
