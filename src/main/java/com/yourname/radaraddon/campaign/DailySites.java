package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.company.DailyMissionKind;
import com.yourname.radaraddon.company.MissionEntityRecord;
import com.yourname.radaraddon.company.MissionEntityState;
import com.yourname.radaraddon.company.MissionSpawnLedger;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Random;
import java.util.function.BiPredicate;

/** Board-time terrain hints and bounded horizontal candidates. Actual placement still surveys loaded blocks. */
public final class DailySites {
    private static final int LAND_REACH = 30000;
    public static final int WORK_RADIUS = 64, SITE_SAMPLES = 129;
    private static final int MARGIN = 2;
    // Centre, cardinals, corners, then the four interior equipment quadrants.
    private static final int[] PROBE_X = {0, 2,-2, 0, 0, 2, 2,-2,-2, 1, 1,-1,-1};
    private static final int[] PROBE_Z = {0, 0, 0, 2,-2, 2,-2, 2,-2, 1,-1, 1,-1};

    // Only a pending record at an old default anchor may borrow the new search centre.
    // Its saved target, UUID, installed location and any existing rollback journal are left intact.
    private record Anchor(int x, int z, int oldX, int oldZ) {}
    private static final Anchor LEFT_TRENCH = new Anchor(-23,-3,-17,0);
    private static final Anchor RIGHT_TRENCH = new Anchor(23,-3,17,0);
    private static final Map<String,Anchor> ANCHORS = Map.of(
            "ASSEMBLY",        new Anchor( 34, 41,  20, 25),
            "BASE_STORE",      new Anchor(-33, 24, -23, 16),
            "BASE_RADAR",      new Anchor( 24,-30,   0,-18),
            "BASE_FUEL",       new Anchor( 33, 24,  23, 16),
            "BASE_FLAK",       new Anchor(-24,-30, -30,-22),
            "PAC_RADAR",       new Anchor( 15, -4,   0,  0),
            "PAC_LAUNCHER",    new Anchor(-36,-37, -26,-18),
            "PAC_INTERCEPTOR", new Anchor( 35,-37,  26,-18),
            "PAC_COMMAND",     new Anchor(-31, 28, -24, 18),
            "PAC_FLAK",        new Anchor( 32, 35,  24, 18));

    public static void addFixed(MissionSpawnLedger b, String role) {
        Anchor a = ANCHORS.get(role);
        if (a == null) throw new IllegalArgumentException("Unplanned daily work " + role);
        b.add(role,a.x,0,a.z);
    }

    private static Anchor legacy(MissionSpawnLedger b, MissionEntityRecord r) {
        Anchor a = r.role.equals("CAS_TRENCH")
                ? (r.targetPos.x < b.x ? LEFT_TRENCH : RIGHT_TRENCH) : ANCHORS.get(r.role);
        return a != null && r.state == MissionEntityState.PENDING && r.pos.equals(r.targetPos)
                && r.targetPos.x == b.x + a.oldX && r.targetPos.z == b.z + a.oldZ
                && !journal(r) ? a : null;
    }

    private static boolean journal(MissionEntityRecord r) {
        return r.memory.contains("placed",Tag.TAG_LIST)
                && !r.memory.getList("placed",Tag.TAG_COMPOUND).isEmpty();
    }

    private static int halfX(String role) {
        return role.equals("CAS_TRENCH") ? 16 : DailyWorksDesign.radius(role);
    }

    private static int halfZ(String role) {
        return role.equals("CAS_TRENCH") ? 14 : DailyWorksDesign.radiusZ(role);
    }

    /** Includes each work's survey margin. A future neighbour keeps its slot while the first one is seated. */
    public static boolean fits(MissionSpawnLedger b, MissionEntityRecord r, int x, int z) {
        int rx = halfX(r.role), rz = halfZ(r.role);
        if (rx <= 0 || rz <= 0 || Math.abs((long)x-b.x) + rx + MARGIN > WORK_RADIUS
                || Math.abs((long)z-b.z) + rz + MARGIN > WORK_RADIUS) return false;
        for (var other : b.records) {
            if (other == r) continue;
            if (other.mobile()) {
                // Keep the heavy lead's entire square free. Escorts use a smaller footprint.
                if (r.role.equals("ASSEMBLY") && other.role.startsWith("HVT_")
                        && Math.abs(other.targetPos.x-x) <= rx + HeavySite.RADIUS
                        && Math.abs(other.targetPos.z-z) <= rz + HeavySite.RADIUS) return false;
                continue;
            }
            Anchor a = legacy(b,other);
            double ox = a == null ? other.pos.x : b.x + a.x;
            double oz = a == null ? other.pos.z : b.z + a.z;
            // Original small installations used a six-block footing and an eight-block survey.
            // A partly completed legacy compound must still have room for its remaining works.
            boolean small = ANCHORS.containsKey(other.role) && !other.memory.contains("workPalette") && journal(other);
            if (Math.abs(ox-x) <= rx + (small ? 8 : halfX(other.role)) + 2*MARGIN
                    && Math.abs(oz-z) <= rz + (small ? 8 : halfZ(other.role)) + 2*MARGIN) return false;
        }
        return true;
    }

