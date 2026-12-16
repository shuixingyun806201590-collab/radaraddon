package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/** Resumable revision-3 compound planning. Only a completed protected plan is appended to the original site journal. */
final class CampaignVillageFarJob {
    static final int MAX_STEPS = 2_000_000, MAX_TEMPLATE_BLOCKS = 262_144, MAX_SITE_WRITES = 262_144;
    static final long SLICE_NANOS = 500_000L;
    static final int SLICE_STEPS = 128, WAIT_TICKS = 200;
    private static final int START = 0, ROAD = 1, PLOTS = 2, ROUTES = 3, GATE = 4, EXTERNAL_ROAD = 5,
            EXTERNAL_PATH = 6, MODULE = 7, FOUNDATION = 8, TEMPLATE = 9, JOURNAL = 10, MERGE = 11;
    final ServerLevel level;
    final CampaignVillageSite site;
    final CampaignVillageAccess access;
    final long anchor;
    final int node, initialSlot;
    private final CampaignClusterPlan layout;
    private final CampaignVillageTemplateSource source;
    private final Map<String, CampaignVillageTemplate> templates = new HashMap<>();
    private final Map<CampaignClusterPiece, Integer> floors = new java.util.LinkedHashMap<>();
    private final CampaignVillagePlan plan = new CampaignVillagePlan(), external = new CampaignVillagePlan();
    private final Set<BlockPos> paths = new HashSet<>(), externalPaths = new HashSet<>();
    private final List<CampaignVillageWrite> journal = new ArrayList<>();
    private CampaignVillageSite transform;
    private CampaignVillageTemplateLoad loading;
    private String loadingId;
    private CampaignVillagePlot plot;
    private CampaignVillagePath path;
    private CampaignVillageRoadSearch road;
    private CampaignVillageTemplate template;
    private CampaignClusterPiece piece;
    private List<CampaignClusterPiece> routePieces;
    private Iterator<Map.Entry<BlockPos, BlockState>> entries;
    private BlockPos gate, routeStart;
    private int phase, pieceAt, routeAt, waypoint, x, z, y, blockAt, steps, templateBlocks;
    private long lastProgress;
    private boolean selecting, pendingLink, done;

    CampaignVillageFarJob(ServerLevel level, CampaignSavedData campaign, CampaignVillageData data, CampaignNode node, CampaignVillageSite site) {
        this(level, campaign, data, node, site, id -> new CampaignVillageTemplateLoad(level, id));
    }

    CampaignVillageFarJob(ServerLevel level, CampaignSavedData campaign, CampaignVillageData data, CampaignNode node, CampaignVillageSite site,
                          CampaignVillageTemplateSource source) {
        this.source = source;
        this.level = level; this.site = site; this.node = node.id; anchor = site.anchor; initialSlot = site.slot;
        layout = CampaignVillageClusters.plan(site.type, site.layoutSeed);
        access = new CampaignVillageAccess(level, campaign, data, UUID.randomUUID());
        lastProgress = campaign.clock;
    }

    boolean done() { return done; }
    boolean valid(CampaignNode current) {
        return current != null && !current.disabled && !current.placing && BlockPos.containing(current.pos).asLong() == anchor
                && site.slot == initialSlot && site.cursor >= site.writes.size() && !site.compacted;
    }

    void tick(CampaignSavedData campaign, CampaignVillageData data, CampaignNode current) {
        tick(campaign, data, current, SLICE_STEPS, SLICE_NANOS);
    }

    boolean tick(CampaignSavedData campaign, CampaignVillageData data, CampaignNode current, int limit, long nanos) {
        long started = System.nanoTime(); int count = 0;
        try {
            while (!done && count < limit && (count == 0 || System.nanoTime() - started < nanos)) {
                if (steps >= MAX_STEPS) throw new IllegalStateException("village planning step bound");
                if (!step(campaign, data, current)) break;
                count++; steps++; lastProgress = campaign.clock;
            }
            if (!done && campaign.clock - lastProgress >= WAIT_TICKS) defer(campaign, data, 100);
        } catch (Exception failure) {
            defer(campaign, data, 1200);
            RadarAddonMod.LOGGER.warn("Native DH village preparation for node {} paused", node, failure);
        }
        if (done) close();
        return done || count > 0;
    }

