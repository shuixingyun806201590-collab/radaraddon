package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;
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
        if (edge <= 0) return s.index()/8;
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
        return score < coverage * intensity(edge) ? s.index()/8 : -1;
    }

    /** Shared by the distant palette and actual surface. Cores get their own rock caps. */
    public static int family(ContinentGuide g, int x, int z) {
        if (g == null || !g.v9() || !g.hasWater()) return -1;
        WonderSite s = WonderLayout.forGuide(g).at(x,z,480);
        return family(s, x, z, edge(s,x,z));
    }

    static Material stone(int family, WonderSite s, int x, int y, int z, double edge) {
        double bed = patch(s.key() ^ 0x5ab82043L, x, z, 9);
        int layer = Math.floorMod(y + Math.floorDiv(x - 2*z, 67), 11);
        return switch (family) {
            case 0 -> bed < .18 ? Material.MORAINE : bed < .70 ? Material.LANE : Material.ASH;
            case 1 -> bed + intensity(edge) < .94 ? Material.TRAIL :
                    bed < .36 ? Material.FACE : bed < .66 ? Material.SLATE : Material.DARK;
            case 2, 3 -> edge > 155 && bed < .42 ? Material.TRAIL :
                    layer < 2 ? Material.TERRA : layer < 4 ? Material.OCHRE : Material.RUST;
            case 4 -> bed < .38 ? Material.MOSS : bed < .73 ? Material.MORAINE : Material.CHALK;
            case 5 -> bed < .16 ? Material.MOSSY : bed < .65 ? Material.MOSS : Material.ROOTS;
            case 6 -> bed < .23 ? Material.LANE : bed < .64 ? Material.ASH : Material.FACE;
            default -> bed < .54 ? Material.SLATE : Material.DARK;
        };
    }

    static int rgb(int family, WonderSite s, int x, int y, int z, double edge) {
        return WonderMesh.rgb(switch (stone(family,s,x,y,z,edge)) {
            case MORAINE -> WonderColumn.Rock.CHALK;
            case ASH -> WonderColumn.Rock.GREY;
            case TRAIL, ROOTS -> WonderColumn.Rock.SOIL;
            case FACE -> WonderColumn.Rock.TUFF;
            case SLATE -> WonderColumn.Rock.SLATE;
            case DARK -> WonderColumn.Rock.BASALT;
            case TERRA -> WonderColumn.Rock.RED;
            case OCHRE -> WonderColumn.Rock.OCHRE;
            case RUST -> WonderColumn.Rock.RUST;
            case CHALK -> WonderColumn.Rock.WHITE;
            case MOSS, MOSSY -> WonderColumn.Rock.MOSS;
            default -> WonderColumn.Rock.STONE;
        });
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
