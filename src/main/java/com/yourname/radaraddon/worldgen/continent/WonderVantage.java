package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;
import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Output;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import static java.lang.Math.*;

/** At most one immutable candidate per site, chosen on the guide, independent of
 * first visit. The owner chunk confirms footing and headroom before the first write. */
record WonderVantage(int type, int x, int z, int dx, int dz, int level) {
    static final int PLATFORM = 1, LIGHT = 2, WHARF = 3, LANTERN = 12;

    static WonderVantage choose(ContinentGuide g, WonderSite s) {
        return choose(g,s,null);
    }

    static WonderVantage choose(ContinentGuide g, WonderSite s, WonderLayout layout) {
        int family = s.index() / 8;
        long phase = s.key() >>> 24 & 255;
        double high = -Double.MAX_VALUE;
        WonderVantage best = null;
        double[] w = new double[6];
        for (int n = 0; n < 96; n++) {
            double angle = (n + phase / 256.) * (2 * PI / 96);
            double u = cos(angle), v = sin(angle);
            for (int pad = 189; pad <= 251; pad += 31) {
                int x = ((int)floor(s.x() + (s.radius() + pad) * u) & ~15) + 8;
                int z = ((int)floor(s.z() + (s.radius() + pad) * v) & ~15) + 8;
                double distance = hypot(s.x() - x, s.z() - z) - s.radius();
                if (distance < 180 || distance > 260 || g.trunks().reserved(x, z, 12)) continue;
                if (layout != null && layout.at(x,z,480) != s) continue;
                int dx = abs(x-s.x()) >= abs(z-s.z()) ? Integer.signum(s.x()-x) : 0;
                int dz = dx == 0 ? Integer.signum(s.z()-z) : 0;
                int type = PLATFORM, level = 0;
                double coast = g.coast(x, z), grade = g.lift(x, z);
                if (coast < 10) continue;
                if (g.water(x, z, w) && w[0] < 12) {
                    if ((family != 4 && family != 5) || w[0] < 0 || w[0] > 2
                            || !g.water(x + 5 * dx, z + 5 * dz, w) || w[0] > -2) continue;
                    type = WHARF;
                    level = (int)w[2] + 1;
                } else if (family == 6) {
                    if (coast > 48 || CoastArchetype.cape(g, x, z, coast) < .51) continue;
                    level = lightBase(g, x, z);
                    if (level < 72) continue;
                    type = LIGHT;
                } else if (coast < 85 || g.erosion(x,z) < .17) continue;
                double slope = abs(g.lift(x+10,z) - g.lift(x-10,z))
                        + abs(g.lift(x,z+10) - g.lift(x,z-10));
                if (slope > 3) continue;
                double sight = 0;
                for (int k = 1; k <= 5; k++) {
                    int xx = x + (s.x()-x)*k/12, zz = z + (s.z()-z)*k/12;
                    sight = max(sight, g.lift(xx,zz) - grade - k * 2);
                    if (g.trunks().reserved(xx,zz,6)) sight += 1;
                }
                if (sight > 4) continue;
                double axis = abs(u*s.sin()-v*s.cos());
                double score = (type == WHARF ? 100 : 0) + .4 * level + .6 * grade - slope * 2
                        - sight * 4 - 5 * WildlandField.density(g.seed, x, z)
                        + (family == 3 ? 7 * axis : 0) - .027 * abs(distance - 220);
                if (score > high) {
                    best = new WonderVantage(type, x, z, dx, dz, level);
                    high = score;
                }
            }
        }
        return best;
    }

