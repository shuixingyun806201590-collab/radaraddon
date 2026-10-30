import com.yourname.radaraddon.campaign.road.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * RD-2 full-size control zone, procedural (no height arrays: a zone is ~16 km across): continents with sea inlets, rolling hills,
 * mountain ridges and rivers, the real campaign geometry (12-gon radius 6200–7800 around (±10000, ±10000), nodes 1800–4000 from
 * the centre and ≥2200 apart, the gate on the border nearest spawn pulled 48 in, spawn exclusion 3000), and a probe-cost model:
 * every floor()/surface() call is one generator noise column, counted. Offline columns are microseconds; in game each one is a
 * NoiseBasedChunkGenerator column (≈ 2.5 ms measured), so the in-game worker time is modelled as columns × cost per column.
 */
public final class RoadZoneScene implements RoadTerrain {
    public static final int SEA = 63;
    public final String name;
    public final long seed;
    public final int zone;
    public final double cx, cz;
    public final RoadArea area;
    public final List<RoadVertex> vertices = new ArrayList<>();
    public final double[] px = new double[12], pz = new double[12];
    /** Generator noise columns asked for: column() is one (getBaseColumn), floor() and surface() one each (getBaseHeight, RD-1). */
    public long columns;
    /** Columns after which the scene throws {@link CapReached} (0 = none): stops a runaway plan in a mutation run. */
    public long columnCap;

    public static final class CapReached extends RuntimeException {
        CapReached(long n) { super("generator column cap " + n); }
    }
    private final double relief;

    public RoadZoneScene(String name, long seed, int zone, double relief) {
        this.name = name;
        this.seed = seed;
        this.zone = zone;
        this.relief = relief;
        cx = (zone % 2 == 0 ? -1 : 1) * 10000;
        cz = (zone < 2 ? -1 : 1) * 10000;
        Random r = new Random(seed);
        for (int i = 0; i < 12; i++) { double a = i * Math.PI / 6, rad = 6200 + r.nextDouble() * 1600; px[i] = cx + Math.cos(a) * rad; pz[i] = cz + Math.sin(a) * rad; }
        area = new RoadArea(px, pz, 96);
        area.circle(0, 0, 3000); // spawn exclusion (CampaignRuntime.initialize: Vec3(spawn, 3000))
    }

    /** Nodes as CampaignRuntime.pickSite places them (1800–4000 from the centre, ≥ minGap apart, dry land), then the gate. */
    public RoadZoneScene nodes(int count, double minGap) {
        Random r = new Random(seed * 31 + 7);
        int id = 0;
        for (int attempt = 0; attempt < 4000 && id < count; attempt++) {
            double a = r.nextDouble() * Math.PI * 2, rad = 1800 + r.nextDouble() * 2200, x = cx + Math.cos(a) * rad, z = cz + Math.sin(a) * rad;
            if (area.blocked(x, z) || floorAt(x, z) < SEA + 1) continue;
            boolean close = false;
            for (RoadVertex v : vertices) if (Math.hypot(v.x - x, v.z - z) < minGap) close = true;
            if (close) continue;
            vertices.add(new RoadVertex(id, (int) Math.floor(x), (int) Math.floor(z), id == count - 1 ? RoadVertex.DEPOT : RoadVertex.NODE));
            id++;
        }
        gate();
        return this;
    }

    public RoadZoneScene vertex(int id, double x, double z, int kind) {
        vertices.add(new RoadVertex(id, (int) Math.floor(x), (int) Math.floor(z), kind));
        return this;
    }

    /** CampaignRoads.vertices: polygon point nearest spawn (0,0), 48 blocks toward the centre. */
    public RoadZoneScene gate() {
        double best = Double.MAX_VALUE, gx = 0, gz = 0, mx = 0, mz = 0;
        for (int i = 0; i < 12; i++) { mx += px[i] / 12; mz += pz[i] / 12; }
        for (int i = 0, j = 11; i < 12; j = i++) {
            double ax = px[j], az = pz[j], bx = px[i], bz = pz[i], dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
            double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((0 - ax) * dx + (0 - az) * dz) / l2));
            double qx = ax + t * dx, qz = az + t * dz, dist = Math.hypot(qx, qz);
            if (dist < best) { best = dist; gx = qx; gz = qz; }
        }
        double in = Math.hypot(mx - gx, mz - gz);
        gx += (mx - gx) / in * 48; gz += (mz - gz) / in * 48;
        vertices.add(new RoadVertex(200 + zone, (int) Math.floor(gx), (int) Math.floor(gz), RoadVertex.GATE));
        return this;
    }

    // ---- terrain ----
    double floorAt(double x, double z) {
        double cont = RoadScene.fbm(seed, x, z, 4200, 4);               // continents: low → sea
        double hills = RoadScene.fbm(seed + 1, x, z, 520, 5) - 0.5;
        double ridge = 1 - Math.abs(RoadScene.fbm(seed + 2, x, z, 1600, 4) - 0.5) * 2; // ridged: 1 on the crest
        double mountain = Math.max(0, RoadScene.fbm(seed + 3, x, z, 3000, 3) - 0.55) * 2.2; // where mountains rise (0..1)
        double land = (cont - 0.42) * 260;                                // -110 .. +150 around the coast
        double h = SEA + Math.max(-24, Math.min(18, land)) + hills * 34 * relief + mountain * Math.pow(ridge, 3) * 120 * relief;
        double river = Math.abs(RoadScene.fbm(seed + 4, x, z, 1100, 3) - 0.5);
        if (river < 0.012 && h > SEA) h = SEA - 3;                        // river channel: ~20–40 blocks wide, 3 deep
        else if (river < 0.03 && h > SEA) h = SEA + 1 + (h - SEA - 1) * (river - 0.012) / 0.018; // banks
        return h;
    }

    private void spin() {
        if (++columns > columnCap && columnCap > 0) throw new CapReached(columnCap);
    }

    @Override public int floor(int x, int z) { spin(); return (int) Math.floor(floorAt(x, z)); }

    @Override public int surface(int x, int z) { spin(); return Math.max((int) Math.floor(floorAt(x, z)), SEA); }

    /** One generator column for both heights (CampaignRoadNoise: getBaseColumn). */
    @Override public int[] column(int x, int z) {
        spin();
        int f = (int) Math.floor(floorAt(x, z));
        return new int[]{f, Math.max(f, SEA)};
    }

    @Override public boolean blocked(int x, int z) { return area.blocked(x, z); }
}
