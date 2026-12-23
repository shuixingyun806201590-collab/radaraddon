package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityRepair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * CITY-33 (user 11-09 "城市会缓慢的修复 大概就是玩家离开之后 过了24小时就会修好（路面）被炸烂的房子会有脚手架装饰 48小时后就完全修好
 * 拆除脚手架"): built towns mend themselves, the rules in {@link CityRepair}.
 * <ul>
 * <li>An explosion in a built town (CampaignProtection.explosion, before the blocks go) records each block it breaks there: its state
 * and whether it is open ground or a building's ({@link CityRepair#kind}, the world still whole).</li>
 * <li>Once a second the towns with damage are looked at: a player near one (its radius + {@link CityRepair#NEAR}), or a siege of it,
 * starts its quiet time again; what is due by then is latched first, so damage already due is mended even with the player back.</li>
 * <li>24 Minecraft hours quiet after the damage: the ground goes back and scaffolding goes up beside the buildings' broken blocks;
 * 48: the scaffolding comes down and the buildings go back. A block goes back only into an empty cell, and only the town's own
 * block as its journal has it (read off the server thread and kept as the town's, CampaignCityBuild.adopt) or common ground.</li>
 * <li>Only loaded chunks are written, {@link #PER_TICK} blocks a tick, lowest first; the rest waits for its chunk.</li>
 * <li>A town undone or gone: its records go, its scaffolding comes down where loaded (the rest when its chunk is).</li>
 * </ul>
 * Kept in world/data/radaraddon_campaign_roads/city_repair.bin (not the campaign SavedData), so a restart keeps the clocks.
 * Server thread only.
 */
final class CampaignCityRepair {
    private CampaignCityRepair() {}

    static final int PER_TICK = 2000, MAX = 300_000;
    /** VERSION 2 (JRN-1): the recorded states by name (CampaignStateNames); 1, their run-time numbers, still read (and written anew). */
    private static final int MAGIC = 0x43525052, VERSION = 2;

    /** A broken block: where, what it was, ground or building, the stage done and the stage due, when it broke. */
    static final class Rec {
        long pos, t;
        int state;
        byte kind, stage, due;
    }

    /** A scaffold block put up: where, the newest damage it stands for, the stage due to that damage (MENDED: it comes down). */
    static final class Scaffold {
        long pos, t;
        byte due;
    }

    static final class Town {
        long quiet;
        final List<Rec> recs = new ArrayList<>();
        final Set<Long> at = new HashSet<>();
        final List<Scaffold> scaffolds = new ArrayList<>();
        final Set<Long> scaffoldAt = new HashSet<>();
    }

    private static final Map<Integer, Town> TOWNS = new HashMap<>();
    /** Scaffold blocks of towns undone or gone, taken down when their chunk is loaded. */
    private static final List<Long> ORPHANS = new ArrayList<>();
    private static boolean loaded, dirty;
    private static int total;

    /** The town whose journal is being read / is read, and that journal (kept while its town has work). */
    private static int jSlot = -1, lastPick = -1;
    private static long nextPick;
    private static CampaignRoadJournal journal;
    static boolean usesJournal(CampaignRoadJournal candidate) { return journal == candidate; }
    private static CompletableFuture<CampaignRoadJournal> loading;

    // ------------------------------------------------------------------ recording

    /** Before an explosion breaks {@code blocks} (CampaignProtection.explosion): the ones in a built town are recorded. */
    static void explosion(ServerLevel l, List<BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty()) return;
        CampaignCityData cd = CampaignCityData.get(l);
        int[] towns = builtTowns(cd);
        if (towns.length == 0) return;
        ensureLoaded(l.getServer());
        long now = l.getGameTime();
        CityRepair.World world = whole(l, null);
        int last = -1;
        for (BlockPos p : blocks) {
            int k = last >= 0 && inside(cd, last, p, CityRepair.MARGIN) ? last : -1;
            if (k < 0) for (int s : towns) if (inside(cd, s, p, CityRepair.MARGIN)) { k = s; break; }
            if (k < 0) continue;
            last = k;
            BlockState s = l.getBlockState(p);
            if (s.isAir()) continue;
            Town t = TOWNS.computeIfAbsent(k, x -> { Town n = new Town(); n.quiet = now; return n; });
            long key = p.asLong();
            if (s.is(Blocks.SCAFFOLDING) && t.scaffoldAt.remove(key)) { t.scaffolds.removeIf(f -> f.pos == key); dirty = true; continue; }   // ours, blown away
            if (t.at.contains(key) || total >= MAX) continue;
            Rec r = new Rec();
            r.pos = key; r.t = now; r.state = Block.getId(s);
            r.kind = (byte) CityRepair.kind(world, p.getX(), p.getY(), p.getZ());
            t.recs.add(r);
            t.at.add(key);
            total++;
            dirty = true;
        }
    }

    private static int[] builtTowns(CampaignCityData cd) {
        int n = 0;
        int[] out = new int[CampaignCityData.SLOTS];
        for (int k = 0; k < CampaignCityData.SLOTS; k++) if (cd.state[k] == CampaignCityData.BUILT && !CampaignCityBuild.undoing(k)) out[n++] = k;
        return java.util.Arrays.copyOf(out, n);
    }

    private static boolean inside(CampaignCityData cd, int k, BlockPos p, int margin) {
        double dx = p.getX() + 0.5 - cd.x[k], dz = p.getZ() + 0.5 - cd.z[k], r = cd.radius[k] + margin;
        return dx * dx + dz * dz <= r * r;
    }

    /** The world as it stands, for CityRepair; a column in a chunk not loaded is unknown (never loads one); {@code keep}: damage still to go back. */
    private static CityRepair.World whole(ServerLevel l, Set<Long> keep) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        return new CityRepair.World() {
            @Override public boolean solid(int x, int y, int z) {
                if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
                return l.getBlockState(m.set(x, y, z)).blocksMotion();
            }

            @Override public boolean cover(int x, int y, int z) {
                if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
                BlockState s = l.getBlockState(m.set(x, y, z));
                return s.blocksMotion() && !s.is(net.minecraft.tags.BlockTags.LEAVES);
            }

            @Override public boolean air(int x, int y, int z) {
                if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
                return l.getBlockState(m.set(x, y, z)).isAir();
            }

            @Override public boolean keep(int x, int y, int z) {
                return keep != null && keep.contains(BlockPos.asLong(x, y, z));
            }
        };
    }

    // ------------------------------------------------------------------ the clock

    /** Every tick from CampaignCities.build (towns on): once a second the clocks, then up to PER_TICK blocks of due work. */
    static void tick(ServerLevel l, CampaignCityData cd, long now) {
        ensureLoaded(l.getServer());
        if (now % 20 == 0) survey(l, cd, now);
        int budget = PER_TICK;
        budget -= orphans(l, budget);
        if (budget > 0) work(l, now, budget);
    }

    private static void survey(ServerLevel l, CampaignCityData cd, long now) {
        for (var it = TOWNS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            int k = en.getKey();
            Town t = en.getValue();
            if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k)) {   // undone or gone: nothing left to mend
                for (Scaffold f : t.scaffolds) ORPHANS.add(f.pos);
                total -= t.recs.size();
                it.remove();
                if (jSlot == k) dropJournal();
                dirty = true;
                continue;
            }
            for (Rec r : t.recs) { byte d = (byte) CityRepair.due(now, t.quiet, r.t); if (d > r.due) { r.due = d; dirty = true; } }
            for (Scaffold f : t.scaffolds) { byte d = (byte) CityRepair.due(now, t.quiet, f.t); if (d > f.due) { f.due = d; dirty = true; } }
            if (near(l, cd, k)) t.quiet = now;
            if (t.recs.isEmpty() && t.scaffolds.isEmpty()) { it.remove(); if (jSlot == k) dropJournal(); dirty = true; }
        }
    }

    /** A player near the town (its radius + NEAR, across the ground), or a siege of it. */
    static boolean near(ServerLevel l, CampaignCityData cd, int k) {
        if (CampaignCitySiege.besieged(k)) return true;
        double r = cd.radius[k] + CityRepair.NEAR;
        for (ServerPlayer p : l.players()) {
            if (p.isSpectator()) continue;
            Vec3 at = CampaignIntel.playerPos(p);
            double dx = at.x - cd.x[k], dz = at.z - cd.z[k];
            if (dx * dx + dz * dz <= r * r) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the work

    /**
     * Due work of one town at a time (the towns taken in turn, a pick at most once a second): its journal first (read off the thread),
     * then ground, scaffolding up, scaffolding down, buildings. A pass that finds nothing to do in loaded chunks lets the next town go.
     */
    private static void work(ServerLevel l, long now, int budget) {
        if (jSlot >= 0 && !TOWNS.containsKey(jSlot)) dropJournal();
        if (jSlot < 0) {
            if (now < nextPick) return;
            nextPick = now + 20;
            for (int i = 1; i <= CampaignCityData.SLOTS && jSlot < 0; i++) {
                int k = Math.floorMod(lastPick + i, CampaignCityData.SLOTS);
                Town t = TOWNS.get(k);
                if (t != null && pendingHere(l, t)) { jSlot = k; lastPick = k; }
            }
            if (jSlot < 0) return;
        }
        Town t = TOWNS.get(jSlot);
        if (journal == null && !journalReady(l)) return;
        CampaignRoadJournal j = journal;
        int k = jSlot, start = budget;
        int[] counts = new int[4];   // ground back, building blocks scaffolded, scaffold blocks down, building back
        budget = ground(l, t, j, budget, counts);
        if (budget > 0) budget = scaffoldUp(l, t, budget, counts);
        if (budget > 0) budget = scaffoldDown(l, t, budget, counts);
        if (budget > 0) budget = buildings(l, t, j, budget, counts);
        int done = t.recs.size();
        t.recs.removeIf(r -> r.stage >= CityRepair.MENDED);
        done -= t.recs.size();
        if (done > 0) { t.at.clear(); for (Rec r : t.recs) t.at.add(r.pos); total -= done; dirty = true; }
        if (counts[0] + counts[1] + counts[2] + counts[3] > 0) {
            dirty = true;
            RadarAddonMod.LOGGER.info("Campaign city {} mending: ground {} back, scaffolding round {} broken blocks of buildings, {} scaffold blocks down, buildings {} back ({} left)",
                    k, counts[0], counts[1], counts[2], counts[3], t.recs.size());
        }
        if (budget == start || !pendingHere(l, t)) dropJournal();
    }

    /** Work due now in a loaded chunk: a record due beyond its stage, a scaffold block due to come down. */
    private static boolean pendingHere(ServerLevel l, Town t) {
        for (Rec r : t.recs) if (r.due > r.stage && loadedAt(l, r.pos)) return true;
        for (Scaffold f : t.scaffolds) if (f.due >= CityRepair.MENDED && loadedAt(l, f.pos)) return true;
        return false;
    }

    private static boolean journalReady(ServerLevel l) {
        int k = jSlot;
        if (loading != null) {
            if (!loading.isDone()) return false;
            CampaignRoadJournal got;
            try { got = loading.join(); } catch (Exception ex) { got = null; RadarAddonMod.LOGGER.warn("Campaign city {}: its journal could not be read for mending: {}", k, ex.toString()); }
            loading = null;
            if (got == null) { Town gone = TOWNS.remove(k); if (gone != null) { total -= gone.recs.size(); for (Scaffold f : gone.scaffolds) ORPHANS.add(f.pos); } jSlot = -1; dirty = true; return false; }   // nothing to tell the town's blocks by: not mended
            journal = CampaignCityBuild.adopt(k, got);
            return true;
        }
        CampaignRoadJournal mem = CampaignCityBuild.journalIfLoaded(k);
        if (mem != null) { journal = mem; return true; }
        int file = 100 + k;
        loading = CompletableFuture.supplyAsync(() -> {
            CampaignRoadJournal f = new CampaignRoadJournal(file);
            f.read(f.file(l.getServer()), false, new CampaignJournalPacer());
            return f;
        }, CampaignCityBuild.pool());
        return false;
    }

    private static void dropJournal() {
        if (loading != null) loading.cancel(true);
        loading = null;
        journal = null;
        jSlot = -1;
    }

    private static boolean loadedAt(ServerLevel l, long pos) {
        return l.getChunkSource().getChunkNow(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4) != null;
    }

    /** Puts a recorded block back if CityRepair.restore lets it (chunk loaded: checked by the caller). */
    private static boolean putBack(ServerLevel l, CampaignRoadJournal j, Rec r) {
        BlockPos p = BlockPos.of(r.pos);
        BlockState cur = l.getBlockState(p), want = Block.stateById(r.state);
        boolean empty = cur.isAir() || cur.getBlock() instanceof BaseFireBlock || cur.getBlock() instanceof LiquidBlock;
        String id = BuiltInRegistries.BLOCK.getKey(want.getBlock()).getPath();
        if (want.isAir() || !CityRepair.restore(r.state, j.placed.get(r.pos), empty, CityRepair.ground(id))) return false;
        return CampaignFarPreparation.setBlock(l, p, want, CampaignCityWork.FLAGS);
    }

    /** Ground due (CREW or later): put back, lowest first. */
    private static int ground(ServerLevel l, Town t, CampaignRoadJournal j, int budget, int[] counts) {
        List<Rec> due = new ArrayList<>();
        for (Rec r : t.recs) if (r.kind == CityRepair.GROUND && r.due >= CityRepair.CREW && r.stage < CityRepair.MENDED && loadedAt(l, r.pos)) due.add(r);
        due.sort(Comparator.comparingInt(r -> BlockPos.getY(r.pos)));
        for (Rec r : due) {
            if (budget <= 0) break;
            budget--;
            if (putBack(l, j, r)) counts[0]++;
            r.stage = CityRepair.MENDED;
        }
        return budget;
    }

    /** Buildings' damage due CREW: scaffolding beside it, a 16×16 column of chunks at a time, its chunk and neighbours loaded. */
    private static int scaffoldUp(ServerLevel l, Town t, int budget, int[] counts) {
        Map<Long, List<Rec>> groups = new HashMap<>();
        for (Rec r : t.recs)
            if (r.kind == CityRepair.BUILDING && r.due == CityRepair.CREW && r.stage < CityRepair.CREW)   // due MENDED already: no scaffolding, mended
                groups.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(BlockPos.getX(r.pos) >> 4, BlockPos.getZ(r.pos) >> 4), x -> new ArrayList<>()).add(r);
        CityRepair.World world = whole(l, t.at);
        BlockState scaffold = Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 0);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (var en : groups.entrySet()) {
            if (budget <= 0) break;
            int cx = net.minecraft.world.level.ChunkPos.getX(en.getKey()), cz = net.minecraft.world.level.ChunkPos.getZ(en.getKey());
            boolean all = true;
            for (int dx = -1; dx <= 1 && all; dx++) for (int dz = -1; dz <= 1 && all; dz++) all = l.getChunkSource().getChunkNow(cx + dx, cz + dz) != null;
            if (!all) continue;
            List<int[]> broken = new ArrayList<>();
            long newest = 0;
            for (Rec r : en.getValue()) { broken.add(new int[]{BlockPos.getX(r.pos), BlockPos.getY(r.pos), BlockPos.getZ(r.pos)}); newest = Math.max(newest, r.t); }
            int room = Math.min(CityRepair.SCAFFOLD_PER_CHUNK, Math.max(0, CityRepair.SCAFFOLD_PER_TOWN - columns(t)));
            for (int[] c : CityRepair.scaffold(world, broken, room)) {
                for (int y = c[2]; y <= c[3]; y++) {
                    m.set(c[0], y, c[1]);
                    if (!l.getBlockState(m).isAir() || !CampaignFarPreparation.setBlock(l, m, scaffold, CampaignCityWork.FLAGS)) break;
                    Scaffold f = new Scaffold();
                    f.pos = m.asLong(); f.t = newest; f.due = CityRepair.CREW;
                    t.scaffolds.add(f);
                    t.scaffoldAt.add(f.pos);
                    budget--;
                }
            }
            for (Rec r : en.getValue()) r.stage = CityRepair.CREW;
            counts[1] += en.getValue().size();
        }
        return budget;
    }

    /** Scaffold columns standing (a column: its blocks share x and z). */
    private static int columns(Town t) {
        Set<Long> cols = new HashSet<>();
        for (Scaffold f : t.scaffolds) cols.add(((long) BlockPos.getX(f.pos) << 32) | (BlockPos.getZ(f.pos) & 0xffffffffL));
        return cols.size();
    }

    /** Scaffolding due down (MENDED), top first, where its chunk is loaded and it is still scaffolding. */
    private static int scaffoldDown(ServerLevel l, Town t, int budget, int[] counts) {
        List<Scaffold> down = new ArrayList<>();
        for (Scaffold f : t.scaffolds) if (f.due >= CityRepair.MENDED && loadedAt(l, f.pos)) down.add(f);
        down.sort(Comparator.comparingInt((Scaffold f) -> -BlockPos.getY(f.pos)));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Set<Long> gone = new HashSet<>();
        for (Scaffold f : down) {
            if (budget <= 0) break;
            budget--;
            m.set(f.pos);
            if (l.getBlockState(m).is(Blocks.SCAFFOLDING)) { CampaignFarPreparation.setBlock(l, m, Blocks.AIR.defaultBlockState(), CampaignCityWork.FLAGS); counts[2]++; }
            gone.add(f.pos);
        }
        if (!gone.isEmpty()) { t.scaffolds.removeIf(f -> gone.contains(f.pos)); t.scaffoldAt.removeAll(gone); }
        return budget;
    }

    /** Buildings due MENDED: put back, lowest first, once no scaffold block due down stands in a loaded chunk (they come down first). */
    private static int buildings(ServerLevel l, Town t, CampaignRoadJournal j, int budget, int[] counts) {
        for (Scaffold f : t.scaffolds) if (f.due >= CityRepair.MENDED && loadedAt(l, f.pos)) return budget;
        List<Rec> due = new ArrayList<>();
        for (Rec r : t.recs) if (r.kind == CityRepair.BUILDING && r.due >= CityRepair.MENDED && r.stage < CityRepair.MENDED && loadedAt(l, r.pos)) due.add(r);
        due.sort(Comparator.comparingInt(r -> BlockPos.getY(r.pos)));
        for (Rec r : due) {
            if (budget <= 0) break;
            budget--;
            if (putBack(l, j, r)) counts[3]++;
            r.stage = CityRepair.MENDED;
        }
        return budget;
    }

    /** Scaffolding of towns undone or gone, where loaded and still scaffolding. */
    private static int orphans(ServerLevel l, int budget) {
        if (ORPHANS.isEmpty()) return 0;
        int used = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (var it = ORPHANS.iterator(); it.hasNext() && used < budget; ) {
            long pos = it.next();
            if (!loadedAt(l, pos)) continue;
            used++;
            m.set(pos);
            if (l.getBlockState(m).is(Blocks.SCAFFOLDING)) CampaignFarPreparation.setBlock(l, m, Blocks.AIR.defaultBlockState(), CampaignCityWork.FLAGS);
            it.remove();
            dirty = true;
        }
        return used;
    }

    // ------------------------------------------------------------------ command, status

    /**
     * /campaign cities mend &lt;city&gt; streets|all (OP, for testing without waiting): the town's damage is made due now as if 24
     * (streets) or 48 (all) Minecraft hours had passed with nobody near.
     */
    static String mend(ServerLevel l, int k, boolean all) {
        ensureLoaded(l.getServer());
        Town t = TOWNS.get(k);
        if (t == null) return "城 " + k + " 没有待修的损坏";
        byte stage = (byte) (all ? CityRepair.MENDED : CityRepair.CREW);
        int n = 0;
        for (Rec r : t.recs) if (r.due < stage) { r.due = stage; n++; }
        if (all) for (Scaffold f : t.scaffolds) f.due = CityRepair.MENDED;
        dirty = true;
        return "城 " + k + "：" + n + " 格损坏提前到" + (all ? "全部修好（拆脚手架）" : "修路面、搭脚手架") + "；区块加载着才会动手。" + status(k);
    }

    /** One town's damage for status lines: "" when none. */
    static String status(int k) {
        Town t = TOWNS.get(k);
        if (t == null || t.recs.isEmpty() && t.scaffolds.isEmpty()) return "";
        int ground = 0, building = 0;
        for (Rec r : t.recs) if (r.kind == CityRepair.GROUND) ground++; else building++;
        return " 待修：路面等 " + ground + " 格，房屋 " + building + " 格，脚手架 " + t.scaffolds.size() + " 格";
    }

    // ------------------------------------------------------------------ file

    private static Path file(MinecraftServer s) {
        return s.getWorldPath(LevelResource.ROOT).resolve("data").resolve("radaraddon_campaign_roads").resolve("city_repair.bin");
    }

    private static void ensureLoaded(MinecraftServer s) {
        if (loaded || s == null) return;
        loaded = true;
        Path f = file(s);
        if (!Files.exists(f)) return;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f)))) {
            int version;
            if (in.readInt() != MAGIC || (version = in.readInt()) < 1 || version > VERSION) throw new IOException("not a city repair file");
            int[] names = version >= 2 ? CampaignStateNames.read(in) : null;
            int towns = in.readInt();
            for (int i = 0; i < towns; i++) {
                int k = in.readInt();
                Town t = new Town();
                t.quiet = in.readLong();
                int n = in.readInt();
                for (int q = 0; q < n; q++) {
                    Rec r = new Rec();
                    r.pos = in.readLong(); r.t = in.readLong(); r.state = in.readInt(); r.kind = in.readByte(); r.stage = in.readByte(); r.due = in.readByte();
                    if (names != null) r.state = CampaignStateNames.at(names, r.state);
                    if (total < MAX && t.at.add(r.pos)) { t.recs.add(r); total++; }
                }
                int m = in.readInt();
                for (int q = 0; q < m; q++) {
                    Scaffold sc = new Scaffold();
                    sc.pos = in.readLong(); sc.t = in.readLong(); sc.due = in.readByte();
                    if (t.scaffoldAt.add(sc.pos)) t.scaffolds.add(sc);
                }
                if (k >= 0 && k < CampaignCityData.SLOTS) TOWNS.put(k, t);
            }
            int o = in.readInt();
            for (int q = 0; q < o; q++) ORPHANS.add(in.readLong());
            if (names == null) dirty = true;                       // JRN-1: an old file, read whole, written anew by name at the next save
        } catch (IOException | RuntimeException bad) {
            RadarAddonMod.LOGGER.warn("Campaign city repair file unreadable ({}); towns' damage before it will not be mended", bad.toString());
            TOWNS.clear(); ORPHANS.clear(); total = 0;
        }
    }

    /** On world save (CampaignCities.save). */
    static void save(ServerLevel l) {
        if (!dirty || !loaded) return;
        Path f = file(l.getServer());
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("city_repair.bin.tmp");
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(MAGIC); out.writeInt(VERSION);
                CampaignStateNames.Out names = new CampaignStateNames.Out();
                for (Town t : TOWNS.values()) for (Rec r : t.recs) names.index(r.state);
                names.write(out);
                out.writeInt(TOWNS.size());
                for (var en : TOWNS.entrySet()) {
                    Town t = en.getValue();
                    out.writeInt(en.getKey());
                    out.writeLong(t.quiet);
                    out.writeInt(t.recs.size());
                    for (Rec r : t.recs) { out.writeLong(r.pos); out.writeLong(r.t); out.writeInt(names.index(r.state)); out.writeByte(r.kind); out.writeByte(r.stage); out.writeByte(r.due); }
                    out.writeInt(t.scaffolds.size());
                    for (Scaffold sc : t.scaffolds) { out.writeLong(sc.pos); out.writeLong(sc.t); out.writeByte(sc.due); }
                }
                out.writeInt(ORPHANS.size());
                for (long p : ORPHANS) out.writeLong(p);
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (IOException ex) {
            RadarAddonMod.LOGGER.warn("Campaign city repair file not written: {}", ex.toString());
        }
    }

    /** Server stopped (CampaignCityBuild.clear). */
    static void clear() {
        TOWNS.clear();
        ORPHANS.clear();
        total = 0;
        loaded = false;
        dirty = false;
        dropJournal();
    }
}
