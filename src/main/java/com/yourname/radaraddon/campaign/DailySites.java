package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.company.DailyMissionKind;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Random;
import java.util.function.BiPredicate;

/** Board-time hints only. Placement checks the actual footprint after the mission area is ready. */
public final class DailySites {
    private static final int LAND_REACH = 30000;
    private final ServerLevel level;
    private final Vec3 origin;
    private final DailyMissionKind kind;
    private final Random random;
    private final BiPredicate<Integer, Integer> free;
    private final CampaignSavedData campaign;
    private final CampaignSiegeData siege;
    private final ContinentGuide guide;
    private final double[] water = new double[6];
    private Vec3 best;
    private double bestScore = Double.NEGATIVE_INFINITY;

    private DailySites(ServerLevel level, Vec3 origin, DailyMissionKind kind, long seed, BiPredicate<Integer, Integer> free) {
        this.level = level;
        this.origin = origin;
        this.kind = kind;
        this.free = free;
        random = new Random(seed);
        campaign = CampaignSavedData.get(level);
        siege = CampaignSiegeData.get(level);
        var terrain = TerrainWorldSnapshot.capture(level.getServer(), level.getSeed());
        guide = terrain == null ? null : terrain.guide();
    }

    public static Vec3 pick(ServerLevel level, Vec3 origin, DailyMissionKind kind, long seed,
                            BiPredicate<Integer, Integer> free) {
        if (kind == DailyMissionKind.CITY_BOMBING || !CampaignIntel.inWorld(origin)) return null;
        return new DailySites(level, origin, kind, seed, free).find();
    }

    private Vec3 find() {
        if (campaign.initialized && (kind.fighter() || kind == DailyMissionKind.CAS_FRONTLINE)) {
            var line = siege.fronts.nearestFront(level, origin, LAND_REACH);
            if (line == null) line = siege.fronts.nearestTrench(level, origin, LAND_REACH);
            if (line != null) {
                candidate(line.x, line.z, true, false);
                scatter(line.x, line.z, 8, 35, 120, true);
            }
        }
        if (campaign.initialized && kind == DailyMissionKind.HVT_CONVOY) roads();
        scatter(origin.x, origin.z, 40, 2600, 7200, false);
        if (kind.fighter()) {
            if (best == null) scatter(origin.x, origin.z, 48, 2300, 12000, false);
            return best;
        }
        if (guide != null) {
            // Include the near edge of a distant continent, even if the campaign has not been started.
            double[] xs = guide.polygonX(), zs = guide.polygonZ();
            for (int i=0; i<xs.length && i<24; i++) {
                int j = (i+1)%xs.length;
                double dx = xs[j]-xs[i], dz = zs[j]-zs[i];
                double t = Math.min(1, Math.max(0, ((origin.x-xs[i])*dx+(origin.z-zs[i])*dz)/Math.max(1,dx*dx+dz*dz)));
                scatter(xs[i]+dx*t, zs[i]+dz*t, 6, 500, 3200, false);
            }
        }
        if (best == null) fallback();
        return best;
    }

    private void scatter(double x, double z, int count, int min, int max, boolean front) {
        double angle = random.nextDouble()*Math.PI*2;
        for (int i=0; i<count; i++,angle+=2.39996323) {
            double d = min+random.nextDouble()*(max-min);
            candidate(x+d*Math.cos(angle),z+d*Math.sin(angle),front,false);
        }
    }

    private void roads() {
        for (var graph : CampaignRoadData.get(level).graphs) {
            if (graph == null || graph.edges.isEmpty()) continue;
            int start = random.nextInt(graph.edges.size());
            for (int i=0; i<Math.min(32,graph.edges.size()); i++) {
                var edge = graph.edges.get((start+i)%graph.edges.size());
                if (edge.state != RoadEdge.BUILT || edge.points()<3) continue;
                int k = 1+random.nextInt(edge.points()-2);
                if (road(edge.kind[k-1]) && road(edge.kind[k]) && road(edge.kind[k+1]))
                    candidate(edge.px[k],edge.pz[k],false,true);
            }
        }
    }

    static boolean road(byte k) {
        return k == RoadKind.GROUND || k == RoadKind.CUT || k == RoadKind.FILL;
    }

    private void candidate(double px, double pz, boolean front, boolean road) {
        int x=(int)Math.floor(px), z=(int)Math.floor(pz);
        double dist = Math.hypot(origin.x-x, origin.z-z);
        if (dist<(kind.fighter()?2250:front?240:1600) || dist>(kind.fighter()?12000:LAND_REACH)) return;
        boolean land = guide != null && guide.coast(x,z)>72;
        double h = land ? guide.lift(x,z) : 0;
        double relief = 0;
        if (!kind.fighter()) {
            if (!land && !road && !front) return;
            if (land) {
                int r = kind == DailyMissionKind.BASE_DESTROY ? 48 : 24;
                for (int i=0; i<5; i++) {
                    int u=x+(i==1?r:i==2?-r:0),v=z+(i==3?r:i==4?-r:0);
                    if (guide.coast(u,v)<16 || guide.water(u,v,water) && water[0]<8) return;
                    relief=Math.max(relief,Math.abs(h-guide.lift(u,v))+guide.slide(u,v)*.25);
                }
                if (relief>12) return;
            }
        }
        int owner=0;
        for (var region : campaign.regions) if (region.contains(x,z)) {
            owner = siege.territory.controls(region.id,region.id,new Vec3(x,0,z)) ? -1 : 1;
            break;
        }
        if (owner<0 && !front) return;
        double score = rank(kind,dist,front,road,owner>0,h,relief)
                + (land ? 2+guide.erosion(x,z) : 0) + random.nextDouble()*2;
        if (score<=bestScore || !allowed(x,z)) return;
        int y = kind.fighter() ? 240 : (int)Math.round(level.getSeaLevel()+12+h);
        if (!kind.fighter()) {
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if (chunk!=null) {
                if (!CampaignTerrain.dry(level,x,z)) return;
                y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
            }
        }
        bestScore=score;
        best=new Vec3(x+.5,y,z+.5);
    }

    static double rank(DailyMissionKind kind, double dist, boolean front, boolean road,
                       boolean enemy, double h, double relief) {
        double bonus = switch (kind) {
            case CAS_FRONTLINE -> front ? 100 : 0;
            case CAP, INTERCEPT -> front ? 22 : 0;
            case HVT_CONVOY -> road ? 80 : 0;
            case SEAD -> Math.min(36,h)*.6;
            case BASE_DESTROY -> -3*relief;
            default -> 0;
        };
        return bonus + (enemy ? 16 : 0) - dist/1100 - relief;
    }

    private boolean allowed(int x, int z) {
        return level.getWorldBorder().isWithinBounds(x,z) && free.test(x,z)
                && !CampaignTerrain.protectedArea(level,x,z)
                && (kind.fighter() || !NodeSites.reserved(campaign,x,z));
    }

    /** Worlds without guide data use at most the remaining campaign column budget. */
    private void fallback() {
        for (int i=0; i<12 && CampaignTerrain.probeBudget(level.getGameTime()); i++) {
            double a=random.nextDouble()*Math.PI*2, r=3300+random.nextDouble()*4000;
            int x=(int)Math.floor(origin.x+r*Math.cos(a)), z=(int)Math.floor(origin.z+r*Math.sin(a));
            if (!allowed(x,z)) continue;
            int[] height=CampaignTerrain.genColumn(level,x,z);
            if (height[0]<height[1] || height[0]<=level.getMinBuildHeight()) continue;
            best=new Vec3(x+.5,height[0],z+.5);
            return;
        }
    }
}
