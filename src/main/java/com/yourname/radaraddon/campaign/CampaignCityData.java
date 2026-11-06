package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * CITY-2/3: one city per control zone, in its own SavedData file {@code radaraddon_campaign_cities} (no other save file changes).
 * Keys per zone {@code zone<i>}: x, z, radius, seed, state; from CITY-3 also the road entry (ex, ey, ez), the ground snapshot the
 * city was planned on (hx0, hz0, hsize, hsea, hground, hwater), the columns the virtual run found blocked, and the chunks already
 * built. A sited city stays where it is, and once building began its plan never changes (RD-4).
 */
public final class CampaignCityData extends SavedData {
    static final int ZONES = CampaignRoadData.ZONES;
    /** none → sited → building (planned on its snapshot, virtual run done) → built; undone after /campaign cities undo. */
    static final int NONE = 0, SITED = 1, BUILDING = 3, BUILT = 4, UNDONE = 5;
    static final String[] STATES = {"无", "已选址", "", "施工中", "已建成", "已拆除"};
    final int[] x = new int[ZONES], z = new int[ZONES], radius = new int[ZONES], state = new int[ZONES];
    final long[] seed = new long[ZONES];
    final int[] ex = new int[ZONES], ey = new int[ZONES], ez = new int[ZONES];
    final CityHeights[] heights = new CityHeights[ZONES];
    @SuppressWarnings("unchecked")
    final java.util.Set<Long>[] doneChunks = new java.util.Set[ZONES];
    /** CITY-4 economy review M1 (key {@code fixtures}, added; an older file reads empty): the positions of the city's Create / CBC
     *  blocks, locked while the city is building or built (not mined, used, pushed or blown up), freed by undo. */
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet[] fixtures = new it.unimi.dsi.fastutil.longs.LongOpenHashSet[ZONES];
    /** The planner version a city began building with (key {@code planner}, added; an older file reads the current version). */
    final int[] planner = new int[ZONES];
    /** RD-5 (key {@code rejected<zone>}, added; an older file reads none): sites whose plan came out empty, x,z pairs; siting avoids them. */
    final int[][] rejected = new int[ZONES][0];
    /** PL-016 S3 (keys {@code siegeSeeds}, {@code siege}, {@code taken}, added; an older file reads none): the town's capture-sector
     *  seeds (SiegeSeeds.pack; cut over its disc, so later planner versions do not move them), its running siege (SiegeCity.pack,
     *  null when none) and whether the players have taken it (for good). */
    final int[][] siegeSeeds = new int[ZONES][0];
    final int[][] siege = new int[ZONES][];
    final boolean[] taken = new boolean[ZONES];

    public CampaignCityData() {
        for (int i = 0; i < ZONES; i++) { doneChunks[i] = new java.util.HashSet<>(); fixtures[i] = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(); planner[i] = CityPlanner.VERSION; }
    }