    /** Horizontal only. The caller supplies the bounded sample cursor and checks real terrain separately. */
    public static BlockPos candidate(MissionSpawnLedger b, MissionEntityRecord r, int sample) {
        if (sample < 0 || sample >= SITE_SAMPLES || r.mobile() || r.state != MissionEntityState.PENDING) return null;
        Anchor a = legacy(b,r);
        int x = a == null ? (int)Math.floor(r.targetPos.x) : b.x+a.x;
        int z = a == null ? (int)Math.floor(r.targetPos.z) : b.z+a.z;
        if (r.role.equals("ASSEMBLY")) {
            // At z=41 the workshop clears both the central heavy vehicle and the ticket edge.
            // A spiral wastes almost all samples outside this one-row corridor.
            if (sample > 33) return null;
            if (sample > 0) x += sample == 1 ? 1 : 1-sample;
        } else {
            double radius = Math.sqrt(sample * 8.0), angle = sample * 2.39996323;
            x += (int)Math.round(Math.cos(angle)*radius);
            z += (int)Math.round(Math.sin(angle)*radius);
        }
        return fits(b,r,x,z) ? new BlockPos(x,0,z) : null;
    }

    private final ServerLevel level;
    private final Vec3 origin;
    private final DailyMissionKind kind;
    private final int radius;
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
        radius = surveyRadius(kind);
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
        // A one-column fallback must not override the guide's rejection of a complete compound.
        if (best == null && guide == null) fallback();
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

    static int surveyRadius(DailyMissionKind kind) {
        return switch (kind) {
            case BASE_DESTROY, SEAD, CAS_FRONTLINE, HVT_CONVOY -> WORK_RADIUS;
            default -> 0;
        };
    }

    private void candidate(double px, double pz, boolean front, boolean road) {
        int x=(int)Math.floor(px), z=(int)Math.floor(pz);
        double dist = Math.hypot(origin.x-x, origin.z-z);
        if (dist<(kind.fighter()?2250:front?240:1600) || dist>(kind.fighter()?12000:LAND_REACH)) return;
        boolean land = guide != null && guide.coast(x,z)>72;
        double h = land ? guide.lift(x,z) : 0;
        double relief = 0;
        if (!kind.fighter()) {
            // Roads and front lines are hints too. Neither permits seating a large work offshore.
            if (!land && (guide != null || (!road && !front))) return;
            if (land) {
                int step = radius/2;
                for (int i=0; i<PROBE_X.length; i++) {
                    int u=x+PROBE_X[i]*step, v=z+PROBE_Z[i]*step;
                    if (guide.coast(u,v)<16 || guide.water(u,v,water) && water[0]<8) return;
                    relief=Math.max(relief,Math.abs(h-guide.lift(u,v))+guide.slide(u,v)*.25);
                    if (relief>12) return;
                }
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
            if (chunk!=null) y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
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
        var border = level.getWorldBorder();
        if (!border.isWithinBounds(x-radius,z-radius) || !border.isWithinBounds(x+radius,z+radius)
                || !free.test(x,z)) return false;
        for (int i=0; i<(radius == 0 ? 1 : PROBE_X.length); i++) {
            int u=x+PROBE_X[i]*(radius/2), v=z+PROBE_Z[i]*(radius/2);
            if (CampaignTerrain.protectedArea(level,u,v) || !kind.fighter() && NodeSites.reserved(campaign,u,v))
                return false;
            if (radius == 0) continue;
            // Never ask a generator or a chunk future to fill missing perimeter samples.
            var c = level.getChunkSource().getChunkNow(u>>4,v>>4);
            if (c!=null && c.getHeight(Heightmap.Types.OCEAN_FLOOR,u&15,v&15)
                    < c.getHeight(Heightmap.Types.MOTION_BLOCKING,u&15,v&15)) return false;
        }
        return true;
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
