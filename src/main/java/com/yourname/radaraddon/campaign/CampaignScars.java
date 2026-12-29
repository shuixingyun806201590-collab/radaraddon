package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.debug.CombatPerfProbe;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import com.yourname.radaraddon.world.FlightWorkPressure;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Campaign terrain repair (user 10-22: "这种地形被完全摧毁了还会在原地刷吗 要不加个和沉船残骸一样的地形复原？"), the same idea as the
 * wreck sites: remember the first state of every block the campaign changed at a node (pad clearing, foundations, components)
 * and every block weapons broke within {@link #AREA} blocks of its components, then put those back - the whole site when the
 * node is destroyed and moves elsewhere ({@link #retire}), a component's surroundings when it is rebuilt in place
 * ({@link #healAround}). Only loaded chunks are written, a budget per tick, lowest blocks first; a cell is put back only when it
 * is now air, fluid, fire, a campaign block / wreck, or still what the campaign put there - anything else a player changed stays.
 * Journals live in world/data/radaraddon_campaign_scars, not in the campaign SavedData.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class CampaignScars {
    static final int AREA = 32, CAP = 400_000, BUDGET = 3000, HEAL_RADIUS = 14;
    /** VERSION 2 (JRN-1): the states by name (CampaignStateNames); 1, their run-time numbers, still read (and written anew). */
    private static final int MAGIC = 0x52435343, VERSION = 2;
    private static final Map<Integer, CampaignScar> SCARS = new HashMap<>();
    private static final Long2ObjectLinkedOpenHashMap<CampaignScarBatch> QUEUE = new Long2ObjectLinkedOpenHashMap<>();
    /** node, x, z of every standing (or not yet replaced) fixed component of a placed node. */
    private static int[] areas = new int[0];
    private static boolean loaded, queueDirty, tanksChecked;

    private CampaignScars() {}

    private static boolean live(ServerLevel l) { return l != null && l.dimension() == Level.OVERWORLD && CampaignProtection.active(l); }

    /** The campaign is about to change this block of its node: remember what it was (first change only). */
    static void notePrior(ServerLevel l, int node, BlockPos p, BlockState state) {
        if (!live(l)) return;
        ensureLoaded(l);
        record(node, p, state);
    }

    private static void record(int node, BlockPos p, BlockState state) {
        CampaignScar s = SCARS.computeIfAbsent(node, CampaignScar::new);
        if (s.prior.size() >= CAP) { s.capped = true; return; }
        if (s.prior.putIfAbsent(p.asLong(), Block.getId(state)) == -1) s.dirty = true;
    }

    /** What the campaign wrote at this block (a later repair may remove it). */
    static void notePlaced(ServerLevel l, int node, BlockPos p, BlockState state) {
        if (!live(l)) return;
        CampaignScar s = SCARS.computeIfAbsent(node, CampaignScar::new);
        s.placed.put(p.asLong(), Block.getId(state));
        s.dirty = true;
    }

    /** Wilderness repairs must not compete with a standing, relocating or already retired node.
     * QUEUE is keyed by chunk. Leave that whole chunk to its pending site repair until it drains. */
    public static boolean reserved(ServerLevel l, BlockPos p) {
        if (l.dimension() != Level.OVERWORLD) return false;
        if (!loaded && live(l)) refreshAreas(l);
        int x = p.getX(), z = p.getZ();
        if (QUEUE.containsKey(ChunkPos.asLong(x >> 4, z >> 4))) return true;
        for (int i = 0; i < areas.length; i += 3)
            if (Math.abs(areas[i + 1] - x) <= AREA && Math.abs(areas[i + 2] - z) <= AREA) return true;
        long key = p.asLong();
        for (CampaignScar scar : SCARS.values())
            if (scar.prior.containsKey(key) || scar.placed.containsKey(key)) return true;
        return false;
    }

    /** A weapon is about to break this world block: remembered when it lies at a campaign node. */
    public static void noteBreak(ServerLevel l, BlockPos p, BlockState state) {
        if (areas.length == 0 || state == null || state.isAir() || l == null || l.dimension() != Level.OVERWORLD) return;
        if (CampaignVillages.owns(l,p)) return; // scenery destruction is permanent, not a weapon-pad crater
        int x = p.getX(), z = p.getZ();
        for (int i = 0; i < areas.length; i += 3) {
            if (Math.abs(areas[i + 1] - x) > AREA || Math.abs(areas[i + 2] - z) > AREA) continue;
            record(areas[i], p, state);   // areas are only filled for a live campaign overworld, already loaded
            return;
        }
    }

    /** One pass over recorded placements, never a radius search in the world. A tank may already
     * have been destroyed, pruned or converted to a mobile hull, leaving just the journaled pad. */
    static void removeStaticTanks(ServerLevel l, CampaignSavedData d) {
        if (tanksChecked || !live(l)) return;
        ensureLoaded(l);
        for (CampaignNode node : d.nodes.values()) {
            var scar = SCARS.get(node.id);
            var rows = node.blocks.entrySet().iterator();
            while (rows.hasNext()) {
                var row = rows.next();
                CampaignUnit u = d.units.get(row.getValue());
                if (!CampaignVehicles.nodeTank(u) || u.node != node.id) continue;
                long key = row.getKey().asLong();
                // Without a placement journal the owner identifies only the vehicle, never its foundation.
                if (scar == null || !tankState(scar.placed.get(key))) {
                    int vehicle = Block.getId(com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_T72.get().defaultBlockState());
                    enqueue(key, Block.getId(Blocks.AIR.defaultBlockState()), vehicle);
                }
                rows.remove();
                d.setDirty();
            }
        }
        for (CampaignScar scar : SCARS.values()) {
            var roots = new it.unimi.dsi.fastutil.longs.LongArrayList();
            for (Long2IntMap.Entry e : scar.placed.long2IntEntrySet())
                if (tankState(e.getIntValue())) roots.add(e.getLongKey());
            for (int i=0; i<roots.size(); i++) {
                BlockPos root = BlockPos.of(roots.getLong(i));
                restoreTankPad(scar, root);
            }
        }
        tanksChecked = true;
    }

    private static boolean tankState(int state) {
        return state >= 0 && Block.stateById(state).getBlock() instanceof CampaignVehicleBlock b && b.kind == CampaignKind.T72;
    }

    private static void restoreTankPad(CampaignScar scar, BlockPos root) {
        long key = root.asLong();
        if (!tankState(scar.placed.get(key))) return;
        int before = scar.prior.remove(key);
        if (before < 0 || tankState(before)) before = Block.getId(Blocks.AIR.defaultBlockState());
        enqueue(key, before, scar.placed.remove(key));
        scar.dirty = true;
        for (BlockPos p : BlockPos.betweenClosed(root.offset(-3,-CampaignBases.FOUNDATION_DEPTH,-3),root.offset(3,-1,3))) {
            long cell = p.asLong();
            int placed = scar.placed.get(cell);
            if (placed < 0 || !Block.stateById(placed).is(Blocks.STONE_BRICKS) || scar.prior.get(cell)<0) continue;
            enqueue(cell, scar.prior.remove(cell), scar.placed.remove(cell));
        }
    }

    /** The node leaves this site (destroyed and rebuilt elsewhere, or reset): put the whole site back. */
    static void retire(ServerLevel l, int node) {
        if (!live(l)) return;
        ensureLoaded(l);
        CampaignScar s = SCARS.remove(node);
        if (s == null) return;
        for (Long2IntMap.Entry e : s.prior.long2IntEntrySet()) enqueue(e.getLongKey(), e.getIntValue(), s.placed.get(e.getLongKey()));
        deleteFile(l, node);
    }

    /** A destroyed component is rebuilt in place: fill the craters around it first, leaving the other pads alone. */
    static void healAround(ServerLevel l, CampaignSavedData d, CampaignNode n, CampaignUnit rebuilt) {
        if (!live(l)) return;
        ensureLoaded(l);
        CampaignScar s = SCARS.get(n.id);
        if (s == null || s.prior.isEmpty()) return;
        int cx = (int) Math.floor(rebuilt.pos.x), cz = (int) Math.floor(rebuilt.pos.z);
        IntArrayList keep = new IntArrayList();   // x, z, half-size of the pads still standing
        for (CampaignUnit u : d.units.values()) {
            if (u.node != n.id || u.kind.mobile() || u.retired || !u.alive() || u == rebuilt) continue;
            keep.add((int) Math.floor(u.pos.x)); keep.add((int) Math.floor(u.pos.z)); keep.add(u.kind == CampaignKind.RADAR ? 9 : 7);
        }
        var it = s.prior.long2IntEntrySet().iterator();
        while (it.hasNext()) {
            Long2IntMap.Entry e = it.next();
            long key = e.getLongKey();
            int x = BlockPos.getX(key), z = BlockPos.getZ(key);
            if (Math.abs(x - cx) > HEAL_RADIUS || Math.abs(z - cz) > HEAL_RADIUS || NodeSites.reserved(n,x,z)) continue;
            boolean pad = false;
            for (int i = 0; i < keep.size() && !pad; i += 3) pad = Math.abs(x - keep.getInt(i)) <= keep.getInt(i + 2) && Math.abs(z - keep.getInt(i + 1)) <= keep.getInt(i + 2);
            if (pad) continue;
            enqueue(key, e.getIntValue(), s.placed.remove(key));
            it.remove();
            s.dirty = true;
        }
    }

    private static void enqueue(long key, int prior, int placed) {
        long chunk = ChunkPos.asLong(BlockPos.getX(key) >> 4, BlockPos.getZ(key) >> 4);
        CampaignScarBatch b = QUEUE.get(chunk);
        if (b == null) QUEUE.put(chunk, b = new CampaignScarBatch());
        b.add(key, prior, placed);
        queueDirty = true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        long now = l.getGameTime();
        if (now % 40 == 0) refreshAreas(l);
        if (now % 5 != 0 || QUEUE.isEmpty() || !live(l)) return;
        // setBlock(UPDATE_CLIENTS) still sends shape updates across chunk borders.
        // Never load a missing neighbour just to repair an off-screen site.
        long started = CombatPerfProbe.start();
        int checked = 0, skipped = 0;
        int tier = FlightWorkPressure.level();
        int budget = tier >= 2 ? 96 : tier == 1 ? 512 : BUDGET;
        long deadline = System.nanoTime() + (tier >= 2 ? 500_000L : tier == 1 ? 1_000_000L : 2_500_000L);
        int visits = Math.min(QUEUE.size(), 96);
        while (visits-- > 0 && budget > 0 && System.nanoTime() - deadline < 0) {
            long chunk = QUEUE.firstLongKey();
            CampaignScarBatch batch = QUEUE.getAndMoveToLast(chunk);
            int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
            if (!ready(l, x, z)) { skipped++; continue; }
            int used = apply(l, batch, Math.min(512, budget), deadline);
            budget -= used;
            checked += used;
            if (batch.remaining() == 0) QUEUE.remove(chunk);
            if (used > 0) queueDirty = true;
        }
        if (started != 0L) {
            CombatPerfProbe.add(CombatPerfProbe.SCAR_VISITS, checked);
            CombatPerfProbe.add(CombatPerfProbe.SCAR_NOT_READY, skipped);
            CombatPerfProbe.end(CombatPerfProbe.SCAR_NS, started);
        }
    }

    private static boolean ready(ServerLevel l, int x, int z) {
        var source = l.getChunkSource();
        if (source.getChunkNow(x, z) == null) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if ((dx != 0 || dz != 0) && source.getChunkNow(x + dx, z + dz) == null) return false;
        }
        return true;
    }

    /** Lowest blocks first. A single expensive update can exhaust the time slice. */
    private static int apply(ServerLevel l, CampaignScarBatch b, int limit, long deadline) {
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (n < limit && b.remaining() > 0 && System.nanoTime() - deadline < 0) {
            int k = b.take();
            n++;
            p.set(b.pos.getLong(k));
            if (CampaignVillages.owns(l,p)) continue; // old queued scars cannot erase/recreate a later village plot
            BlockState want = Block.stateById(b.prior.getInt(k)), cur = l.getBlockState(p);
            int placed = b.placed.getInt(k);
            if (tankState(placed) && !tankState(Block.getId(cur))) continue;
            if (placed >= 0 && Block.stateById(placed).is(Blocks.STONE_BRICKS)
                    && !cur.is(Blocks.STONE_BRICKS) && !cur.isAir() && cur.getFluidState().isEmpty() && !cur.is(BlockTags.FIRE)) continue;
            if (want == null || cur == want || !replaceable(cur, placed)) continue;
            l.setBlock(p, want, Block.UPDATE_CLIENTS);
        }
        return n;
    }

    private static boolean replaceable(BlockState cur, int placed) {
        if (cur.isAir() || !cur.getFluidState().isEmpty() || cur.is(BlockTags.FIRE)) return true;
        if (cur.getBlock() instanceof CampaignVehicleBlock || cur.getBlock() instanceof com.yourname.radaraddon.fleet.FleetPartBlock
                || cur.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) return true;
        if (placed == -1) return false;
        BlockState mine = Block.stateById(placed);
        return mine != null && mine.getBlock() == cur.getBlock();
    }

    private static void refreshAreas(ServerLevel l) {
        if (!live(l)) { areas = new int[0]; return; }
        ensureLoaded(l);
        CampaignSavedData d = CampaignSavedData.get(l);
        IntArrayList out = new IntArrayList();
        for (CampaignUnit u : d.units.values()) {
            if (u.kind.mobile() || u.retired) continue;
            CampaignNode n = d.nodes.get(u.node);
            if (n == null || !n.placed) continue;
            out.add(n.id); out.add((int) Math.floor(u.pos.x)); out.add((int) Math.floor(u.pos.z));
        }
        areas = out.toIntArray();
    }

    /* ---------------- files: world/data/radaraddon_campaign_scars ---------------- */

    private static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("radaraddon_campaign_scars");
    }

    private static void ensureLoaded(ServerLevel l) {
        if (loaded) return;
        loaded = true;
        boolean oldQueue = false;
        Path dir = dir(l.getServer());
        if (!Files.isDirectory(dir)) return;
        try (var files = Files.list(dir)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String name = f.getFileName().toString();
                try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f)))) {
                    int version;
                    if (in.readInt() != MAGIC || (version = in.readInt()) < 1 || version > VERSION) continue;
                    int[] names = version >= 2 ? CampaignStateNames.read(in) : null;
                    if (name.equals("queue.bin")) {
                        int count = in.readInt();
                        for (int i = 0; i < count; i++) { long k = in.readLong(); int a = in.readInt(), b = in.readInt(); enqueue(k, state(names, a), state(names, b)); }
                        if (names == null) oldQueue = true;                // JRN-1: written anew by name at the next save
                    } else if (name.startsWith("node-")) {
                        CampaignScar s = new CampaignScar(in.readInt());
                        s.capped = in.readBoolean();
                        int a = in.readInt();
                        for (int i = 0; i < a; i++) { long k = in.readLong(); s.prior.put(k, state(names, in.readInt())); }
                        int b = in.readInt();
                        for (int i = 0; i < b; i++) { long k = in.readLong(); s.placed.put(k, state(names, in.readInt())); }
                        if (names == null) s.dirty = true;
                        SCARS.put(s.node, s);
                    }
                } catch (IOException ex) {
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign scar file {} unreadable: {}", name, ex.toString());
                }
            }
        } catch (IOException ex) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign scars not loaded: {}", ex.toString());
        }
        queueDirty = oldQueue;
    }

    @SubscribeEvent
    public static void save(LevelEvent.Save e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD || !loaded) return;
        Path dir = dir(l.getServer());
        try {
            Files.createDirectories(dir);
            for (CampaignScar s : SCARS.values()) {
                if (!s.dirty) continue;
                try (DataOutputStream out = open(dir.resolve("node-" + s.node + ".bin"))) {
                    CampaignStateNames.Out names = new CampaignStateNames.Out();
                    for (Long2IntMap.Entry en : s.prior.long2IntEntrySet()) names.index(en.getIntValue());
                    for (Long2IntMap.Entry en : s.placed.long2IntEntrySet()) names.index(en.getIntValue());
                    names.write(out);
                    out.writeInt(s.node);
                    out.writeBoolean(s.capped);
                    out.writeInt(s.prior.size());
                    for (Long2IntMap.Entry en : s.prior.long2IntEntrySet()) { out.writeLong(en.getLongKey()); out.writeInt(names.index(en.getIntValue())); }
                    out.writeInt(s.placed.size());
                    for (Long2IntMap.Entry en : s.placed.long2IntEntrySet()) { out.writeLong(en.getLongKey()); out.writeInt(names.index(en.getIntValue())); }
                }
                s.dirty = false;
            }
            if (queueDirty) {
                int count = 0;
                for (CampaignScarBatch b : QUEUE.values()) count += b.remaining();
                try (DataOutputStream out = open(dir.resolve("queue.bin"))) {
                    CampaignStateNames.Out names = new CampaignStateNames.Out();
                    for (CampaignScarBatch b : QUEUE.values())
                        for (int i = 0; i < b.pos.size(); i++) if (b.outstanding(i)) { names.index(b.prior.getInt(i)); names.index(b.placed.getInt(i)); }
                    names.write(out);
                    out.writeInt(count);
                    for (CampaignScarBatch b : QUEUE.values())
                        for (int i = 0; i < b.pos.size(); i++) if (b.outstanding(i)) { out.writeLong(b.pos.getLong(i)); out.writeInt(names.index(b.prior.getInt(i))); out.writeInt(names.index(b.placed.getInt(i))); }
                }
                queueDirty = false;
            }
        } catch (IOException ex) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign scars not saved: {}", ex.toString());
        }
    }

    /** A state as a file of {@code names} holds it (null: an old file, the run-time number itself). */
    private static int state(int[] names, int v) throws IOException {
        return names == null ? v : CampaignStateNames.at(names, v);
    }

    private static DataOutputStream open(Path f) throws IOException {
        DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(f)));
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        return out;
    }

    private static void deleteFile(ServerLevel l, int node) {
        try { Files.deleteIfExists(dir(l.getServer()).resolve("node-" + node + ".bin")); } catch (IOException ignored) {}
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        SCARS.clear();
        QUEUE.clear();
        areas = new int[0];
        loaded = queueDirty = tanksChecked = false;
    }

    /** /campaign debug line. */
    static String status() {
        int journal = 0, queued = 0;
        for (CampaignScar s : SCARS.values()) journal += s.prior.size();
        for (CampaignScarBatch b : QUEUE.values()) queued += b.remaining();
        return "地形记录 " + journal + " 格（" + SCARS.size() + " 个节点），待复原 " + queued + " 格 / " + QUEUE.size() + " 区块";
    }
}