    private boolean step(CampaignSavedData campaign, CampaignVillageData data, CampaignNode current) throws Exception {
        switch (phase) {
            case START -> {
                if (!site.combinationKey.isEmpty() && !site.combinationKey.equals(layout.key())) { defer(campaign, data, 1200); return true; }
                if (site.slot >= layout.pieces().size()) { done = true; return true; }
                selecting = !site.clusterChosen;
                if (!selecting) { transform = site; phase = MODULE; return true; }
                int[] offset = CampaignVillageClusters.offset(site.layoutSeed, site.attempt);
                transform = new CampaignVillageSite();
                transform.clusterX = (int) Math.floor(current.pos.x) + offset[0];
                transform.clusterZ = (int) Math.floor(current.pos.z) + offset[1];
                road = new CampaignVillageRoadSearch(level, current.zone, transform.clusterX, transform.clusterZ);
                phase = ROAD; return true;
            }
            case ROAD -> {
                if (!road.done) return road.step(level);
                int[] target = road.result();
                if (campaign.config.get("roads") > 0 && (target == null || CampaignRoadQuery.builtClass(level, target[0], target[2]) != CampaignRoadQuery.ROAD)) {
                    if (site.roadWait < 0) site.roadWait = campaign.clock;
                    if (campaign.clock - site.roadWait < CampaignVillages.ROAD_WAIT_TICKS) { defer(campaign, data, 100); return true; }
                    target = null;
                }
                transform.clusterQuarter = CampaignVillageLayout.facing((target == null ? (int) current.pos.x : target[0]) - transform.clusterX,
                        (target == null ? (int) current.pos.z : target[2]) - transform.clusterZ);
                road = null; phase = PLOTS; return true;
            }
            case PLOTS -> {
                if (pieceAt >= layout.pieces().size()) {
                    if (floors.size() != layout.pieces().size() && !(site.attempt == 8 && !floors.isEmpty())) { rejectCandidate(campaign, data); return true; }
                    routePieces = new ArrayList<>(floors.keySet()); routeAt = 0; waypoint = 0; phase = ROUTES; return true;
                }
                piece = layout.pieces().get(pieceAt);
                if (!template(piece.id())) return loading != null && loading.progressed();
                if (plot == null) plot = plot(piece, template);
                if (!plot.done) return plot.step(access);
                if (plot.floor() != Integer.MAX_VALUE) floors.put(piece, plot.floor());
                plot = null; pieceAt++; return true;
            }
            case MODULE -> {
                piece = layout.pieces().get(site.slot);
                if (!template(piece.id())) return loading != null && loading.progressed();
                if (plot == null) plot = plot(piece, template);
                if (!plot.done) return plot.step(access);
                if (plot.floor() == Integer.MAX_VALUE) { skipModule(campaign, data); return true; }
                x = 0; z = 0; y = plot.heights[0][0]; phase = FOUNDATION; return true;
            }
            case FOUNDATION -> {
                if (x >= template.width) { phase = TEMPLATE; blockAt = 0; return true; }
                int floor = plot.floor();
                if (y < floor) { plan.put(plot.at(x, y - floor, z), Blocks.COBBLESTONE.defaultBlockState()); y++; return true; }
                if (y == floor) y = floor + 1;
                if (y <= floor + template.clearance(x, z)) {
                    BlockPos pos = plot.at(x, y - floor, z);
                    if (!access.ready(pos.getX(), pos.getZ(), pos.getX(), pos.getZ())) return false;
                    BlockState before = access.state(pos); if (before == null) return false;
                    if (!before.isAir()) plan.put(pos, Blocks.AIR.defaultBlockState());
                    y++; return true;
                }
                if (++z >= template.depth) { z = 0; x++; }
                if (x < template.width) y = plot.heights[x][z];
                return true;
            }
            case TEMPLATE -> {
                if (blockAt < template.blocks.size()) {
                    int[] b = template.blocks.get(blockAt++);
                    plan.put(plot.at(b[0], b[1], b[2]), template.palette.get(b[3]).rotate(Rotation.values()[plot.quarter])); return true;
                }
                routePieces = List.of(piece); routeAt = 0; waypoint = 0; phase = ROUTES; return true;
            }
            case ROUTES -> {
                if (routeAt >= routePieces.size()) { phase = GATE; return true; }
                piece = routePieces.get(routeAt);
                if (path == null) {
                    if (waypoint == 0) {
                        if (selecting) { int[] entrance = CampaignVillages.clusterXZ(transform, piece.entranceX(), piece.entranceZ()); routeStart = new BlockPos(entrance[0], floors.get(piece), entrance[1]); }
                        else routeStart = plot.at(template.entrance[0], 0, template.entrance[2]);
                    }
                    int[] target = waypointTarget(piece, waypoint);
                    int heading = waypoint == 0 ? (transform.clusterQuarter + piece.quarter()) & 3
                            : waypoint == 1 ? (transform.clusterQuarter + 3) & 3 : transform.clusterQuarter;
                    path = new CampaignVillagePath(plan, paths, routeStart, heading, target[0], Integer.MIN_VALUE, target[1], selecting, 1, layout, transform);
                }
                if (!path.done) return path.step(access);
                if (path.result < 0) { defer(campaign, data, 100); return true; }
                if (path.result == 0) { if (selecting) rejectCandidate(campaign, data); else skipModule(campaign, data); return true; }
                if (path.result == 2) { path = null; phase = JOURNAL; entries = plan.entrySet().iterator(); return true; }
                int[] target = waypointTarget(piece, waypoint);
                if (!access.ready(target[0], target[1], target[0], target[1])) return false;
                routeStart = new BlockPos(target[0], plan.top(target[0], target[1], access.surface(target[0], target[1]) - 1), target[1]);
                path = null;
                if (++waypoint == 3) { waypoint = 0; routeAt++; }
                return true;
            }
            case GATE -> {
                int[] target = CampaignVillages.clusterXZ(transform, layout.gateX(), layout.gateZ());
                if (!access.ready(target[0], target[1], target[0], target[1])) return false;
                gate = new BlockPos(target[0], plan.top(target[0], target[1], access.surface(target[0], target[1]) - 1), target[1]);
                if (campaign.config.get("roads") <= 0) { finishRoutes(campaign, data); return true; }
                road = new CampaignVillageRoadSearch(level, current.zone, gate.getX(), gate.getZ()); phase = EXTERNAL_ROAD; return true;
            }
            case EXTERNAL_ROAD -> {
                if (!road.done) return road.step(level);
                int[] target = road.result();
                if (target == null || CampaignRoadQuery.builtClass(level, target[0], target[2]) != CampaignRoadQuery.ROAD) {
                    pendingLink = !selecting; finishRoutes(campaign, data); return true;
                }
                path = new CampaignVillagePath(selecting ? plan : external, selecting ? paths : externalPaths, gate, transform.clusterQuarter,
                        target[0], target[1], target[2], selecting, 1, layout, transform);
                phase = EXTERNAL_PATH; return true;
            }
            case EXTERNAL_PATH -> {
                if (!path.done) return path.step(access);
                if (path.result < 0) { defer(campaign, data, 100); return true; }
                if (selecting) { if (path.result == 0) rejectCandidate(campaign, data); else finishRoutes(campaign, data); return true; }
                if (path.result > 0) { entries = external.entrySet().iterator(); phase = MERGE; }
                else { pendingLink = true; finishRoutes(campaign, data); }
                return true;
            }
            case MERGE -> {
                if (entries.hasNext()) { var entry = entries.next(); plan.put(entry.getKey(), entry.getValue()); if (externalPaths.contains(entry.getKey())) paths.add(entry.getKey()); return true; }
                finishRoutes(campaign, data); return true;
            }
            case JOURNAL -> {
                if (pendingEntry == null && !entries.hasNext()) {
                    if (site.writes.size() + journal.size() > MAX_SITE_WRITES) throw new IllegalStateException("village site journal bound");
                    site.writes.addAll(journal); if (pendingLink) site.links.add(new CampaignVillageLink(gate, transform.clusterQuarter));
                    site.slot++; site.attempt = 0; data.setDirty(); done = true; return true;
                }
                // The next entry remains pending on a missing chunk; an iterator must not silently consume it.
                if (pendingEntry == null) pendingEntry = entries.next();
                BlockPos pos = pendingEntry.getKey();
                if (!access.ready(pos.getX(), pos.getZ(), pos.getX(), pos.getZ())) return false;
                BlockState before = access.state(pos); if (before == null) return false;
                if (!before.equals(pendingEntry.getValue())) {
                    if (!access.replaceable(pos, before)) { skipModule(campaign, data); return true; }
                    journal.add(new CampaignVillageWrite(pos, before, pendingEntry.getValue(), paths.contains(pos)));
                }
                pendingEntry = null; return true;
            }
            default -> throw new IllegalStateException("village stage");
        }
    }
    private Map.Entry<BlockPos, BlockState> pendingEntry;

