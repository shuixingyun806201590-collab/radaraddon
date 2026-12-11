package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import sun.misc.Unsafe;

/** Explicit boundary fixtures exercise the production state machine; not a live server/world generation claim. */
public final class CityFarChecks {
    private static int checks;
    private static final UUID OWNER = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static Unsafe unsafe;
    private static void check(boolean condition, String reason) { checks++; if (!condition) throw new AssertionError(reason); }
    private static <T> T allocate(Class<T> cls) {
        try { return cls.cast(unsafe.allocateInstance(cls)); } catch (InstantiationException failure) { throw new AssertionError(failure); }
    }
    public static final class ProbeLevel extends ServerLevel {
        Map<Long, BlockState> blocks;
        Set<Long> held, available, changes, protectedCells, roads;
        Map<Long, Integer> floorReads;
        ProbeChunks chunks;
        boolean autoReady, observing, curveSucceeds;
        int maxHeld, claims, releases, curveCalls, writes, lastFlags;
        long time;
        double extent;
        net.minecraft.server.MinecraftServer server;
        java.util.List<net.minecraft.server.level.ServerPlayer> nearbyPlayers;
        private ProbeLevel() { super(null, null, null, null, null, null, null, false, 0L, List.of(), false, null); }
        static ProbeLevel create() {
            ProbeLevel level = allocate(ProbeLevel.class);
            level.blocks = new HashMap<>(); level.held = new HashSet<>(); level.available = new HashSet<>(); level.changes = new HashSet<>();
            level.protectedCells = new HashSet<>(); level.roads = new HashSet<>(); level.floorReads = new HashMap<>();
            level.chunks = allocate(ProbeChunks.class); level.chunks.level = level; level.chunks.chunk = allocate(LevelChunk.class);
            level.autoReady = level.observing = level.curveSucceeds = true;
            level.server = allocate(net.minecraft.server.dedicated.DedicatedServer.class);
            level.nearbyPlayers = List.of();
            return level;
        }
        void require(int x, int z) { if (!available.contains(ChunkPos.asLong(x >> 4, z >> 4))) throw new AssertionError("synchronous read of absent chunk " + x + "," + z); }
        @Override public BlockState getBlockState(BlockPos p) { require(p.getX(), p.getZ()); return blocks.getOrDefault(p.asLong(), Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public boolean setBlock(BlockPos p, BlockState state, int flags) {
            require(p.getX(), p.getZ()); blocks.put(p.asLong(), state); writes++; lastFlags = flags; return true;
        }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public int getMaxBuildHeight() { return 320; }
        @Override public long getGameTime() { return time; }
        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public int getSeaLevel() { return 63; }
        @Override public net.minecraft.server.MinecraftServer getServer() { return server; }
        @Override public java.util.List<net.minecraft.server.level.ServerPlayer> players() { return nearbyPlayers; }
    }
    public static final class ProbeChunks extends ServerChunkCache {
        ProbeLevel level; LevelChunk chunk;
        private ProbeChunks() { super(null, null, null, null, null, null, 0, 0, false, null, null, null); }
        @Override public LevelChunk getChunkNow(int x, int z) { return level.available.contains(ChunkPos.asLong(x, z)) ? chunk : null; }
    }
    public static boolean observes(ServerLevel raw, double x, double z, double extent) {
        ProbeLevel l = (ProbeLevel) raw; l.extent = extent; return l.observing;
    }
    public static boolean prepare(ServerLevel raw, int x, int z, UUID owner) {
        ProbeLevel l = (ProbeLevel) raw; l.claims++;
        long key = ChunkPos.asLong(x, z);
        if (l.autoReady) l.available.add(key);
        if (!l.available.contains(key)) return false;
        l.held.add(key); l.maxHeld = Math.max(l.maxHeld, l.held.size()); return true;
    }
    public static void release(ServerLevel raw, int x, int z, UUID owner) {
        ProbeLevel l = (ProbeLevel) raw; l.releases++; l.held.remove(ChunkPos.asLong(x, z));
    }
    public static void changed(ServerLevel raw, int x, int z) { ((ProbeLevel) raw).changes.add(ChunkPos.asLong(x, z)); }
    public static int floor(ServerLevel raw, int x, int z) {
        ProbeLevel l = (ProbeLevel) raw; l.require(x, z);
        l.floorReads.merge(CityPlan.cell(x, z), 1, Integer::sum); return 64;
    }
    public static int classify(ServerLevel raw, int x, int y, int z) {
        ProbeLevel l = (ProbeLevel) raw; l.require(x, z); return l.protectedCells.contains(BlockPos.asLong(x, y, z)) ? 4 : 0;
    }
    public static boolean roadOwned(ServerLevel raw, BlockPos p) { return ((ProbeLevel) raw).roads.contains(p.asLong()); }
    public static boolean curve(ServerLevel raw, double[] curve) {
        ProbeLevel l = (ProbeLevel) raw;
        long a = ChunkPos.asLong((int) Math.floor(curve[0]) >> 4, (int) Math.floor(curve[2]) >> 4);
        long b = ChunkPos.asLong((int) Math.floor(curve[3]) >> 4, (int) Math.floor(curve[5]) >> 4);
        check(l.held.contains(a) && l.held.contains(b), "both curve endpoints held before adapter"); l.curveCalls++; return l.curveSucceeds;
    }
    private static void window(int x, int z, int side) {
        CityFarWindow w = new CityFarWindow(x, z, side);
        Set<Long> seen = new HashSet<>(); int maximum = 0;
        for (int k = 0; k < w.chunks(); k++) {
            check(w.key(k) == ChunkPos.asLong(w.chunkX(k), w.chunkZ(k)), "actual MC chunk-key agreement");
            maximum = Math.max(maximum, w.cells(k));
            for (int n = 0; n < w.cells(k); n++) {
                int px = w.blockX(k, n), pz = w.blockZ(k, n);
                if (px < x || pz < z || px >= x + side || pz >= z + side || !seen.add(CityPlan.cell(px, pz)))
                    throw new AssertionError("rectangle omission/overlap");
            }
        }
        check(maximum <= 256 && seen.size() == side * side, "whole exact rectangle once with at most one chunk per slice");
    }
    private static CampaignCityWork operations(int[] x, int[] y, int[] z) {
        CampaignCityWork w = new CampaignCityWork(); w.plan = new CityPlan(); w.ox = x; w.oy = y; w.oz = z;
        Map<Long, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < x.length; i++) groups.computeIfAbsent(ChunkPos.asLong(x[i] >> 4, z[i] >> 4), k -> new ArrayList<>()).add(i);
        for (var e : groups.entrySet()) { int[] at = new int[e.getValue().size() + 1]; for (int i = 0; i < at.length - 1; i++) at[i + 1] = e.getValue().get(i); w.byChunk.put(e.getKey(), at); }
        return w;
    }
    private static void snapshotAndProtection() {
        ProbeLevel l = ProbeLevel.create(); l.autoReady = false;
        CampaignCityWork w = new CampaignCityWork(); w.heights = new CityHeights(-17, -3, 35, 63);
        CampaignCityFarWork f = new CampaignCityFarWork(l, -17, -3, 35, OWNER);
        check(!f.snapshot(l, w) && w.snapX == 0 && l.floorReads.isEmpty(), "missing chunk cannot advance or read floor");
        l.autoReady = true; l.blocks.put(BlockPos.asLong(-1, 64, 0), Blocks.LAVA.defaultBlockState());
        l.blocks.put(BlockPos.asLong(-1, 65, 0), Blocks.LAVA.defaultBlockState());
        l.blocks.put(BlockPos.asLong(0, 64, 0), Blocks.WATER.defaultBlockState());
        int loops = 0;
        while (!f.snapshot(l, w)) { if (++loops > 2000) throw new AssertionError("snapshot stalls"); l.time++; }
        check(w.snapX == 35 * 35 && l.floorReads.size() == 35 * 35, "snapshot is complete while player stays still");
        check(l.floorReads.values().stream().allMatch(n -> n == 1), "snapshot has no duplicate column");
        check(l.maxHeld == 1 && l.held.isEmpty(), "snapshot releases each one-chunk lease");
        check(w.heights.ground(-1, 0) == 63 && w.heights.water(-1, 0) == 65, "lava preserves full convertible pond depth");
        check(w.heights.water(0, 0) == 64 && w.heights.water(1, 0) == Integer.MIN_VALUE, "water and dry columns remain distinct");
        CampaignCityWork v = operations(new int[]{-17, -1, 16}, new int[]{64, 64, 64}, new int[]{-1, 0, 0});
        v.heights = new CityHeights(-30, -30, 90, 63);
        l.protectedCells.add(BlockPos.asLong(-17, 64, -1)); l.protectedCells.add(BlockPos.asLong(16, 64, 0));
        l.roads.add(BlockPos.asLong(16, 64, 0)); f.startVerify(v); loops = 0;
        while (!f.verify(l, v)) { if (++loops > 100) throw new AssertionError("verify stalls"); }
        check(v.verifyAt == 3 && v.blockedSome, "each planned block verified");
        check(v.heights.blocked.contains(CityPlan.cell(-17, -1)) && v.heights.blocked.size() == 1,
                "same KEEP protection and existing road ownership exception");
        ProbeLevel replacement = ProbeLevel.create();
        f.claim(l, ChunkPos.asLong(5, 5)); f.claim(replacement, ChunkPos.asLong(6, 6));
        check(l.held.isEmpty() && replacement.held.size() == 1, "world change retires original world's ticket");
        f.release(null); check(replacement.held.isEmpty(), "shutdown releases exact acquired world without current level");
        check(CampaignCityFarWork.allowed(l, 0, 0, 35) && l.extent >= Math.sqrt(2) * 35 / 2 + 16 - 0.001,
                "remote eligibility asks for whole footprint plus margin");
        check(!CampaignCityFarWork.allowed(l, 30_000_000, 0, 35), "world-edge footprint waits instead of throwing on server tick");
        DhGroundConfig.cities = false; check(!CampaignCityFarWork.allowed(l, 0, 0, 35), "city switch is respected"); DhGroundConfig.cities = true;
    }
    private static void curvesAndShapes() {
        ProbeLevel l = ProbeLevel.create(); l.autoReady = false;
        CampaignCityWork w = operations(new int[]{0, 32}, new int[]{64, 64}, new int[]{0, 0});
        w.plan.railCurves.add(new double[]{0, 64, 0, 32, 64, 0});
        Set<Long> done = Set.copyOf(w.byChunk.keySet());
        CampaignCityFarWork f = new CampaignCityFarWork(l, 0, 0, 48, OWNER);
        check(f.curves(l, w, done, false) == 1 && l.claims == 0, "other city's dependency group blocks reservation");
        l.available.add(ChunkPos.asLong(0, 0));
        check(f.curves(l, w, done, true) == 1 && l.curveCalls == 0 && f.holdsCurvePair(), "one endpoint cannot bind a curve");
        l.time = 101; f.curves(l, w, done, true);
        check(l.held.isEmpty() && !f.holdsCurvePair(), "stalled pair releases for fairness");
        int claims = l.claims; l.time = 150; f.curves(l, w, done, true); check(l.claims == claims, "pair retry backs off");
        l.time = 202; l.available.add(ChunkPos.asLong(2, 0));
        check(f.curves(l, w, done, true) == 0 && l.curveCalls == 1 && l.held.isEmpty(), "both ready endpoints finish once and release");
        check(l.changes.containsAll(done), "both real curve chunks invalidated");
        l = ProbeLevel.create();
        w = operations(new int[]{15}, new int[]{64}, new int[]{0});
        l.blocks.put(BlockPos.asLong(15, 64, 0), Blocks.GLASS_PANE.defaultBlockState());
        l.blocks.put(BlockPos.asLong(16, 64, 0), Blocks.GLASS.defaultBlockState());
        f = new CampaignCityFarWork(l, 0, 0, 16, OWNER);
        int loops = 0; while (!f.shapes(l, w, true, true)) { if (++loops > 100) throw new AssertionError("shape stalls"); }
        BlockState pane = l.blocks.get(BlockPos.asLong(15, 64, 0));
        check(pane.getValue(net.minecraft.world.level.block.IronBarsBlock.EAST), "actual vanilla pane shape connects across prepared boundary");
        check(l.maxHeld <= 5 && l.held.isEmpty() && l.changes.contains(ChunkPos.asLong(0, 0)), "shape pass bounds resident set and invalidates capture");
        l = ProbeLevel.create(); l.available.add(ChunkPos.asLong(0, 0));
        check(!CampaignCityWork.shapeNeighboursLoaded(l, new BlockPos(15, 64, 0)), "ordinary reshape cannot force unknown neighbour");
        l.blocks.put(BlockPos.asLong(1, 65, 1), Blocks.OAK_LOG.defaultBlockState());
        new CampaignCityFellLevel(l, true).clear(1, 65, 1);
        check((l.lastFlags & Block.UPDATE_NEIGHBORS) == 0 && l.blocks.get(BlockPos.asLong(1, 65, 1)).isAir(), "remote felling suppresses synchronous neighbour loads");
        new CampaignCityFellLevel(l, false).clear(1, 65, 1);
        check((l.lastFlags & Block.UPDATE_NEIGHBORS) != 0, "near-player felling retains normal updates");
    }
    private static void preparationEntry() throws Exception {
        ProbeLevel level = ProbeLevel.create();
        CampaignCityBuild.clear();
        CampaignCityData cities = new CampaignCityData(); cities.state[0] = CampaignCityData.SITED;
        cities.x[0] = 800; cities.z[0] = -800; cities.radius[0] = 1; cities.own[0] = true;
        CampaignSavedData data = new CampaignSavedData();
        for (int tick = 0; tick < 2000 && cities.state[0] != CampaignCityData.BUILDING; tick++) {
            level.time++;
            CampaignCityBuild.tick(level, data, cities, 0, 128);
            if (tick % 20 == 0) Thread.sleep(1);
        }
        check(cities.state[0] == CampaignCityData.BUILDING && cities.heights[0] != null,
                "actual CampaignCityBuild entry prepares, plans and verifies distant city without a near player");
        check(com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.requested == 0,
                "remote preparation never enters original whole-band ticking lease path");
        check(level.maxHeld <= 1 && level.held.isEmpty(), "entry commits saved snapshot only after releasing preparation lease");
        CampaignCityBuild.clear(); check(level.held.isEmpty(), "entry lifecycle cleanup preserves no remote leases");
    }
    // Plain-JVM Forge bootstrap omits the later game block-state cache bake.
    static void fluidCaches() {
        for (var block : java.util.List.of(Blocks.WATER, Blocks.LAVA))
            for (var state : block.getStateDefinition().getPossibleStates()) state.initCache();
    }
    public static void main(String[] args) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true); unsafe = (Unsafe) field.get(null);
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); fluidCaches();
        BuiltInRegistries.FLUID.bindTags(Map.of(FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        for (int[] p : new int[][]{{0, 0, 1}, {-17, -33, 17}, {-130, 9, 257}, {29999983, -30000000, 17}, {123, -987, 83}}) window(p[0], p[1], p[2]);
        try { new CityFarWindow(Integer.MAX_VALUE, 0, 10); throw new AssertionError("overflow accepted"); } catch (IllegalArgumentException expected) { checks++; }
        try { new CityFarWindow(0, 0, 0); throw new AssertionError("empty rectangle accepted"); } catch (IllegalArgumentException expected) { checks++; }
        snapshotAndProtection(); curvesAndShapes(); preparationEntry();
        System.out.println("PASS remote_city_checks=" + checks + " actualMC=BlockState,FluidState,ChunkPos,ShapeUpdate apiCompile=ServerLevel,ServerChunkCache explicitBoundary=level,tickets,road,planner liveServer=false");
    }
}
