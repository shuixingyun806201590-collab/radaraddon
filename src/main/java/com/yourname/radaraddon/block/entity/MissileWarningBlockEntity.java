package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.*;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.guidance.aam.MissDistance;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** ECS: physical radar measurements authorize every new engagement. */
public class MissileWarningBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private int searchRadius = 1000;
    private ApsMode apsMode = ApsMode.AUTO;
    private boolean engageHostileVs;
    private BlockPos boundAntenna;
    private boolean antennaExclusive;
    private float lastScanHeading = Float.NaN;
    private final EcsRadarMemory memory = new EcsRadarMemory();
    private EcsRadarLink radar = new EcsRadarLink(EcsSensorState.UNBOUND, null, null);
    private List<MissileWarningTrack> missileTracks = new ArrayList<>();
    private int readyRounds, readyCells;
    /** Antenna position this console last registered as a SEARCH emitter (runtime only). */
    private BlockPos emitKey;

    public MissileWarningBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.MISSILE_WARNING_ENTITY.get(), pos, state);
    }
    /** Scan cadence: idle, with tracks or threats nearby, and with an operator at the console. */
    private static final int SCAN_IDLE = 40, SCAN_ACTIVE = 10, SCAN_MENU = 5;
    /** Skip heavy scans while the world settles after load (old ECS guard). */
    private static final int STARTUP_GUARD_TICKS = 100;

    public static void tick(Level level, BlockPos pos, BlockState state, MissileWarningBlockEntity ecs) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        if (sl.getServer() != null && sl.getServer().getTickCount() < STARTUP_GUARD_TICKS) return;
        long t = sl.getGameTime();
        // Idle power checks its own 20-tick cadence; do not starve it with the phased scan cadence.
        if (ecs.powered && t % 20 == 0 && SensorIdlePower.tickIdle(sl, pos, ecs,
                SensorIdlePower.isGuiOrWatch(sl, pos) || !ecs.missileTracks.isEmpty())) return;
        long p = pos.asLong();
        // 5/10/40 share one phase, so each slower cadence is a subset of the faster one.
        if (t % SCAN_MENU != Math.floorMod(p, SCAN_MENU)) return;
        if (!ecs.hasMenuViewer(sl)) {
            if (t % SCAN_ACTIVE != Math.floorMod(p, SCAN_ACTIVE)) return;
            if (ecs.missileTracks.isEmpty() && t % SCAN_IDLE != Math.floorMod(p, SCAN_IDLE)
                    && !ecs.threatsNearby(sl)) return;
        }
        // Age the engagement book even when the radar is down, so LOST rows and dead interceptors expire.
        ApsEngagementCoordinator.age(sl, pos);
        if (!ecs.powered || !SensorTickGate.shouldRun(sl, pos)) { ecs.stopObserving(sl); return; }
        ecs.performScan(sl);
    }
    private boolean threatsNearby(ServerLevel sl) {
        if (!powered || boundAntenna == null) return false;
        return ActiveMissileIndex.anyWithin(sl, VsShipCache.getRadarWorldPos(sl, worldPosition), searchRadius);
    }
    /** Players whose open container is this console's menu; only they render the full frame. */
    private List<ServerPlayer> menuViewers(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>(1);
        for (ServerPlayer p : sl.players()) {
            if (p.containerMenu instanceof MissileWarningMenu m && worldPosition.equals(m.getBlockPos())) out.add(p);
        }
        return out;
    }
    private boolean hasMenuViewer(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) {
            if (p.containerMenu instanceof MissileWarningMenu m && worldPosition.equals(m.getBlockPos())) return true;
        }
        return false;
    }
    private EcsRadarLink resolveRadar(ServerLevel sl) {
        return EcsRadarLink.resolve(sl, worldPosition, boundAntenna, powered, searchRadius, lastScanHeading);
    }
    private void stopObserving(ServerLevel sl) {
        memory.clear(); missileTracks.clear(); lastScanHeading = Float.NaN;
        clearEmission(sl);
        CiwsGunControl.dispatch(sl, worldPosition, ApsMode.OFF, List.of(), false);
    }
    /**
     * The emitter is the antenna, not the console: consoles sharing one antenna share one SEARCH entry.
     * Another console still using it re-registers on its next scan.
     */
    private void clearEmission(ServerLevel sl) {
        if (emitKey != null) com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, emitKey);
        emitKey = null;
        // Entries keyed by the console position came from older builds.
        com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, worldPosition);
    }
    private void syncEmission(ServerLevel sl) {
        boolean emits = radar.active() || radar.state() == EcsSensorState.JAMMED;
        if (!emits || boundAntenna == null) {
            clearEmission(sl);
            return;
        }
        if (emitKey != null && !emitKey.equals(boundAntenna)) clearEmission(sl);
        emitKey = boundAntenna;
        com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(sl, boundAntenna,
                VsPhysics.shipId(VsPhysics.shipAt(sl, boundAntenna)),
                com.yourname.radaraddon.guidance.RadiatingEmitterKind.SEARCH, true, boundAntenna);
    }
    private void performScan(ServerLevel sl) {
        radar = resolveRadar(sl);
        if (!radar.active()) { stopObserving(sl); syncEmission(sl); syncToClients(sl); return; }
        syncEmission(sl);
        ScanContext ctx = radar.context();
        // Shared receivers follow the physical sweep; exclusive ECS requests search rotation.
        if (radar.antenna().isOwner(worldPosition)) radar.antenna().commandSpin(1, worldPosition);
        lastScanHeading = (float) ctx.headingDeg;
        Vec3 ownPos = VsShipCache.getRadarWorldPos(sl, worldPosition);
        Object ownShip = VsPhysics.shipAt(sl, worldPosition);
        long ownId = VsPhysics.shipId(ownShip);
        long now = sl.getGameTime();
        // The index is a candidate source, never a published or actionable target list.
        var candidates = new ArrayList<>(ActiveMissileIndex.query(sl, ctx.origin, ctx.maxRange));
        candidates.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(ctx.origin)));
        int probes = 0;
        for (var candidate : candidates) {
            if (probes >= EcsRadarMemory.CAP) break;
            if (!ctx.inSector(candidate.pos())) continue;
            Entity e = ActiveMissileIndex.resolve(sl, candidate.id());
            if (e == null || !e.isAlive() || ApsInterceptorGuidance.isInterceptor(e)) continue;
            if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, ownId, ownPos, e)) continue;
            boolean shell = FireControlShellTrace.isCiwsCannonShell(e);
            if (!shell && !ApsInterceptorGuidance.isValidThreat(e)) continue;
            probes++;
            Vec3 p = e.position();
            if (!EcsRadarVisibility.detects(ctx, p)) continue;
            var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            String type = shell ? "SHELL" : classify(key == null ? "" : key.toString());
            memory.observe(e.getUUID(), p, e.getDeltaMovement(), type, now);
        }
        Vec3 ownVelocity = VsPhysics.pointVelocity(ownShip, ownPos).scale(1.0 / 20.0);
        var bounds = VsPhysics.worldBounds(ownShip);
        double ownHalf = bounds == null ? 40 : Math.max(bounds.getXsize(), bounds.getZsize()) * .55 + 16;
        List<ApsThreatHint> hints = new ArrayList<>();
        List<MissileWarningTrack> tracks = new ArrayList<>();
        for (EcsRadarContact c : memory.snapshot(now)) {
            int age = EcsRadarMemory.age(c, now);
            // Coasting never dereferences or refreshes the entity position.
            double dist = c.pos().distanceTo(ownPos);
            MissDistance.Cpa cpa = MissDistance.compute(c.pos(), c.velocity(), ownPos, ownVelocity);
            double tti = cpa.timeToCpaSec();
            Vec3 delta = ownPos.subtract(c.pos());
            double closingSpeed = delta.lengthSqr() > 1 ? c.velocity().subtract(ownVelocity).dot(delta.normalize()) : 0;
            boolean inbound = cpa.closing() && Double.isFinite(cpa.missMeters()) && cpa.missMeters() <= ownHalf;
            byte eng = encodeEng(ApsEngagementCoordinator.statusOf(sl, worldPosition, c.id()));
            tracks.add(new MissileWarningTrack(c.id(), c.pos(), c.velocity(), dist, c.type(),
                    tti, cpa.closing(), (float) cpa.missMeters(), eng, age));
            if (memory.authorizes(c.id(), now)) hints.add(new ApsThreatHint(c.id(), dist, tti,
                    cpa.closing(), c.pos(), inbound, closingSpeed, cpa.missMeters()));
        }
        ApsEngagementCoordinator.tickAuto(sl, worldPosition, apsMode, hints);
        CiwsGunControl.dispatch(sl, worldPosition, apsMode, hints, engageHostileVs);
        tracks.sort(Comparator.comparingDouble((MissileWarningTrack t) -> t.ttiSec() < 0 ? Double.MAX_VALUE : t.ttiSec())
                .thenComparingDouble(MissileWarningTrack::distance));
        missileTracks = tracks;
        syncToClients(sl);
    }
    /** Knowing a UUID is not permission to launch. Recheck link health at request time. */
    public boolean engageThreat(UUID id) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl) || !powered || apsMode == ApsMode.OFF) return false;
        radar = resolveRadar(sl);
        if (!radar.active() || !memory.authorizes(id, sl.getGameTime())) return false;
        return ApsEngagementCoordinator.tryEngage(sl, worldPosition, id, true);
    }
    private static byte encodeEng(ApsEngStatus status) {
        return switch (status) {
            case ASSIGNED -> 1;
            case LAUNCHED -> 2;
            // Legacy KILL means entity disappearance, not a confirmed hit receipt.
            case KILL, LOST -> 4;
            default -> 0;
        };
    }
    private static String classify(String key) {
        String s = key.toLowerCase(Locale.ROOT);
        if (s.contains("bomb") || s.contains("jdam")) return "PGM";
        if (s.contains("cruise")) return "CM";
        if (s.contains("agm")) return "AGM";
        return "MSL";
    }
    private void syncToClients(ServerLevel sl) {
        // The frame is only read by an open ECS screen; chunk trackers never render it.
        List<ServerPlayer> viewers = menuViewers(sl);
        if (viewers.isEmpty()) return;
        var cells = ApsFireControl.findReadyCells(sl, worldPosition);
        var weapons = EcsWeaponInventory.read(sl, worldPosition, cells);
        readyRounds = weapons.stream().mapToInt(EcsWeaponStock::ready).sum();
        readyCells = cells.size();
        Vec3 own = VsShipCache.getRadarWorldPos(sl, worldPosition);
        Vec3 origin = radar.context() == null ? own : radar.context().origin;
        float range = radar.active() ? (float) radar.context().maxRange : 0;
        float heading = radar.context() == null ? 0 : (float) radar.context().headingDeg;
        var pkt = new MissileWarningDataPacket(worldPosition,
                own, missileTracks, searchRadius, apsMode.ordinal() | (engageHostileVs ? 0x40 : 0),
                readyRounds, readyCells, powered, radar.state(), boundAntenna,
                radar.antenna() == null ? "" : radar.antenna().effectiveCallsign(), origin, range, heading, weapons);
        for (ServerPlayer p : viewers) RadarAddonNetwork.sendToClient(p, pkt);
    }
    public void setAntennaBind(BlockPos pos, boolean exclusive) {
        boundAntenna = pos == null ? null : pos.immutable();
        antennaExclusive = pos != null && exclusive;
        memory.clear(); missileTracks.clear(); lastScanHeading = Float.NaN;
        setChanged();
        if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) {
            stopObserving(sl); radar = resolveRadar(sl); syncToClients(sl);
        }
    }
    public BlockPos getBoundAntennaPos() { return boundAntenna; }
    public boolean isAntennaExclusive() { return antennaExclusive; }
    public void setPowered(boolean on) {
        powered = on; setChanged();
        if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) {
            stopObserving(sl); radar = resolveRadar(sl); syncToClients(sl);
        }
    }
    public boolean isPowered() { return powered; }
    public int getSearchRadius() { return searchRadius; }
    public ApsMode getApsMode() { return apsMode; }
    public boolean engageHostileVs() { return engageHostileVs; }
    public void setEngageHostileVs(boolean on) { engageHostileVs = on; refresh(); }
    public void setApsMode(ApsMode mode) { apsMode = mode == null ? ApsMode.OFF : mode; refresh(); }
    public void cycleApsMode() { setApsMode(apsMode.next()); }
    public void setSearchRadius(int radius) { searchRadius = Math.max(500, Math.min(3000, radius)); memory.clear(); refresh(); }
    private void refresh() { setChanged(); if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) performScan(sl); }
    public List<MissileWarningTrack> getMissileTracks() { return new ArrayList<>(missileTracks); }
    public void forceSync() {
        if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) {
            radar = resolveRadar(sl);
            if (!radar.active()) stopObserving(sl);
            syncToClients(sl);
            AntennaBindOps.syncDirectory(sl, worldPosition, AntennaBindOps.Kind.ECS);
        }
    }
    @Override public Component getDisplayName() { return Component.literal("ECS 防御控制台"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new MissileWarningMenu(id, worldPosition); }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered); tag.putInt("radius", searchRadius);
        tag.putInt("apsMode", apsMode.ordinal()); tag.putBoolean("EngageVs", engageHostileVs);
        if (boundAntenna != null) tag.putLong("ecs_antenna", boundAntenna.asLong());
        tag.putBoolean("ecs_antenna_exclusive", antennaExclusive);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) powered = tag.getBoolean("powered");
        if (tag.contains("radius")) searchRadius = Math.max(500, Math.min(3000, tag.getInt("radius")));
        if (tag.contains("apsMode")) apsMode = ApsMode.fromOrdinal(tag.getInt("apsMode"));
        engageHostileVs = tag.getBoolean("EngageVs");
        boundAntenna = tag.contains("ecs_antenna") ? BlockPos.of(tag.getLong("ecs_antenna")) : null;
        antennaExclusive = boundAntenna != null && tag.getBoolean("ecs_antenna_exclusive");
        memory.clear(); missileTracks.clear(); lastScanHeading = Float.NaN;
        radar = new EcsRadarLink(powered ? EcsSensorState.UNBOUND : EcsSensorState.OFF, null, null);
    }
    @Override public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            if (VsPhysics.isLiveLevel(sl)) stopObserving(sl);
            else { memory.clear(); missileTracks.clear(); }
            ApsEngagementCoordinator.clear(sl, worldPosition);
        } else {
            memory.clear(); missileTracks.clear();
        }
        super.setRemoved();
    }
}
