package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.dhground.DhGroundContinent;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.util.Locale;

/** Rebuild the local reference in the order used by WonderSurface, independently of the mesh bridge. */
public final class WonderReference {
    public record Peak(String name, int id, int x, int z, int height, String rock, int rgb) {}
    public final Peak[] peaks = new Peak[8];
    private final ContinentGuide g;
    private final WonderLayout layout;
    private final double[] water = new double[6];
    private final WonderColumn c = new WonderColumn(), side = new WonderColumn();
    public int wetX, wetZ, wetY;
    public WonderReference(TerrainWorldSnapshot snapshot) {
        g = snapshot.guide();
        layout = WonderLayout.forGuide(g);
    }

    private int top(WonderSite s, int x, int z, WonderColumn dest) {
        dest.sample(s, x, z, WonderLayout.bank(g.water(x,z,water), water));
        return dest.top;
    }

    public int cap(int x, int z) {
        WonderSite s = layout.at(x, z, 0);
        if (s == null || top(s,x,z,c) < 64) return 0;
        c.exposure(top(s,x-1,z,side), top(s,x+1,z,side), top(s,x,z-1,side), top(s,x,z+1,side));
        return WonderMesh.rgb(c.material(c.top));
    }

    public void survey(DhGroundContinent bridge, WonderMesh mesh) {
        int sites = 0, n = 0, wet = 0, roof = 0, cuts = 0, size = WonderLayout.CELL;
        for (int i = Math.floorDiv((int)g.x0,size)*size; i <= g.x0+g.nx*g.cell; i += size)
            for (int j = Math.floorDiv((int)g.z0,size)*size; j <= g.z0+g.nz*g.cell; j += size) {
                WonderSite s = layout.at(i+size/2,j+size/2,size/2);
                if (s == null) continue;
                sites++;
                int f = s.index()/8;
                for (int x = (s.x()-s.radius()) & ~7; x <= s.x()+s.radius(); x += 8)
                    for (int z = (s.z()-s.radius()) & ~7; z <= s.z()+s.radius(); z += 8) {
                        int y = top(s,x,z,c);
                        if (y < 64) continue;
                        n++;
                        var q = mesh.column(x,z);
                        if (q == null || q.top()!=y || bridge.ceiling(x,z,96)<y || q.ceiling()<y || q.ceiling()>308
                                || q.surface(60)!=y || q.surface(311)!=311 || !mesh.intersects(x,z,x,z))
                            throw new AssertionError("cap "+s.index()+" "+x+","+z+" y="+y);
                        if (c.limit < 308) {
                            cuts++;
                            if (q.surface(308) != Math.max(y,c.limit)) throw new AssertionError("terrace");
                        }
                        if (c.waterTop > 0) {
                            if (c.opening<c.lintel) {
                                roof++;
                                if (bridge.riverWater(x,z)!=DhGroundTile.NO_WATER) throw new AssertionError("roof leak");
                            } else if (c.waterTop>y) {
                                if (bridge.riverWater(x,z)!=c.waterTop || q.surface(220)!=y) throw new AssertionError("pool");
                                wet++; wetX=x; wetZ=z; wetY=c.waterTop;
                            }
                        }
                        if (peaks[f]==null || y>peaks[f].height() || (n&63)==0) {
                            int rgb = cap(x,z);
                            if (rgb == 0 || mesh.colour(x,z,y,2)!=rgb || mesh.colour(x,z,330,2)!=0)
                                throw new AssertionError("rock/exposure");
                            if (peaks[f]==null || y>peaks[f].height())
                                peaks[f]=new Peak(WonderSite.FAMILIES[f],s.index(),x,z,y,c.material(y).name(),rgb);
                        }
                    }
            }
        System.out.printf(Locale.ROOT,"sites=%d solid=%d openWater=%d coveredWater=%d cuts=%d%n",sites,n,wet,roof,cuts);
        if (wet==0 || roof==0 || cuts==0) throw new AssertionError("missing hydrology cases");
        for (Peak p : peaks) if (p==null) throw new AssertionError("missing family");
    }
}
