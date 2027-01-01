package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityAirport;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.DhGroundPlanMaterials;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.TrunkRoadGraph;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * One integrated-server reader per client world. Only used from the owning server thread.
 * No client classes here. Never retain a plan, height map, graph, level, saved data or NBT.
 * This is also the value format for ordinary remote tactical-map data.
 */
public final class DhGroundPlanLocal {
    private final boolean refined;
    public DhGroundPlanLocal() { this(false); }
    public DhGroundPlanLocal(boolean refined) { this.refined = refined; }

    public static final int SIZE = OperationGeometry.SIZE, GRID = 18;
    public static final int MAX_TOWNS = 64, MAX_ROADS = 256, MAX_POINTS = 128, MAX_HAMLETS = 128;
    public static final View EMPTY = new View(List.of(), List.of(), List.of());
    public record View(List<Town> towns, List<Road> roads, List<Hamlet> hamlets) {
        public View {
            towns = List.copyOf(towns);
            roads = List.copyOf(roads);
            hamlets = List.copyOf(hamlets);
        }
    }
    public record Cottage(int x, int z, int width, int depth, int height) {}
    public record Hamlet(int x, int z, int quarter, String type, long seed, int pieces,
                         boolean roadside, int entryX, int entryZ) {
        // RoadsideSurvey stores the midpoint of an odd length lane, with an orthogonal entry.
        public int laneLength() {
            int dx = Math.abs(x-entryX), dz = Math.abs(z-entryZ);
            return roadside && (dx == 0 ^ dz == 0) ? 2*(dx+dz) + 1 : 0;
        }
        /** Deterministic civilian RoadsideSurvey lane in world coordinates. Orchard plots have no roof. */
        public List<Cottage> lane() {
            int dx = Integer.signum(x-entryX), dz = Integer.signum(z-entryZ);
            if (!roadside || Math.abs(dx)+Math.abs(dz) != 1) return List.of();
            List<Cottage> result = new ArrayList<>();
            for (var p : new RoadsidePlan(seed).plots) {
                if (p.use() == RoadsidePlan.ORCHARD || result.size() >= pieces) continue;
                int side = p.side()*(4+p.depth()/2);
                int w = 2*p.width()+1;
                result.add(new Cottage(entryX+dx*p.along()-dz*side, entryZ+dz*p.along()+dx*side,
                        dx == 0 ? p.depth():w, dx == 0 ? w:p.depth(), 4*p.floors()+4));
            }
            return result;
        }
    }
    /** First point on centre line. (vx,vz) points towards the terminal. */
    public record Runway(int x, int z, int y, int dx, int dz, int length, int vx, int vz) {}

    public static final class Town {
        public final int x, z, extent;
        public final Runway runway;
        private final byte[] pixels;
        private final short[] levels, profiles;
        private final boolean measured, provisional;