    private boolean template(String id) throws Exception {
        template = templates.get(id); if (template != null) return true;
        if (loading == null) { loadingId = id; loading = source.open(id); return false; }
        if (!loadingId.equals(id)) throw new IllegalStateException("template cursor identity");
        if (!loading.step()) return false;
        template = loading.result;
        templateBlocks += template.blocks.size();
        if (templateBlocks > MAX_TEMPLATE_BLOCKS) throw new IllegalStateException("village template total bound");
        templates.put(id, template); loading.close(); loading = null; loadingId = null; return true;
    }

    private CampaignVillagePlot plot(CampaignClusterPiece part, CampaignVillageTemplate source) {
        var params = CampaignRoadQuery.params();
        int clear = 1 + params.verge + Math.max(params.cutWiden + params.batter, params.treeReach);
        if (clear < 0 || clear > 64) throw new IllegalStateException("village road margin bound");
        int[] local = CampaignVillageLayout.rotate(part.x(), part.z(), transform.clusterQuarter);
        return new CampaignVillagePlot(source, transform.clusterX + local[0], transform.clusterZ + local[1],
                (transform.clusterQuarter + part.quarter()) & 3, clear);
    }
    private int[] waypointTarget(CampaignClusterPiece part, int at) {
        return CampaignVillages.clusterXZ(transform, at == 0 ? part.entranceX() : layout.gateX(), at == 2 ? layout.gateZ() : 0);
    }
    private void finishRoutes(CampaignSavedData campaign, CampaignVillageData data) {
        path = null; road = null;
        if (selecting) {
            site.clusterX = transform.clusterX; site.clusterZ = transform.clusterZ; site.clusterQuarter = transform.clusterQuarter;
            site.clusterChosen = true; site.combinationKey = layout.key(); site.attempt = 0; data.setDirty();
            // Only siting is committed; no candidate dry-run cells are published as building writes.
            done = true;
        } else { entries = plan.entrySet().iterator(); phase = JOURNAL; }
    }
    private void rejectCandidate(CampaignSavedData campaign, CampaignVillageData data) {
        if (++site.attempt >= 9) { site.slot = layout.pieces().size(); site.attempt = 0; }
        defer(campaign, data, 20);
    }
    private void skipModule(CampaignSavedData campaign, CampaignVillageData data) {
        site.slot++; site.attempt = 0; defer(campaign, data, 20);
    }
    private void defer(CampaignSavedData campaign, CampaignVillageData data, int ticks) { site.retry = campaign.clock + ticks; data.setDirty(); done = true; }
    void close() {
        access.release();
        if (loading != null) { try { loading.close(); } catch (java.io.IOException failure) { RadarAddonMod.LOGGER.warn("Village template close failed", failure); } loading = null; }
    }
}
