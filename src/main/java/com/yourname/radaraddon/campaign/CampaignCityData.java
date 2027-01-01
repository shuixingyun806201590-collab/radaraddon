package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * CITY-2/3: the campaign's cities, in their own SavedData file {@code radaraddon_campaign_cities} (no other save file changes).
 * Keys per city {@code zone<i>}: x, z, radius, seed, state; from CITY-3 also the road entry (ex, ey, ez), the ground snapshot the
 * city was planned on (hx0, hz0, hsize, hsea, hground, hwater), the columns the virtual run found blocked, and the chunks already
 * built. A sited city stays where it is, and once building began its plan never changes (RD-4).
 * <p>CITY-31 (user 11-05 "开始做自动刷出了"): up to PER_ZONE cities a zone, in SLOTS places; place i lies in zone {@code i % ZONES}, so
 * an older file's {@code zone0..3} (one city a zone) are places 0..3 as they were; the places beyond are keys {@code zone4..} (added).
 * Key {@code own} (added; an older file reads 0): the city made its own way in, no road was fixed to it when it was begun.
 */
public final class CampaignCityData extends SavedData {
    static final int ZONES = CampaignRoadData.ZONES;
    /** CITY-31: the most cities a zone holds (the config's towns_per_zone may ask fewer), and the places for them all. */
    static final int PER_ZONE = 16, SLOTS = ZONES * PER_ZONE;
    /** none → sited → building (planned on its snapshot, virtual run done) → built; undone after /campaign cities undo. */
    static final int NONE = 0, SITED = 1, BUILDING = 3, BUILT = 4, UNDONE = 5;
    static final String[] STATES = {"无", "已选址", "", "施工中", "已建成", "已拆除"};
    final int[] x = new int[SLOTS], z = new int[SLOTS], radius = new int[SLOTS], state = new int[SLOTS];
    final long[] seed = new long[SLOTS];
    final int[] ex = new int[SLOTS], ey = new int[SLOTS], ez = new int[SLOTS];
    /** CITY-31: the city's way in is its own (key own), not a road's end. */
    final boolean[] own = new boolean[SLOTS];
    // Optional 144x144 tactical raster, published only after accepting the plan.
    // Old saves rebuild it on demand. No full blueprint or world references retained.
    final CompoundTag[] charts=new CompoundTag[SLOTS];
    final CityHeights[] heights = new CityHeights[SLOTS];
    @SuppressWarnings("unchecked")
    // Separate from committed heights. A partial survey must never be used as a plan.
    final CityHeights[] capture = new CityHeights[SLOTS];
    final int[] captureAt = new int[SLOTS];
    final int[] shapeCursor = new int[SLOTS], shapeTotal = new int[SLOTS];
    final java.util.Set<Long>[] doneChunks = new java.util.Set[SLOTS];
    /** CITY-4 economy review M1 (key {@code fixtures}, added; an older file reads empty): the positions of the city's Create / CBC
     *  blocks, locked while the city is building or built (not mined, used, pushed or blown up), freed by undo. */
    // Coarse location -> possible owner bits. Collisions and retired entries can only cause
    // extra exact checks. The 64 KiB filter is rebuilt from the existing NBT on load.
    private final long[] fixtureOwners = new long[8192];
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet[] fixtures = new it.unimi.dsi.fastutil.longs.LongOpenHashSet[SLOTS];
    /** The planner version a city began building with (key {@code planner}, added; an older file reads the current version). */
    final int[] planner = new int[SLOTS];
    /** RD-5 (key {@code rejected<zone>}, added; an older file reads none): sites whose plan came out empty, x,z pairs; siting avoids them. */
    final int[][] rejected = new int[ZONES][0];
    /**
     * PL-016 S4a (keys {@code guns}, {@code gunState}, {@code gunSites}, added; an older file reads none): the town's air-defence guns,
     * {@link #GUN_INTS} a gun - muzzle x, y, z, kind (0 a heavy gun, 1 an autocannon), id, site, on (1 fires, 0 an ornament) - and how
     * they are known: {@link #GUNS_UNKNOWN} not yet (a town built before S4a), {@link #GUNS_PLANNED} from its plan (built as its
     * chunks are), {@link #GUNS_FOUND} found in what its builder wrote, {@link #GUNS_RETRO} put round it afterwards and being built
     * (their sites in gunSites, 6 a site: kind, x, z, level, toward x ×1000, toward z ×1000), {@link #GUNS_RETRO_BUILT} built.
     */
    final int[][] guns = new int[SLOTS][0], gunSites = new int[SLOTS][0];
    final int[] gunState = new int[SLOTS];
    static final int GUN_INTS = 7, GUNS_UNKNOWN = 0, GUNS_PLANNED = 1, GUNS_FOUND = 2, GUNS_RETRO = 3, GUNS_RETRO_BUILT = 4;