        private Town(int x, int z, int extent, byte[] tile, Runway runway, CityHeights h, CityPlan plan) {
            this.x = x;
            this.z = z;
            this.extent = extent;
            this.runway = runway;
            provisional = tile == null;
            pixels = provisional ? new byte[SIZE * SIZE] : tile.clone();
            levels = h != null || provisional && plan != null ? new short[GRID * GRID] : null;
            if (levels != null && h == null) Arrays.fill(levels,Short.MIN_VALUE);
            if (h != null) {
                for (int row = 0; row < GRID; row++) for (int col = 0; col < GRID; col++) {
                    int wx = x - extent + (2 * col + 1) * extent / GRID;
                    int wz = z - extent + (2 * row + 1) * extent / GRID;
                    int y = Math.max(h.ground(wx, wz), h.water(wx, wz));
                    levels[row * GRID + col] = y < -1000 || y > 2000 ? Short.MIN_VALUE : (short) (y + 1);
                }
            }
            measured = plan != null;
            profiles = !measured ? null : new short[GRID * GRID];
            if (measured) {
                // Sample the approved CityDistricts frontages, never construct a district from scratch.
                int n = plan.houses.size(), count = Math.min(n, 128);
                for (int i = 0; i < count; i++) {
                    var house = plan.houses.get(i * n / count);
                    if (provisional) {
                        // Only mark a sampled approved footprint. The full chart builder visits every
                        // block of every house, which must never be triggered by FarMesh.
                        int[] rect = house.rect;
                        int u = ((rect[0]+rect[2])/2 - x + extent) * SIZE / (extent * 2);
                        int v = ((rect[1]+rect[3])/2 - z + extent) * SIZE / (extent * 2);
                        if (u >= 0 && u < SIZE && v >= 0 && v < SIZE) pixels[v * SIZE + u] = 4;
                    }
                    int anchorX = provisional ? (house.rect[0]+house.rect[2])/2 : house.doorX;
                    int anchorZ = provisional ? (house.rect[1]+house.rect[3])/2 : house.doorZ;
                    int col = (anchorX - x + extent) * GRID / (extent * 2);
                    int row = (anchorZ - z + extent) * GRID / (extent * 2);
                    if (col < 0 || row < 0 || col >= GRID || row >= GRID) continue;
                    int p = row * GRID + col;
                    if ((profiles[p] & 255) >= house.height) continue;
                    profiles[p] = DhGroundPlanMaterials.sample(plan, house);
                    if (levels != null) levels[p] = (short) house.floor;
                }
            }
        }
        public static Town remote(int x, int z, int extent, byte[] tile) {
            return new Town(x, z, extent, tile, null, null, null);
        }
        public int pixel(int col, int row) { return pixels[row * SIZE + col]; }
        public int profile(int col, int row) {
            return profiles == null ? 0 : profiles[(row * GRID / SIZE) * GRID + col * GRID / SIZE];
        }
        public int elevation(int col, int row) {
            if (levels == null) return Integer.MIN_VALUE;
            short y = levels[(row * GRID / SIZE) * GRID + col * GRID / SIZE];
            return y == Short.MIN_VALUE ? Integer.MIN_VALUE : y;
        }
        public boolean matches(int cx, int cz, int r, byte[] tile) {
            return x == cx && z == cz && extent == r
                    && (provisional ? tile == null : Arrays.equals(pixels,tile));
        }
    }

    /** At most 128 sampled centre-line points per edge; gap flags apply to the preceding span. */
    public static final class Road {
        private static final RoadParams PARAMS = new RoadParams();
        private static final int PAVED = 4, LAMP = 8;
        private final int[] points;
        private Road(int n) { points = new int[n * 4]; }
        public static Road remote(int[] xz) { return remote(xz, false); }
        public static Road remote(int[] xz, boolean refined) {
            Road r = new Road(xz.length / 2);
            for (int i = 0; i < r.size(); i++) {
                r.points[4*i] = xz[2*i];
                r.points[4*i+1] = xz[2*i+1];
                r.points[4*i+2] = Integer.MIN_VALUE;
            }
            if (refined && r.size() > 1)
                r.dress(r.x(0) == r.x(r.size()-1) && r.z(0) == r.z(r.size()-1));
            return r;
        }
        private static Road local(RoadEdge e, boolean refined) {
            int n = e.points();
            if (n < 2 || n > 8192 || e.pz.length != n) return null;
            int count = Math.min(MAX_POINTS,n);
            Road r = new Road(count);
            for (int i = 0, a = 0; i < count; i++) {
                int b = i * (n - 1) / (count - 1);
                int flags = 0;
                for (int k = a; k <= b && k < e.kind.length; k++) {
                    if (e.kind[k] == RoadKind.GAP) flags |= 2;
                    if (RoadKind.elevated(e.kind[k])) flags |= 1;
                }
                if (refined && b < e.kind.length && e.kind[a] == RoadKind.APRON && e.kind[b] == RoadKind.APRON)
                    flags |= 2;
                r.points[4*i] = e.px[b];
                r.points[4*i+1] = e.pz[b];
                r.points[4*i+2] = b < e.py.length ? e.py[b] : Integer.MIN_VALUE;
                r.points[4*i+3] = flags;
                a = b;
            }
            if (refined) r.dress(e.a == e.b);
            return r;
        }

