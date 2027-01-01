package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;
import com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.patch;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.smooth;

/** One coherent apron around the entire massif, irrespective of cell boundaries. */
public final class WonderApproach {
    public static final int EXTENT = 450;
    private WonderApproach() {}

    static double edge(WonderSite s, int x, int z) {
        if (s == null) return Double.POSITIVE_INFINITY;
        double dx = x - s.x(), dz = z - s.z();
        return Math.sqrt(dx*dx + dz*dz) - s.radius();
    }

    static double intensity(double edge) {
        return .32 * smooth(450, 190, edge) + .68 * smooth(275, 0, edge);
    }

    static int family(WonderSite s, int x, int z, double edge) {
        if (edge >= EXTENT || s == null) return -1;
        // Keep the same deposits across the last relief columns and the first
        // bare native columns. Let the patch noise open gaps farther downhill.
        if (edge <= 24) return s.index()/8;
        double score = .68 * patch(s.key() ^ 0x9d91aa2L, x, z, 36)
                + .32 * patch(s.key() ^ 0x2b3ff29L, x, z, 8);
        double coverage = switch (s.index()/8) {
            case 0 -> .78;
            case 1 -> .96;
            case 2, 3 -> .87;
            case 4, 5 -> .64;
            case 6 -> .70;
            default -> .37;
        };
        double amount = 1 - smooth(24, 150, edge) * (1 - coverage * intensity(edge));
        return score < amount ? s.index()/8 : -1;
    }

    /** Shared by the distant palette and actual surface. Cores get their own rock caps. */
    public static int family(ContinentGuide g, int x, int z) {
        if (g == null || !g.v9() || !g.hasWater()) return -1;
        WonderSite s = WonderLayout.forGuide(g).at(x,z,480);
        return family(s, x, z, edge(s,x,z));
    }

    static boolean bare(int family) {
        return family >= 0 && family <= 3 || family == 6;
    }

    static boolean red(int family, int variant) {
        return family == 2 || family == 3 && (variant == 1 || variant == 5);
    }

    static boolean chalkCoast(int variant) {
        return variant == 0 || variant == 3 || variant == 6;
    }

    static Material stone(int family, WonderSite s, int x, int y, int z, double edge) {
        return stone(family,s.index()%8,s.key(),x,y,z,edge);
    }

    static Material stone(int family, int variant, long key, int x, int y, int z, double edge) {
        double bed = patch(key ^ 0x5ab82043L, x, z, 9);
        if (red(family,variant)) {
            if (bed < .42 * smooth(105,255,edge)) return Material.TRAIL;
            int layer = Math.floorMod(y + Math.floorDiv(x - 2*z, 67) + (int)(bed*5), 11);
            return layer < 2 ? Material.TERRA : layer < 4 ? Material.OCHRE : Material.RUST;
        }
        return switch (family) {
            case 0 -> bed < .18 ? Material.MORAINE : bed < .70 ? Material.LANE : Material.ASH;
            case 1 -> bed + intensity(edge) < .94 ? Material.TRAIL :
                    bed < .36 ? Material.FACE : bed < .66 ? Material.SLATE : Material.DARK;
            case 3 -> bed < .32 ? Material.ASH : bed < .75 ? Material.FACE :
                    variant == 2 || variant == 6 ? Material.SLATE : Material.MORAINE;
            case 4 -> bed < .38 ? Material.MOSS : bed < .73 ? Material.MORAINE : Material.CHALK;
            case 5 -> bed < .16 ? Material.MOSSY : bed < .65 ? Material.MOSS : Material.ROOTS;
            case 6 -> chalkCoast(variant) ? (bed < .34 ? Material.MORAINE : Material.CHALK) :
                    bed < .23 ? Material.ASH : bed < .64 ? Material.FACE : Material.DARK;
            default -> bed < .54 ? Material.SLATE : Material.DARK;
        };
    }

    static Rock rock(Material cap) {
        return switch (cap) {
            case MORAINE -> Rock.CHALK;
            case LANE -> Rock.GRAVEL;
            case ASH -> Rock.GREY;
            case TRAIL -> Rock.COARSE;
            case ROOTS -> Rock.SOIL;
            case FACE -> Rock.TUFF;
            case SLATE -> Rock.SLATE;
            case DARK -> Rock.BASALT;
            case TERRA -> Rock.RED;
            case OCHRE -> Rock.OCHRE;
            case RUST -> Rock.RUST;
            case CHALK -> Rock.WHITE;
            case MOSS -> Rock.MOSS;
            case MOSSY -> Rock.LICHEN;
            default -> throw new IllegalArgumentException("Unknown wonder surface " + cap);
        };
    }

    /** Native terrain can stand above the union or show through between spurs.
     * Preserve the living forest floor, roads and the floodplain in either sampler. */
    static Rock nativeCap(ContinentGuide guide, WonderSite s, int x, int y, int z, double edge, double[] water) {
        if (!guide.v9() || y < 63 || edge >= EXTENT) return Rock.AIR;
        int family = family(s,x,z,edge);
        if (family < 0 || edge < 0 && !bare(family) || guide.trunks().reserved(x,z,3)
                || guide.water(x,z,water) && water[0] < 32) return Rock.AIR;
        return rock(stone(family,s,x,y,z,edge));
    }

    // A thin sight corridor just in front of the chosen lookout, widening into
    // the foothills. Do not thin the flanking woodland into a circular clearing.
    static boolean sight(WonderLayout layout, WonderSite s, int x, int z) {
        if (s == null) return false;
        WonderVantage v = layout.vantage(s);
        if (v == null) return false;
        int ax = x-v.x(), az = z-v.z(), dx = s.x()-v.x(), dz = s.z()-v.z();
        if (Math.abs(ax) < 13 && Math.abs(az) < 13) return true;
        double t = (double)(ax*dx+az*dz)/(dx*dx+dz*dz);
        return t >= 0 && t < .35 && Math.abs(ax*dz-az*dx) < (11+31*t) * Math.sqrt(dx*dx+dz*dz);
    }
}
