package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadCenterline;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadParams;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Read-only road queries for the ground AI (PL-007 §6, GV-2 terrain / GV-5 campaign movement). Server thread only; O(1) per
 * column, no chunk access. "Built" means the builder finished that section (the pavement is really there); "planned" includes
 * sections not laid yet (chunks never loaded). Centerline y is the first free block above the pavement.
 */
public final class CampaignRoadQuery {
    public static final int NONE = 0, ROAD = 1, BRIDGE = 2;

    private CampaignRoadQuery() {}

    private static boolean live(ServerLevel l) {
        return l != null && l.dimension() == Level.OVERWORLD && CampaignProtection.active(l);
    }

    /** NONE / ROAD / BRIDGE for a built column (GV-2 cellClass hint: ROAD = preferred, BRIDGE = preferred, no leaving sideways). */
    public static int builtClass(ServerLevel l, int x, int z) {
        if (!live(l)) return NONE;
        var road=CampaignTrunkRoads.net().nearest(x,z,6,false);
        if(road!=null && road.distance2(x,z)<(road.half()+.5)*(road.half()+.5))
            return road.span()==null?ROAD:BRIDGE;
        for (int zone = 0; zone < CampaignRoads.ZONES; zone++) {
            CampaignRoadBuilder b = CampaignRoads.builder(zone);
            if (b.bridges.test(x, z)) return BRIDGE;
            if (b.built.test(x, z)) return ROAD;
        }
        return NONE;
    }

    /**
     * GV-16: for a built road column, the centerline y of the nearest built sample within the road's half width ("the first free block
     * above the pavement"), else {@link com.yourname.radaraddon.campaign.road.RoadDeck#NONE}. The ground AI's nav terrain uses it where the
     * heightmap does not show the road (RD-3 tunnels: the top is the hill over the bore). O(samples in the nearby chunks).
     */
    public static int deckY(ServerLevel l, int x, int z) {
        return deckY(l, x, z, CampaignRoads.PARAMS.halfWidth + 0.5);
    }

    /**
     * GV-20: the road's hard width — pavement and shoulders, the whole bore of a tunnel, the whole deck of a bridge (lateral ≤ half width
     * + shoulders, + 0.5 for the column) — the radius {@link #deckY(ServerLevel, int, int, double)} looks within for the ground AI.
     */
    public static double hardRadius() {
        return CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders() + 0.5;
    }

    /** {@link #deckY(ServerLevel, int, int)} within {@code radius} blocks of the column (GV-20: {@link #hardRadius}). */
    public static int deckY(ServerLevel l, int x, int z, double radius) {
        if (!live(l)) return com.yourname.radaraddon.campaign.road.RoadDeck.NONE;
        var road=CampaignTrunkRoads.net().nearest(x,z,(int)Math.ceil(radius),false);
        if(road!=null && road.distance2(x,z)<=radius*radius) return road.height(x,z)+1;
        for (int zone = 0; zone < CampaignRoads.ZONES; zone++) {
            int y = CampaignRoads.builder(zone).deck.y(x, z, radius);
            if (y != com.yourname.radaraddon.campaign.road.RoadDeck.NONE) return y;
        }
        return com.yourname.radaraddon.campaign.road.RoadDeck.NONE;
    }

    public static boolean isRoad(ServerLevel l, int x, int z) {
        return builtClass(l, x, z) != NONE;
    }

    /** Planned-or-built pavement (GV-5 virtual movement far from players follows planned roads too). */
    public static boolean isPlanned(ServerLevel l, int x, int z) {
        if (!live(l)) return false;
        CampaignRoadData rd = CampaignRoadData.get(l);
        boolean nativeRoads=CampaignTrunkRoads.active();
        if (nativeRoads && CampaignTrunkRoads.net().nearest(x,z,5,false)!=null) return true;
        for (RoadGraph g : rd.graphs) if (g != null && (!nativeRoads || g.blockMaskReady(CampaignRoads.PARAMS))
                && g.blockMask(CampaignRoads.PARAMS).test(x, z)) return true;
        return false;
    }

    /** Optional far scenery must not trigger blockMask's first full graph scan. */
    static boolean planningReady(ServerLevel l) {
        if (!live(l)) return false;
        for (RoadGraph graph : CampaignRoadData.get(l).graphs)
            if (graph != null && !graph.blockMaskReady(CampaignRoads.PARAMS)) return false;
        return true;
    }

    /** The zone's graph (vertices = campaign node ids, 1000+site, 200+zone gate; edges with coarse waypoints). Do not modify. */
    public static RoadGraph graph(ServerLevel l, int zone) {
        if (!live(l) || zone < 0 || zone >= CampaignRoads.ZONES) return null;
        return CampaignRoadData.get(l).graphs[zone];
    }

    /** 1-block centerline of an edge (x, z, y, kind, heading), deterministic from the saved waypoints. */
    public static RoadLine centerline(RoadEdge e) {
        return RoadCenterline.build(e, CampaignRoads.PARAMS);
    }

    public static RoadParams params() {
        return CampaignRoads.PARAMS.copy();
    }

    /**
     * Nearest centerline sample within {@code maxDist} blocks: {x, y, z, edgeId, sampleIndex, zone} or null. Linear in road
     * length (a zone network is ~15 k samples); meant for occasional calls (GV-5 virtual unit joining the road), not per tick per vehicle.
     */
    public static int[] nearest(ServerLevel l, double x, double z, double maxDist) {
        if (!live(l)) return null;
        CampaignRoadData rd = CampaignRoadData.get(l);
        double best = maxDist * maxDist;
        int[] out = null;
        for (int zone = 0; zone < CampaignRoads.ZONES; zone++) {
            RoadGraph g = rd.graphs[zone];
            if (g == null) continue;
            for (RoadEdge e : g.edges) {
                if (!e.usable()) continue;
                boolean near = false;
                for (int i = 0; i < e.px.length && !near; i += 4) near = Math.abs(e.px[i] - x) < maxDist + 40 && Math.abs(e.pz[i] - z) < maxDist + 40;
                if (!near) continue;
                RoadLine line = CampaignRoads.builder(zone).line(e);
                for (int i = 0; i < line.n; i++) {
                    double dx = line.x[i] - x, dz = line.z[i] - z, d2 = dx * dx + dz * dz;
                    if (d2 < best) { best = d2; out = new int[]{line.x[i], line.y[i], line.z[i], e.id, i, zone}; }
                }
            }
        }
        return out;
    }
}