        /** Approximate RoadSection.pave / RoadDressing.node in metres along the bounded centreline.
         * Ring roads and town approaches are paved. Retain at most one in eight lamp stations.
         * Never call CampaignRoadStyle.style: it would query live biome data on distant roads. */
        private void dress(boolean ring) {
            int first = 1, last = size()-1;
            while (first <= last && gap(first)) first++;
            while (last >= first && gap(last)) last--;
            double length = 0;
            for (int i = first; i <= last; i++) length += span(i);
            double walked = 0, nextLamp = 0;
            for (int i = first; i <= last; i++) {
                double segment = span(i), middle = walked + segment * 0.5;
                double d = ring ? 0 : Math.min(middle, length-middle);
                if (d <= PARAMS.townReach) points[4*i+3] |= PAVED;
                if (!gap(i) && middle >= nextLamp && (bridge(i) || d <= PARAMS.lampReach)) {
                    points[4*i+3] |= LAMP;
                    nextLamp = middle + 8*PARAMS.lampSpacing;
                }
                walked += segment;
            }
        }
        private double span(int i) {
            double dx = x(i)-x(i-1), dz = z(i)-z(i-1);
            return Math.sqrt(dx*dx+dz*dz);
        }
        public boolean paved(int i) { return (points[i*4+3] & PAVED) != 0; }
        public boolean lamp(int i) { return (points[i*4+3] & LAMP) != 0; }
        public int size() { return points.length / 4; }
        public int x(int i) { return points[i*4]; }
        public int z(int i) { return points[i*4+1]; }
        public int y(int i) { return points[i*4+2]; }
        public boolean gap(int i) { return (points[i*4+3] & 2) != 0; }
        public boolean bridge(int i) { return (points[i*4+3] & 1) != 0; }
        public boolean matches(Road other) { return Arrays.equals(points, other.points); }
    }

    private final Town[] towns = new Town[MAX_TOWNS];
    private final List<Road> roads = new ArrayList<>();
    private int slot, zone, edge;
    private View previous = EMPTY;