    public static CampaignCityData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignCityData::load, CampaignCityData::new, "radaraddon_campaign_cities");
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", 1);
        for (int i = 0; i < ZONES; i++) if (rejected[i].length > 0) t.putIntArray("rejected" + i, rejected[i]);
        for (int i = 0; i < ZONES; i++) {
            if (state[i] == NONE) continue;
            CompoundTag c = new CompoundTag();
            c.putInt("x", x[i]); c.putInt("z", z[i]); c.putInt("radius", radius[i]); c.putLong("seed", seed[i]); c.putInt("state", state[i]);
            c.putInt("ex", ex[i]); c.putInt("ey", ey[i]); c.putInt("ez", ez[i]);
            c.putInt("planner", planner[i]);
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
            if (siegeSeeds[i].length > 0) c.putIntArray("siegeSeeds", siegeSeeds[i]);
            if (siege[i] != null) c.putIntArray("siege", siege[i]);
            if (taken[i]) c.putBoolean("taken", true);
            t.put("zone" + i, c);
        }
        return t;
    }

    static CampaignCityData load(CompoundTag t) {
        CampaignCityData d = new CampaignCityData();
        for (int i = 0; i < ZONES; i++) { int[] r = t.getIntArray("rejected" + i); if (r.length % 2 == 0) d.rejected[i] = r; }
        for (int i = 0; i < ZONES; i++) {
            if (!t.contains("zone" + i)) continue;
            CompoundTag c = t.getCompound("zone" + i);
            d.x[i] = c.getInt("x"); d.z[i] = c.getInt("z"); d.radius[i] = c.getInt("radius"); d.seed[i] = c.getLong("seed"); d.state[i] = c.getInt("state");
            d.ex[i] = c.getInt("ex"); d.ey[i] = c.getInt("ey"); d.ez[i] = c.getInt("ez");
            d.planner[i] = c.contains("planner") ? c.getInt("planner") : CityPlanner.VERSION;
            if (c.contains("hground")) {
                int size = c.getInt("hsize");
                int[] g = c.getIntArray("hground"), w = c.getIntArray("hwater");
                if (g.length == size * size && w.length == size * size) {
                    CityHeights h = new CityHeights(c.getInt("hx0"), c.getInt("hz0"), size, c.getInt("hsea"), g, w);
                    for (long b : c.getLongArray("blocked")) h.blocked.add(b);
                    d.heights[i] = h;
                }
            }
            for (long done : c.getLongArray("done")) d.doneChunks[i].add(done);
            for (long f : c.getLongArray("fixtures")) d.fixtures[i].add(f);
            d.siegeSeeds[i] = c.getIntArray("siegeSeeds");
            d.siege[i] = c.contains("siege") ? c.getIntArray("siege") : null;
            d.taken[i] = c.getBoolean("taken");
            if (d.state[i] == BUILDING && d.heights[i] == null) d.state[i] = SITED;   // a building city without its snapshot plans again
        }
        return d;
    }

    /**
     * RD-5 (log 11-02: zone 1 "planned for good: 0 houses, 0 blocks", then "complete (0 blocks journaled)"): the site gave an empty
     * plan; it is remembered as rejected and the zone goes back to choosing a site. Nothing was built, so nothing is torn down.
     */
    /** PL-016 S3: a town given up or sited anew loses its siege (seeds, state, taken). */
    void clearSiege(int zone) {
        siegeSeeds[zone] = new int[0];
        siege[zone] = null;
        taken[zone] = false;
    }

    void reject(int zone) {
        clearSiege(zone);
        int[] r = java.util.Arrays.copyOf(rejected[zone], rejected[zone].length + 2);
        r[r.length - 2] = x[zone];
        r[r.length - 1] = z[zone];
        rejected[zone] = r;
        state[zone] = NONE;
        heights[zone] = null;
        doneChunks[zone].clear();
        fixtures[zone].clear();
        ex[zone] = ey[zone] = ez[zone] = 0;
        planner[zone] = CityPlanner.VERSION;
        setDirty();
    }

    /**
     * CITY-21 §10: the zone's site given up, not rejected (nothing is wrong with it: the test command put the capital in another zone);
     * the zone chooses a site again. Only a site not yet built on.
     */
    void unsite(int zone) {
        clearSiege(zone);
        state[zone] = NONE;
        heights[zone] = null;
        doneChunks[zone].clear();
        fixtures[zone].clear();
        ex[zone] = ey[zone] = ez[zone] = 0;
        planner[zone] = CityPlanner.VERSION;
        setDirty();
    }

    /**
     * CITY-21 test command (/campaign cities capital): the zone's town sited anew at x, z with this radius and way in, at once; what
     * an earlier site of the zone had done (its snapshot, chunks, fixtures) is forgotten. Only where no town stands or is being built.
     */
    void resite(int zone, int x0, int z0, int r, long s, int ex0, int ey0, int ez0) {
        clearSiege(zone);
        x[zone] = x0; z[zone] = z0; radius[zone] = r; seed[zone] = s;
        state[zone] = SITED;
        heights[zone] = null;
        doneChunks[zone].clear();
        fixtures[zone].clear();
        ex[zone] = ex0; ey[zone] = ey0; ez[zone] = ez0;
        planner[zone] = CityPlanner.VERSION;
        setDirty();
    }

    /** Records a plan's fixtures for a zone (the same plan again after a restart: no change, nothing dirty). */
    void fixtures(int zone, long[] at) {
        if (fixtures[zone].size() == at.length) { boolean same = true; for (long f : at) if (!fixtures[zone].contains(f)) { same = false; break; } if (same) return; }
        fixtures[zone].clear();
        for (long f : at) fixtures[zone].add(f);
        setDirty();
    }

    /** {@code pos} (BlockPos long) is a fixture of a city that stands or is being built, not being undone, other than zone {@code skip}
     *  (the city writing now: its own fixtures do not stop it; -1 for none). */
    boolean fixture(long pos, boolean[] undoing, int skip) {
        for (int z = 0; z < ZONES; z++)
            if (z != skip && (state[z] == BUILDING || state[z] == BUILT) && !undoing[z] && !fixtures[z].isEmpty() && fixtures[z].contains(pos)) return true;
        return false;
    }

    /** A building city may be re-planned (after a restart) only by the planner version it began with: another would misalign it. */
    boolean replanAllowed(int zone) {
        return state[zone] != BUILDING || planner[zone] == CityPlanner.VERSION;
    }

    boolean sited(int zone) {
        return zone >= 0 && zone < ZONES && state[zone] >= SITED;
    }

    /** CITY-3 review: a road vertex (and a disc the roads keep out of) only while the city stands or is to stand; an undone city is
     *  neither (its roads already built stay as they are, RD-4), and it is not sited again. */
    boolean vertex(int zone) {
        return zone >= 0 && zone < ZONES && (state[zone] == SITED || state[zone] == BUILDING || state[zone] == BUILT);
    }
}