    private static int lightBase(ContinentGuide g, int x, int z) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
            if (a*a+b*b > 5) continue;
            var bed = CoastArchetype.foundation(g, x+a, z+b);
            if (bed == null || bed.low() != bed.high()) return 0;
            lo = min(lo, bed.low()); hi = max(hi, bed.high());
        }
        return hi - lo <= 3 ? hi : 0;
    }

    boolean owns(int bx, int bz) { return (x & ~15) == bx && (z & ~15) == bz; }
    boolean covers(int ax, int az) { return footprint((ax-x)*dx+(az-z)*dz, (az-z)*dx-(ax-x)*dz); }
    private int px(int u, int v) { return x + u*dx - v*dz; }
    private int pz(int u, int v) { return z + u*dz + v*dx; }
    private boolean footprint(int u, int v) {
        return switch (type) {
            case LIGHT -> u*u + v*v <= 5;
            case WHARF -> abs(v) <= 2 && u >= -1 && u <= 5;
            default -> u >= -2 && u <= 1 && abs(v) <= 2 || u == -2 && v == -3;
        };
    }

    boolean place(TerrainWorldSnapshot snapshot, ChunkAccess centre, BlockPos.MutableBlockPos p, Output out) {
        var map = TerraceSurface.primed(centre, Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.WORLD_SURFACE);
        if (map == null || !owns(centre.getPos().getMinBlockX(), centre.getPos().getMinBlockZ())) return false;
        int[] ground = new int[81];
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int u = -3; u <= 5; u++) for (int v = -3; v <= 3; v++) {
            if (!footprint(u, v)) continue;
            int ax = px(u,v), az = pz(u,v);
            if (!ContinentGenerationSurface.protectedColumn(snapshot, ax, az)) return false;
            int h = centre.getHeight(map, ax & 15, az & 15);
            if (h < 62 || h + 18 >= centre.getMaxBuildHeight()) return false;
            var top = centre.getBlockState(p.set(ax,h,az));
            if (type == WHARF && top.is(Blocks.WATER)) {
                if (u < 0 || h != level - 1) return false;
                while (h >= level - 13 && top.is(Blocks.WATER)) top = centre.getBlockState(p.set(ax,--h,az));
            } else {
                if (type == WHARF && (u >= 3 || h != level)) return false;
                lo = min(lo, h); hi = max(hi, h);
            }
            if (top.hasBlockEntity() || !ContinentNaturalSurface.ground(top)
                    || !ContinentNaturalSurface.ground(centre.getBlockState(p.set(ax, h-1, az)))) return false;
            ground[(u+3)*9+v+3] = h;
        }
        if (hi - lo > 3 || type == LIGHT && hi != level || !snapshot.isCurrent()) return false;
        build(out, hi, ground);
        return true;
    }

    void build(Output out, int floor, int[] ground) {
        for (int u = -3; u <= 5; u++) for (int v = -3; v <= 3; v++) {
            if (!footprint(u, v)) continue;
            int ax = px(u,v), az = pz(u,v), h = ground[(u+3)*9+v+3];
            if (type == LIGHT) {
                tower(out, ax, az, u, v, h, floor);
                continue;
            }
            if (v == -3) {
                for (int y = h; y <= floor+3; y++) out.put(ax,y,az,
                        y <= floor ? Material.RUBBLE : y == floor+2 ? Material.WORN : Material.OLD);
                continue;
            }
            boolean post = abs(v) == 2 && (type == WHARF ? u == -1 || u == 2 || u == 5 : u == -2 || u == 1);
            if (post) for (int y = h; y < floor; y++) out.put(ax,y,az,Material.STUMP);
            out.put(ax,floor,az,post ? Material.POST : Material.PLANK);
            if (type == WHARF) {
                if (post) out.put(ax,floor+1,az,Material.POST);
            } else if (abs(v) == 2 || u == 1) {
                out.put(ax,floor+1,az,post ? Material.RAIL :
                        (u == 1 ? dz != 0 : dx != 0) ? Material.RAIL_X : Material.RAIL_Z);
            }
        }
    }

    private static void tower(Output out, int x, int z, int u, int v, int h, int floor) {
        int r = u*u + v*v;
        for (int t = h-floor; t <= 15; t++) {
            Material block;
            if (t <= 0) block = Material.SLATE;
            else if (t == 10 && r <= 5 || t == 14 && r <= 4) block = Material.COPPER;
            else if (t == 15 && r < 2) block = Material.CAP;
            else if (t <= 9 && r <= (t <= 3 ? 5 : 2)) {
                if (v == 0 && u > 0 && t <= 2 || r == 0) continue;
                long k = ContinentCountryside.mix(x, z, t);
                block = t == 7 && v == 0 ? Material.GLASS :
                        (k & 7) < 2 ? Material.WORN : (k & 7) == 2 ? Material.OLD : Material.BRICK;
            } else if (t == 11 && r == 0) block = Material.LAMP;
            else if (t == LANTERN && r == 0) block = Material.BEACON;
            else if (t > 10 && t < 14 && r == 2) block = Material.METAL;
            else if (t == 11 && r >= 4) block = Material.RAIL;
            else continue;
            out.put(x, floor+t, z, block);
        }
    }
}