    /** A soft time slice plus hard count limits. A null result means continue on a later tick. */
    public View step(ServerLevel level) {
        if (level == null || !level.getServer().isSameThread() || level.dimension() != Level.OVERWORLD
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return EMPTY;
        long deadline = System.nanoTime() + 800_000L;
        // Unlike Campaign*Data.get(), DimensionDataStorage.get() never creates missing SavedData.
        var storage = level.getDataStorage();
        var state = storage.get(CampaignSavedData::load, "radaraddon_campaign");
        if (state == null || !state.enabled || !state.initialized || state.clock < 80) {
            slot = zone = edge = 0;
            roads.clear();
            Arrays.fill(towns, null);
            return previous = EMPTY;
        }
        if (slot < MAX_TOWNS) {
            var cd = storage.get(CampaignCityData::load, "radaraddon_campaign_cities");
            for (int k = 0; k < 6 && slot < MAX_TOWNS; k++) {
                int i = slot++;
                towns[i] = cd == null ? null : town(cd, state, i, towns[i]);
                if (System.nanoTime() >= deadline) return null;
            }
            if (slot < MAX_TOWNS) return null;
        }
        if (zone < CampaignRoadData.ZONES) {
            var rd = storage.get(CampaignRoadData::load, "radaraddon_campaign_roads");
            int examined = 0;
            while (zone < CampaignRoadData.ZONES && roads.size() < MAX_ROADS) {
                var graph = rd == null ? null : rd.graphs[zone];
                if (graph == null || edge >= graph.edges.size() || edge >= MAX_ROADS) {
                    zone++; edge = 0;
                    continue;
                }
                var e = graph.edges.get(edge++);
                Road r = e.id < TrunkRoadGraph.NATIVE && e.usable() && e.state != RoadEdge.FERRY ? Road.local(e,refined) : null;
                if (r != null) {
                    int i = roads.size();
                    roads.add(i < previous.roads.size() && previous.roads.get(i).matches(r) ? previous.roads.get(i) : r);
                }
                if (++examined >= 12 || System.nanoTime() >= deadline) return null;
            }
            zone = CampaignRoadData.ZONES;
            if (System.nanoTime() >= deadline) return null;
        }
        var villages = storage.get(t -> CampaignVillageData.load(level, t), "radaraddon_campaign_villages");
        List<Hamlet> hamlets = new ArrayList<>();
        if (villages != null) {
            int seen = 0;
            for (var v : villages.sites.values()) {
                if (++seen > 512 || hamlets.size() == MAX_HAMLETS) break;
                if (v.clusterChosen && v.layoutRevision >= 3 && v.slot > 0 && !v.owned.isEmpty()) {
                    boolean lane = v.node == RoadsideSettlements.NODE && "roadside-v1".equals(v.combinationKey);
                    var origin = net.minecraft.core.BlockPos.of(v.anchor);
                    hamlets.add(new Hamlet(v.clusterX, v.clusterZ, v.clusterQuarter, v.type, v.layoutSeed, v.slot,
                            lane, origin.getX(), origin.getZ()));
                }
            }
        }
        List<Town> cities = new ArrayList<>();
        for (var t : towns) if (t != null) cities.add(t);
        if (!previous.towns.equals(cities) || !previous.roads.equals(roads) || !previous.hamlets.equals(hamlets))
            previous = new View(cities, roads, hamlets);
        slot = zone = edge = 0;
        roads.clear();
        return previous;
    }

    private Town town(CampaignCityData cd, CampaignSavedData state, int i, Town cached) {
        if (!cd.vertex(i) || cd.state[i] == CampaignCityData.SITED || CampaignCityBuild.undoing(i)) return null;
        var chart = cd.charts[i];
        if (chart == null && !refined) return null;
        int x = cd.x[i], z = cd.z[i], extent = cd.radius[i] + 48;
        if (extent < 48 || extent > 4096) return null;
        byte[] pixels = chart == null ? null : chart.getByteArray("tile");
        if (chart != null && (chart.getInt("extent") != extent || pixels.length != SIZE * SIZE)) return null;
        var p = CampaignCityBuild.planOf(i);
        if (p != null && (p.cx != x || p.cz != z || p.radius != cd.radius[i])) p = null;
        Runway runway = null;
        CityAirport a = p == null ? null : p.airport;
        var b = state.air.bases.get(i);
        if (a != null) {
            runway = new Runway(a.x(a.first, 23), a.z(a.first, 23), a.floor, a.ux, a.uz, a.length(), a.vx, a.vz);
        } else if (b != null && b.seed == cd.seed[i]) {
            int sign = (x - b.x) * (-b.dz) + (z - b.z) * b.dx >= 0 ? 1 : -1;
            runway = new Runway(b.x, b.z, b.y, b.dx, b.dz, b.length, -b.dz * sign, b.dx * sign);
        }
        // No chart yet: an approved active plan or a verified saved runway may stand alone.
        // Site coordinates and radius by themselves never authorize a generic town.
        if (pixels == null && runway == null && (p == null || p.houses.isEmpty())) return null;
        if (cached != null && cached.matches(x, z, extent, pixels) && (p == null || cached.measured)
                && Objects.equals(cached.runway, runway)) return cached;
        return new Town(x, z, extent, pixels, runway, cd.heights[i], p);
    }
}