    public CampaignCityData() {
        for (int i = 0; i < SLOTS; i++) { doneChunks[i] = new java.util.HashSet<>(); fixtures[i] = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(); planner[i] = CityPlanner.VERSION; }
    }

    public static CampaignCityData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignCityData::load, CampaignCityData::new, "radaraddon_campaign_cities");
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", 1);
        for (int i = 0; i < ZONES; i++) if (rejected[i].length > 0) t.putIntArray("rejected" + i, rejected[i]);
        for (int i = 0; i < SLOTS; i++) {
            if (state[i] == NONE) continue;
            CompoundTag c = new CompoundTag();
            c.putInt("x", x[i]); c.putInt("z", z[i]); c.putInt("radius", radius[i]); c.putLong("seed", seed[i]); c.putInt("state", state[i]);
            c.putInt("ex", ex[i]); c.putInt("ey", ey[i]); c.putInt("ez", ez[i]);
            c.putInt("planner", planner[i]);
            if (state[i] == BUILDING && shapeTotal[i] > 0) {
                c.putInt("shapeCursor", shapeCursor[i]);
                c.putInt("shapeTotal", shapeTotal[i]);
            }
            if(charts[i]!=null && (state[i]==BUILDING || state[i]==BUILT)){
                c.put("chart",charts[i].copy());
                c.putLong("chartSite",OperationAtlas.site(this,i));
                c.putInt("chartPlanner",planner[i]);
            }
            if (own[i]) c.putInt("own", 1);
            if (state[i] == SITED && captureAt[i] > 0 && capture[i] != null) {
                CityHeights survey = capture[i];
                c.putInt("surveyAt",captureAt[i]);
                c.putInt("surveySea",survey.sea);
                c.putInt("surveyVersion",CityPlanner.VERSION);
                c.putIntArray("surveyGround",survey.ground);
                c.putIntArray("surveyWater",survey.water);
                c.putLongArray("surveyBlocked",survey.blockedArray());
            }
            CityHeights h = heights[i];
            if (h != null) {
                c.putInt("hx0", h.x0); c.putInt("hz0", h.z0); c.putInt("hsize", h.size); c.putInt("hsea", h.sea);
                c.putIntArray("hground", h.ground); c.putIntArray("hwater", h.water);
                c.putLongArray("blocked", h.blockedArray());
            }
            long[] done = new long[doneChunks[i].size()];
            int k = 0;
            for (long d : doneChunks[i]) done[k++] = d;
            c.putLongArray("done", done);
            if (!fixtures[i].isEmpty()) c.putLongArray("fixtures", fixtures[i].toLongArray());
            if (gunState[i] != GUNS_UNKNOWN) { c.putInt("gunState", gunState[i]); c.putIntArray("guns", guns[i]); }
            if (gunSites[i].length > 0) c.putIntArray("gunSites", gunSites[i]);
            t.put("zone" + i, c);
        }
        return t;
    }

    static CampaignCityData load(CompoundTag t) {
        CampaignCityData d = new CampaignCityData();
        for (int i = 0; i < ZONES; i++) { int[] r = t.getIntArray("rejected" + i); if (r.length % 2 == 0) d.rejected[i] = r; }
        for (int i = 0; i < SLOTS; i++) {
            if (!t.contains("zone" + i)) continue;
            CompoundTag c = t.getCompound("zone" + i);
            d.x[i] = c.getInt("x"); d.z[i] = c.getInt("z"); d.radius[i] = c.getInt("radius"); d.seed[i] = c.getLong("seed"); d.state[i] = c.getInt("state");
            d.ex[i] = c.getInt("ex"); d.ey[i] = c.getInt("ey"); d.ez[i] = c.getInt("ez");
            d.planner[i] = c.contains("planner") ? c.getInt("planner") : CityPlanner.VERSION;
            d.own[i] = c.getInt("own") == 1;
            if (c.contains("hground")) {
                int size = c.getInt("hsize");
                int[] g = c.getIntArray("hground"), w = c.getIntArray("hwater");
                if (g.length == size * size && w.length == size * size) {
                    CityHeights h = new CityHeights(c.getInt("hx0"), c.getInt("hz0"), size, c.getInt("hsea"), g, w);
                    for (long b : c.getLongArray("blocked")) h.blocked.add(b);
                    d.heights[i] = h;
                }
            }
            if (d.state[i] == SITED && (c.getInt("surveyVersion")==CityPlanner.VERSION || c.getInt("surveyVersion")==56 || c.getInt("surveyVersion")==55) && c.getInt("surveyAt")>0) {
                int n = CityHeights.span(d.radius[i]);
                int[] ground=c.getIntArray("surveyGround"), water=c.getIntArray("surveyWater");
                int x0=d.x[i]-n/2, z0=d.z[i]-n/2;
                if (CityFarWindow.valid(x0,z0,n) && ground.length==n*n && water.length==n*n
                        && c.getInt("surveyAt")<=new CityFarWindow(x0,z0,n).chunks()) {
                    CityHeights survey=new CityHeights(x0,z0,n,c.getInt("surveySea"),ground,water);
                    for (long key:c.getLongArray("surveyBlocked")) survey.blocked.add(key);
                    d.capture[i]=survey;
                    d.captureAt[i]=c.getInt("surveyAt");
                }
            }
            d.shapeTotal[i] = c.getInt("shapeTotal");
            d.shapeCursor[i] = Math.max(0, c.getInt("shapeCursor"));
            for (long done : c.getLongArray("done")) d.doneChunks[i].add(done);
            for (long f : c.getLongArray("fixtures")) d.addFixture(i, f);
            int[] g = c.getIntArray("guns"), gs = c.getIntArray("gunSites");
            if (g.length % GUN_INTS == 0 && gs.length % 6 == 0) { d.gunState[i] = c.getInt("gunState"); d.guns[i] = g; d.gunSites[i] = gs; }
            if (d.state[i] == BUILDING && d.heights[i] == null) d.state[i] = SITED;   // a building city without its snapshot plans again
            if((d.state[i]==BUILDING || d.state[i]==BUILT) && c.contains("chart")
                    && c.getLong("chartSite")==OperationAtlas.site(d,i) && c.getInt("chartPlanner")==d.planner[i]){
                CompoundTag chart=c.getCompound("chart");
                if(OperationAtlas.validChart(chart,d.radius[i]))d.charts[i]=chart.copy();
            }
        }
        return d;
    }

    /**
     * RD-5 (log 11-02: zone 1 "planned for good: 0 houses, 0 blocks", then "complete (0 blocks journaled)"): the site gave an empty
     * plan; it is remembered as rejected and the zone goes back to choosing a site. Nothing was built, so nothing is torn down.
     */
    void reject(int slot) {
        int zone = zoneOf(slot);
        int[] r = java.util.Arrays.copyOf(rejected[zone], rejected[zone].length + 2);
        r[r.length - 2] = x[slot];
        r[r.length - 1] = z[slot];
        rejected[zone] = r;
        unsite(slot);
    }

    /**
     * CITY-21 §10: the zone's site given up, not rejected (nothing is wrong with it: the test command put the capital in another zone);
     * the zone chooses a site again. Only a site not yet built on.
     */
    void unsite(int slot) {
        state[slot] = NONE;
        heights[slot] = null;
        charts[slot] = null;
        capture[slot]=null; captureAt[slot]=0;
        shapeCursor[slot] = shapeTotal[slot] = 0;
        doneChunks[slot].clear();
        fixtures[slot].clear();
        clearGuns(slot);
        ex[slot] = ey[slot] = ez[slot] = 0;
        own[slot] = false;
        planner[slot] = CityPlanner.VERSION;
        setDirty();
    }

    /**
     * CITY-21 test command (/campaign cities capital): the zone's town sited anew at x, z with this radius and way in, at once; what
     * an earlier site of the zone had done (its snapshot, chunks, fixtures) is forgotten. Only where no town stands or is being built.
     */
    void resite(int slot, int x0, int z0, int r, long s, int ex0, int ey0, int ez0) {
        unsite(slot);
        x[slot] = x0; z[slot] = z0; radius[slot] = r; seed[slot] = s;
        state[slot] = SITED;
        ex[slot] = ex0; ey[slot] = ey0; ez[slot] = ez0;
        setDirty();
    }

    /** CITY-31: the zone a city's place lies in. */
    static int zoneOf(int slot) {
        return slot % ZONES;
    }

    /**
     * CITY-31 fix (user log 11-06: towns 4..23 sited, the player at their centre, never prepared): the k-th place the build tick
     * serves at game time {@code now} - every place once over k = 0..SLOTS-1, the first one turning with the time.
     */
    static int turn(long now, int k) {
        return (int) Math.floorMod(now + k, (long) SLOTS);
    }

    /** CITY-31: a free place in the zone (none sited, building or built there; an undone city's place is not taken again), or -1. */
    int freeSlot(int zone, int perZone) {
        int used = 0, free = -1;
        for (int k = 0; k < PER_ZONE; k++) {
            int s = zone + k * ZONES;
            if (state[s] == NONE) { if (free < 0) free = s; } else if (state[s] != UNDONE) used++;
        }
        return used >= perZone ? -1 : free;
    }

    /** PL-016 S4a: the town's guns forgotten (its site given up, the town undone). */
    void clearGuns(int slot) {
        if (gunState[slot] == GUNS_UNKNOWN && guns[slot].length == 0 && gunSites[slot].length == 0) return;
        gunState[slot] = GUNS_UNKNOWN;
        guns[slot] = new int[0];
        gunSites[slot] = new int[0];
        setDirty();
    }

    /**
     * PL-016 S4a: the town's guns {x, y, z, kind, site} each (a gun's id its index), on[i] whether it fires, and how they are known;
     * the same again (a restart re-planning the same plan) leaves the data clean.
     */
    void guns(int slot, int how, java.util.List<int[]> list, boolean[] on) {
        int[] flat = new int[list.size() * GUN_INTS];
        for (int i = 0; i < list.size(); i++) {
            int[] g = list.get(i);
            int b = i * GUN_INTS;
            flat[b] = g[0]; flat[b + 1] = g[1]; flat[b + 2] = g[2]; flat[b + 3] = g[3]; flat[b + 4] = i; flat[b + 5] = g[4]; flat[b + 6] = on == null || on[i] ? 1 : 0;
        }
        if (gunState[slot] == how && java.util.Arrays.equals(guns[slot], flat)) return;
        gunState[slot] = how;
        guns[slot] = flat;
        setDirty();
    }

    /** Records a plan's fixtures for a zone (the same plan again after a restart: no change, nothing dirty). */
    void fixtures(int zone, long[] at) {
        if (fixtures[zone].size() == at.length) { boolean same = true; for (long f : at) if (!fixtures[zone].contains(f)) { same = false; break; } if (same) return; }
        fixtures[zone].clear();
        for (long f : at) addFixture(zone, f);
        setDirty();
    }

    private static int fixtureBucket(long pos) {
        int x = net.minecraft.core.BlockPos.getX(pos) >> 6;
        int z = net.minecraft.core.BlockPos.getZ(pos) >> 6;
        return it.unimi.dsi.fastutil.HashCommon.mix(x * 31 + z) & 8191;
    }

    private void addFixture(int slot, long pos) {
        fixtureOwners[fixtureBucket(pos)] |= 1L << slot;
        fixtures[slot].add(pos);
    }

    /** {@code pos} (BlockPos long) is a fixture of a city that stands or is being built, not being undone, other than zone {@code skip}
     *  (the city writing now: its own fixtures do not stop it; -1 for none). */
    boolean fixture(long pos, boolean[] undoing, int skip) {
        long candidates = fixtureOwners[fixtureBucket(pos)];
        while (candidates != 0) {
            for (int z = Long.numberOfTrailingZeros(candidates); z < SLOTS; z += Long.SIZE)
                if (z != skip && (state[z] == BUILDING || state[z] == BUILT) && !undoing[z] && fixtures[z].contains(pos)) return true;
            candidates &= candidates - 1;
        }
        return false;
    }

    /** A building city may be re-planned (after a restart) only by the planner version it began with: another would misalign it. */
    boolean replanAllowed(int zone) {
        return state[zone] != BUILDING || CityPlanner.compatible(planner[zone]);   // CITY-32: a v38 town goes on, planned as it was
    }

    boolean sited(int slot) {
        return slot >= 0 && slot < SLOTS && state[slot] >= SITED;
    }

    /** CITY-3 review: a road vertex (and a disc the roads keep out of) only while the city stands or is to stand; an undone city is
     *  neither (its roads already built stay as they are, RD-4), and it is not sited again. */
    boolean vertex(int slot) {
        return slot >= 0 && slot < SLOTS && (state[slot] == SITED || state[slot] == BUILDING || state[slot] == BUILT);
    }
}
