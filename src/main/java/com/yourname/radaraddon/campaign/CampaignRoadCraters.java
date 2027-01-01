package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadSection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * RD-3 round 9 (user 10-31: "一段时间后有施工痕迹 但是时间到了可以完全修复"): roads repair themselves after shelling. An explosion that
 * breaks blocks the roads placed leaves a crater record; after {@link #TRACE_AFTER} the road crew shows up - the hole in the
 * road is filled roughly (coarse dirt and gravel up to the pavement, ground roads only), warning posts with lanterns stand on the
 * verges either side, gravel and scaffolding lie beside it; after {@link #REPAIR_AFTER} the traces go and every section round the
 * crater is built again (only what is missing gets written; a section meeting a kept block is skipped, never marked blocked).
 * Craters live in world/data/radaraddon_campaign_roads/craters.bin (not the campaign SavedData), so a restart keeps the timers.
 * Every block written goes through the zone's road journal, so /campaign roads undo and rebuilds treat it like any road block.
 */
final class CampaignRoadCraters {
    static final long TRACE_AFTER = 20L * 30, REPAIR_AFTER = 20L * 60 * 8;
    /** VERSION 2 (JRN-1): the traces' states by name (CampaignStateNames); 1, their run-time numbers, still read (and written anew). */
    private static final int MAGIC = 0x52435254, VERSION = 2, MAX = 256, FLAGS = CampaignRoadBuilder.FLAGS;

    private static final class Crater {
        int zone, x, y, z, r, stage;
        long t0;
        final List<long[]> traces = new ArrayList<>();   // {pos, state id}
    }

    private static final List<Crater> LIST = new ArrayList<>();
    private static boolean loaded, dirty;

    private CampaignRoadCraters() {}

    /** Before an explosion breaks {@code blocks}: road blocks among them leave a crater to repair. */
    static void explosion(ServerLevel l, Vec3 at, List<BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty() || at == null || !Double.isFinite(at.lengthSqr())) return;
        ensureLoaded(l.getServer());
        int[] perZone = new int[CampaignRoads.ZONES];
        double r = 0;
        int hits = 0;
        for (BlockPos p : blocks) {
            int z = CampaignRoads.roadZone(p, l.getBlockState(p));
            if (z < 0) continue;
            perZone[z]++;
            hits++;
            r = Math.max(r, Math.hypot(p.getX() + 0.5 - at.x, p.getZ() + 0.5 - at.z));
        }
        if (hits == 0) return;
        int zone = 0;
        for (int z = 1; z < perZone.length; z++) if (perZone[z] > perZone[zone]) zone = z;
        int cx = (int) Math.floor(at.x), cy = (int) Math.floor(at.y), cz = (int) Math.floor(at.z), cr = (int) Math.min(12, Math.ceil(r) + 1);
        long now = l.getGameTime();
        for (Crater c : LIST)
            if (c.zone == zone && Math.hypot(c.x - cx, c.z - cz) <= c.r + cr) {   // the same stretch shelled again: one bigger crater, clock restarts
                int nr = (int) Math.min(16, Math.max(c.r, Math.hypot(c.x - cx, c.z - cz) + cr));
                c.r = nr;
                c.t0 = now;
                dirty = true;
                return;
            }
        if (LIST.size() >= MAX) return;
        Crater c = new Crater();
        c.zone = zone; c.x = cx; c.y = cy; c.z = cz; c.r = cr; c.t0 = now;
        LIST.add(c);
        dirty = true;
    }

    /** Once a second from CampaignRoads.tick. */
    static void tick(ServerLevel l, CampaignRoadData rd, long now) {
        ensureLoaded(l.getServer());
        if (LIST.isEmpty()) return;
        for (int k = LIST.size() - 1; k >= 0; k--) {
            Crater c = LIST.get(k);
            RoadGraph g = c.zone >= 0 && c.zone < CampaignRoads.ZONES ? rd.graphs[c.zone] : null;
            if (g == null || CampaignRoads.undoing(c.zone)) { LIST.remove(k); dirty = true; continue; }
            if (!loaded(l, c)) continue;
            if (c.stage == 0 && now - c.t0 >= TRACE_AFTER) { traces(l, g, c); c.stage = 1; dirty = true; }
            else if (c.stage == 1 && now - c.t0 >= REPAIR_AFTER) { repair(l, g, c); LIST.remove(k); dirty = true; }
        }
    }

    private static boolean loaded(ServerLevel l, Crater c) {
        int r = c.r + 12;
        for (int x = (c.x - r) >> 4; x <= (c.x + r) >> 4; x++) for (int z = (c.z - r) >> 4; z <= (c.z + r) >> 4; z++) if (l.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    /** {edge, sample} of the centerline sample nearest the crater within reach, or null. */
    private static int[] nearest(CampaignRoadBuilder b, RoadGraph g, Crater c) {
        int[] best = null;
        double bd = c.r + 6;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = b.line(e);
            for (int i = 0; i < line.n; i++) {
                double d = Math.hypot(line.x[i] - c.x, line.z[i] - c.z);
                if (d < bd && RoadKind.built(line.kind[i])) { bd = d; best = new int[]{e.id, i}; }
            }
        }
        return best;
    }

    private static void traces(ServerLevel l, RoadGraph g, Crater c) {
        CampaignRoadBuilder b = CampaignRoads.builder(c.zone);
        CampaignRoadJournal j = CampaignRoads.journal(l, c.zone);
        int[] at = nearest(b, g, c);
        if (at == null) return;
        RoadEdge e = g.edge(at[0]);
        RoadLine line = b.line(e);
        int i = at[1], y = line.y[i];
        boolean ground = !RoadKind.elevated(line.kind[i]);
        double nx = -line.dz[i], nz = line.dx[i];
        int hard = CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // rough fill of the hole in a ground road: coarse dirt and gravel up to the pavement (at most 6 deep)
        if (ground)
            for (int dx = -c.r; dx <= c.r; dx++)
                for (int dz = -c.r; dz <= c.r; dz++) {
                    int x = c.x + dx, z = c.z + dz;
                    if (dx * dx + dz * dz > c.r * c.r || Math.abs((x - line.x[i]) * nx + (z - line.z[i]) * nz) > hard + 0.5) continue;
                    int top = y - 2;
                    while (top >= y - 7 && l.getBlockState(p.set(x, top, z)).isAir()) top--;
                    if (top < y - 7) continue;
                    for (int yy = top + 1; yy <= y - 1; yy++)
                        write(l, j, c, p.set(x, yy, z), (CampaignRoadStyle.hash(x, yy, z) % 3 == 0 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState(), false);
                }
        // warning posts (wall + lantern) on both verges either side of the crater, gravel heaps and scaffolding beside it
        int lat = hard + 1;
        for (int s = -1; s <= 1; s += 2)
            for (int side = -1; side <= 1; side += 2) {
                int si = Math.max(0, Math.min(line.n - 1, i + s * (c.r + 2)));
                int x = (int) Math.round(line.x[si] - line.dz[si] * side * lat), z = (int) Math.round(line.z[si] + line.dx[si] * side * lat), py = line.y[si];
                if (write(l, j, c, p.set(x, py, z), Blocks.COBBLESTONE_WALL.defaultBlockState(), true))
                    write(l, j, c, p.set(x, py + 1, z), Blocks.LANTERN.defaultBlockState(), true, false);
            }
        int gx = (int) Math.round(line.x[i] + nx * (lat + 1)), gz = (int) Math.round(line.z[i] + nz * (lat + 1));
        if (write(l, j, c, p.set(gx, y, gz), Blocks.GRAVEL.defaultBlockState(), true)) write(l, j, c, p.set(gx, y + 1, gz), Blocks.GRAVEL.defaultBlockState(), true, false);
        int gx2 = (int) Math.round(line.x[i] + nx * (lat + 2)), gz2 = (int) Math.round(line.z[i] + nz * (lat + 2));
        write(l, j, c, p.set(gx2, y, gz2), Blocks.COARSE_DIRT.defaultBlockState(), true);
        int sx = (int) Math.round(line.x[i] - nx * (lat + 1)), sz = (int) Math.round(line.z[i] - nz * (lat + 1));
        BlockState scaffold = Blocks.SCAFFOLDING.defaultBlockState().setValue(net.minecraft.world.level.block.ScaffoldingBlock.DISTANCE, 0);
        if (write(l, j, c, p.set(sx, y, sz), scaffold, true)) write(l, j, c, p.set(sx, y + 1, sz), scaffold, true, false);
        RadarAddonMod.LOGGER.info("Campaign roads: road crew at a crater near {},{} (zone {}), repaired in {} s", c.x, c.z, c.zone, (REPAIR_AFTER - TRACE_AFTER) / 20);
    }

    /** Writes into air only (and on solid ground for a trace that stands on it); a trace is remembered to be taken away again. */
    private static boolean write(ServerLevel l, CampaignRoadJournal j, Crater c, BlockPos.MutableBlockPos p, BlockState want, boolean trace) {
        return write(l, j, c, p, want, trace, trace);
    }

    private static boolean write(ServerLevel l, CampaignRoadJournal j, Crater c, BlockPos.MutableBlockPos p, BlockState want, boolean trace, boolean onGround) {
        BlockState cur = l.getBlockState(p);
        if (!cur.isAir() || CampaignProtection.locked(l, p)) return false;
        if (onGround && !l.getBlockState(p.below()).isFaceSturdy(l, p.below(), net.minecraft.core.Direction.UP)) return false;
        BlockPos at = p.immutable();
        j.note(at, cur, want);
        if (!CampaignFarPreparation.roadBlock(l, at, want, FLAGS)) return false;
        if (trace) c.traces.add(new long[]{at.asLong(), Block.getId(want)});
        return true;
    }

    private static void repair(ServerLevel l, RoadGraph g, Crater c) {
        CampaignRoadBuilder b = CampaignRoads.builder(c.zone);
        CampaignRoadJournal j = CampaignRoads.journal(l, c.zone);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int k = c.traces.size() - 1; k >= 0; k--) {   // top blocks first
            long[] t = c.traces.get(k);
            p.set(t[0]);
            BlockState cur = l.getBlockState(p);
            if (Block.getId(cur) != (int) t[1]) continue;   // somebody took or changed it: theirs now
            BlockPos at = p.immutable();
            j.note(at, cur, Blocks.AIR.defaultBlockState());
            CampaignFarPreparation.roadBlock(l, at, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        int reach = c.r + CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders() + 3, n = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = b.line(e);
            int last = -1;
            for (int i = 0; i < line.n; i++) {
                if (Math.abs(line.x[i] - c.x) > reach || Math.abs(line.z[i] - c.z) > reach || Math.hypot(line.x[i] - c.x, line.z[i] - c.z) > reach) continue;
                int sec = i / RoadSection.SECTION;
                if (sec != last) { b.repair(e.id, sec); last = sec; n++; }
            }
        }
        RadarAddonMod.LOGGER.info("Campaign roads: crater near {},{} (zone {}) repaired, {} sections rebuilt", c.x, c.z, c.zone, n);
    }

    // ---- persistence (world/data/radaraddon_campaign_roads/craters.bin)

    private static Path file(MinecraftServer server) {
        return CampaignRoadJournal.dir(server).resolve("craters.bin");
    }

    private static void ensureLoaded(MinecraftServer server) {
        if (loaded || server == null) return;
        loaded = true;
        LIST.clear();
        Path f = file(server);
        if (!Files.exists(f)) return;
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(f)))) {
            int version;
            if (in.readInt() != MAGIC || (version = in.readInt()) < 1 || version > VERSION) return;
            int[] names = version >= 2 ? CampaignStateNames.read(in) : null;
            int n = Math.min(MAX, in.readInt());
            for (int k = 0; k < n; k++) {
                Crater c = new Crater();
                c.zone = in.readInt(); c.x = in.readInt(); c.y = in.readInt(); c.z = in.readInt(); c.r = in.readInt(); c.stage = in.readInt(); c.t0 = in.readLong();
                int t = Math.min(64, in.readInt());
                for (int q = 0; q < t; q++) { long pos = in.readLong(); int st = in.readInt(); c.traces.add(new long[]{pos, names == null ? st : CampaignStateNames.at(names, st)}); }
                LIST.add(c);
            }
            if (names == null) dirty = true;                       // JRN-1: an old file, read whole, written anew by name at the next save
        } catch (IOException | RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("Campaign roads: crater list unreadable, starting empty ({})", ex.toString());
            LIST.clear();
        }
    }

    static void save(MinecraftServer server) {
        if (!loaded || !dirty || server == null) return;
        Path f = file(server);
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("craters.bin.tmp");
            try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(MAGIC); out.writeInt(VERSION);
                CampaignStateNames.Out names = new CampaignStateNames.Out();
                for (Crater c : LIST) for (int q = 0; q < Math.min(64, c.traces.size()); q++) names.index((int) c.traces.get(q)[1]);
                names.write(out);
                out.writeInt(LIST.size());
                for (Crater c : LIST) {
                    out.writeInt(c.zone); out.writeInt(c.x); out.writeInt(c.y); out.writeInt(c.z); out.writeInt(c.r); out.writeInt(c.stage); out.writeLong(c.t0);
                    int t = Math.min(64, c.traces.size());
                    out.writeInt(t);
                    for (int q = 0; q < t; q++) { out.writeLong(c.traces.get(q)[0]); out.writeInt(names.index((int) c.traces.get(q)[1])); }
                }
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (IOException ex) {
            RadarAddonMod.LOGGER.warn("Campaign roads: crater list not saved ({})", ex.toString());
        }
    }

    static void clear() {
        LIST.clear();
        loaded = false;
        dirty = false;
    }
}
