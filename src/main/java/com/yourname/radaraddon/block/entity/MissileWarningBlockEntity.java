package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.*;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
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
import java.util.*;

/** ECS: physical radar measurements authorize every new engagement. */
public class MissileWarningBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private int searchRadius = 1000;
    private ApsMode apsMode = ApsMode.AUTO;
    private boolean engageHostileVs;
    /** ECS switch "近防打未知VS" (CiwsUnknownVsRule): guns may engage non-TAOV, non-friend VS hulls. Default off. */
    private boolean engageUnknownVs;
    private BlockPos boundAntenna;
    private boolean antennaExclusive;
    private float lastScanHeading = Float.NaN;
    private final EcsRadarMemory memory = new EcsRadarMemory();
    private EcsRadarLink radar = new EcsRadarLink(EcsSensorState.UNBOUND, null, null);
    private List<MissileWarningTrack> missileTracks = new ArrayList<>();
    private int readyRounds, readyCells;
    /** Antenna position this console last registered as a SEARCH emitter (runtime only). */
    private BlockPos emitKey;
    /** ECS-2: doctrine, semi-automatic queue, shot ledger and log (doctrine/custom/disabled saved as optional keys). */
    private final com.yourname.radaraddon.ecs2.Ecs2Station ecs2 = new com.yourname.radaraddon.ecs2.Ecs2Station();
    private com.yourname.radaraddon.ecs2.EcsLiveWorld liveWorld;
    private int lastHudAlert;

    public MissileWarningBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.MISSILE_WARNING_ENTITY.get(), pos, state);
    }
    /**
     * Scan cadence: idle, and with tracks / threats nearby or an operator at the console.
     * ECS-2 E0: threats scan every 5 ticks (was 10): a 2.5x missile crosses the 400 m VLS window in ~16 ticks.
     * Launch authority ({@link EcsRadarMemory#FIRE_AGE}) stays at least two of these periods.
     */
    private static final int SCAN_IDLE = 40, SCAN_THREAT = 5;
    /** Skip heavy scans while the world settles after load (old ECS guard). */
    private static final int STARTUP_GUARD_TICKS = 100;

    public static void tick(Level level, BlockPos pos, BlockState state, MissileWarningBlockEntity ecs) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        if (sl.getServer() != null && sl.getServer().getTickCount() < STARTUP_GUARD_TICKS) return;
        long t = sl.getGameTime();
        // RCWS assignments are serviced every tick between scans; the HUD goes out every 10 ticks.
        if (ecs.powered) ecs.ecs2.tick(ecs.world(sl));
        if (t % 10 == Math.floorMod(pos.asLong(), 10)) ecs.sendHud(sl);
        // Idle power checks its own 20-tick cadence; do not starve it with the phased scan cadence.
        if (ecs.powered && t % 20 == 0 && SensorIdlePower.tickIdle(sl, pos, ecs,
                SensorIdlePower.isGuiOrWatch(sl, pos) || !ecs.missileTracks.isEmpty())) return;
        long p = pos.asLong();
        // 5/40 share one phase, so the idle cadence is a subset of the threat cadence.
        if (t % SCAN_THREAT != Math.floorMod(p, SCAN_THREAT)) return;
        if (!ecs.hasMenuViewer(sl) && ecs.missileTracks.isEmpty()
                && t % SCAN_IDLE != Math.floorMod(p, SCAN_IDLE) && !ecs.threatsNearby(sl)) return;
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
    private com.yourname.radaraddon.ecs2.EcsLiveWorld world(ServerLevel sl) {
        if (liveWorld == null || liveWorld.level() != sl) liveWorld = new com.yourname.radaraddon.ecs2.EcsLiveWorld(sl, worldPosition, engageHostileVs);
        liveWorld.engageHostileVs(engageHostileVs);
        liveWorld.engageUnknownVs(engageUnknownVs);
        return liveWorld;
    }
    public com.yourname.radaraddon.ecs2.Ecs2Station ecs2() { return ecs2; }
    private EcsRadarLink resolveRadar(ServerLevel sl) {
        return EcsRadarLink.resolve(sl, worldPosition, boundAntenna, powered, searchRadius, lastScanHeading);
    }
    private void stopObserving(ServerLevel sl) {
        memory.clear(); missileTracks.clear(); lastScanHeading = Float.NaN;
        clearEmission(sl);
        // No radar is no ECS: hand the guns back to their own local search instead of holding them silent.
        ecs2.noRadar(world(sl));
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
            // Registered munition table first, name fallback last; interceptors/debris never become tracks.
            var verdict = com.yourname.radaraddon.ecs2.EcsThreatProbes.classify(e, false);
            if (verdict.cls() == com.yourname.radaraddon.ecs2.EcsThreatClass.FRIENDLY) continue;
            probes++;
            Vec3 p = e.position();
            if (!EcsRadarVisibility.detects(ctx, p)) continue;
            memory.observe(e.getUUID(), p, e.getDeltaMovement(), verdict.cls().tag, now);
        }
        // Hostile AI aircraft / drones: same beam, range, occlusion and RF gates; shares the probe budget.
        probes += com.yourname.radaraddon.ecs2.EcsAirContacts.observe(sl, ctx, ownId, memory, now, EcsRadarMemory.CAP - probes);
        Vec3 ownVelocity = VsPhysics.pointVelocity(ownShip, ownPos).scale(1.0 / 20.0);
        var bounds = VsPhysics.worldBounds(ownShip);
        double ownHalf = bounds == null ? 40 : Math.max(bounds.getXsize(), bounds.getZsize()) * .55 + 16;
        List<com.yourname.radaraddon.ecs2.EcsTrackView> views = new ArrayList<>();
        List<MissileWarningTrack> tracks = new ArrayList<>();
        int protect = ecs2.doctrine().protectR;
        for (EcsRadarContact c : memory.snapshot(now)) {
            int age = EcsRadarMemory.age(c, now);
            // Coasting never dereferences or refreshes the entity position.
            double dist = c.pos().distanceTo(ownPos);
            MissDistance.Cpa cpa = MissDistance.compute(c.pos(), c.velocity(), ownPos, ownVelocity);
            double tti = cpa.timeToCpaSec();
            Vec3 delta = ownPos.subtract(c.pos());
            double closingSpeed = delta.lengthSqr() > 1 ? c.velocity().subtract(ownVelocity).dot(delta.normalize()) : 0;
            var cls = com.yourname.radaraddon.ecs2.EcsThreatClass.fromTag(c.type());
            long shipId = com.yourname.radaraddon.ecs2.Ecs2Station.shipIdOf(c.id());
            // Protected area: own hull, or the doctrine radius around this console (escort / fleet defence).
            boolean inbound = cpa.closing() && Double.isFinite(cpa.missMeters()) && cpa.missMeters() <= Math.max(ownHalf, protect);
            // Platforms do not dive into the hull: an approaching aircraft inside the defended zone counts as inbound.
            if (cls.platform()) inbound = cpa.closing() || dist <= Math.max(protect, ecs2.doctrine().midR);
            byte eng = encodeEng(ApsEngagementCoordinator.statusOf(sl, worldPosition, c.id()));
            tracks.add(new MissileWarningTrack(c.id(), c.pos(), c.velocity(), dist, c.type(),
                    tti, cpa.closing(), (float) cpa.missMeters(), eng, age));
            // Weapon fit is a type property of the measured contact, not its live position.
            boolean vlsOk = false;
            if (!cls.platform()) {
                Entity threat = ActiveMissileIndex.resolve(sl, c.id());
                vlsOk = threat != null && ApsInterceptorGuidance.isValidThreat(threat);
            }
            views.add(new com.yourname.radaraddon.ecs2.EcsTrackView(c.id(), cls,
                    com.yourname.radaraddon.ecs2.EcsThreatClassifier.value(cls, false, inbound, tti, c.velocity().length()),
                    dist, tti, inbound, cpa.closing(), cpa.missMeters(), closingSpeed, c.velocity().length(), age,
                    memory.authorizes(c.id(), now), vlsOk, !cls.platform(), shipId,
                    c.pos().x, c.pos().y, c.pos().z, c.velocity().x, c.velocity().y, c.velocity().z));
        }
        ecs2.scan(world(sl), apsMode, views, ownPos.x, ownPos.y, ownPos.z);
        tracks.sort(Comparator.comparingDouble((MissileWarningTrack t) -> t.ttiSec() < 0 ? Double.MAX_VALUE : t.ttiSec())
                .thenComparingDouble(MissileWarningTrack::distance));
        missileTracks = tracks;
        syncToClients(sl);
    }
    /**
     * Knowing a UUID is not permission to launch. Recheck link health at request time, then hand one manual
     * order to the ECS-2 plan, which still applies doctrine hold, zones, weapon fit and ammunition.
     */
    public boolean engageThreat(UUID id) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl) || !powered || apsMode == ApsMode.OFF) return false;
        radar = resolveRadar(sl);
        if (!radar.active() || !memory.authorizes(id, sl.getGameTime())) return false;
        int before = ecs2.ledger().fired(id);
        ecs2.manual(id, sl.getGameTime());
        performScan(sl);
        return ecs2.ledger().fired(id) > before;
    }

    /** ECS-2 operator command (already range / live-world checked by the packet). */
    public void ecs2Command(ServerPlayer player, com.yourname.radaraddon.ecs2.Ecs2CommandPacket p) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        long now = sl.getGameTime();
        switch (p.op) {
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.SET_MODE -> { setApsMode(ApsMode.fromOrdinal(p.arg)); return; }
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.SET_DOCTRINE -> ecs2.setDoctrine(p.array, now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.PRESET -> ecs2.applyPreset(p.arg, now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.SAVE_CUSTOM -> ecs2.saveCustom(now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.CONFIRM -> ecs2.confirm(p.target, now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.VETO -> ecs2.veto(p.target, now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.REASSIGN -> ecs2.reassign(p.target, p.arg);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.CONFIRM_ALL -> ecs2.confirmAll(now);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.ENGAGE -> {
                boolean ok = p.target != null && engageThreat(p.target);
                player.displayClientMessage(Component.literal(ok ? "§aECS：已按手动指令发射"
                        : "§eECS：未发射（看威胁梯上的原因：雷达/时效/准则/防区/弹药）"), true);
                syncToClients(sl);
                return;
            }
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.TOGGLE_SHOOTER -> ecs2.toggleShooter(p.key);
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.BIND_RECOMMENDED -> {
                boolean ok = com.yourname.radaraddon.ecs2.EcsAntennaScan.bindRecommended(player, sl, worldPosition, boundAntenna);
                if (!ok) player.displayClientMessage(Component.literal("§eECS：附近没有可推荐的本舰天线（需组装天线并装馈源）"), true);
                syncToClients(sl);
                return;
            }
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.RESET_STATS -> ecs2.ledger().resetStats();
            case com.yourname.radaraddon.ecs2.Ecs2CommandPacket.SET_UNKNOWN_VS -> {
                engageUnknownVs = p.arg != 0;
                player.displayClientMessage(Component.literal(engageUnknownVs
                        ? "§eECS：近防炮将攻击未知 VS 实体（非友军、非本舰；未设 IFF 的玩家船也会被打）"
                        : "§aECS：近防炮只打敌方 AI 与来袭弹"), true);
            }
            default -> { return; }
        }
        setChanged();
        syncToClients(sl);
    }

    /** HUD for players aboard (same ship, or near a shore console); one clear frame when the threats end. */
    private void sendHud(ServerLevel sl) {
        if (!powered) return;
        var hud = ecs2.hud(sl.getGameTime());
        if (hud.alert() == 0 && lastHudAlert == 0) return;
        lastHudAlert = hud.alert();
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        var bounds = VsPhysics.worldBounds(ship);
        Vec3 own = VsShipCache.getRadarWorldPos(sl, worldPosition);
        var pkt = new com.yourname.radaraddon.ecs2.Ecs2HudPacket(worldPosition, hud);
        for (ServerPlayer p : sl.players()) {
            boolean aboard = bounds != null ? bounds.inflate(4).contains(p.position()) : p.position().distanceToSqr(own) <= 48 * 48;
            if (aboard) com.yourname.radaraddon.ecs2.Ecs2Network.sendToClient(p, pkt);
        }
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
        var frame = new com.yourname.radaraddon.ecs2.Ecs2FramePacket(worldPosition, ecs2.frame(world(sl), apsMode,
                com.yourname.radaraddon.ecs2.EcsAntennaScan.options(sl, worldPosition, boundAntenna))
                .withHull(com.yourname.radaraddon.ecs2.EcsHullScan.plan(sl, worldPosition, own))
                .withVsFlags((engageHostileVs ? 1 : 0) | (engageUnknownVs ? 2 : 0)));
        for (ServerPlayer p : viewers) com.yourname.radaraddon.ecs2.Ecs2Network.sendToClient(p, frame);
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
        if (engageUnknownVs) tag.putBoolean("EngageUnknownVs", true);
        if (boundAntenna != null) tag.putLong("ecs_antenna", boundAntenna.asLong());
        tag.putBoolean("ecs_antenna_exclusive", antennaExclusive);
        // ECS-2 optional keys: absent on old consoles (they load the standard preset).
        tag.putIntArray("ecs2_doctrine", ecs2.doctrineArray());
        int[] custom = ecs2.customArray();
        if (custom != null) tag.putIntArray("ecs2_custom", custom);
        long[] off = ecs2.disabledArray();
        if (off.length > 0) tag.putLongArray("ecs2_off", off);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) powered = tag.getBoolean("powered");
        if (tag.contains("radius")) searchRadius = Math.max(500, Math.min(3000, tag.getInt("radius")));
        if (tag.contains("apsMode")) apsMode = ApsMode.fromOrdinal(tag.getInt("apsMode"));
        engageHostileVs = tag.getBoolean("EngageVs");
        engageUnknownVs = tag.getBoolean("EngageUnknownVs");
        boundAntenna = tag.contains("ecs_antenna") ? BlockPos.of(tag.getLong("ecs_antenna")) : null;
        antennaExclusive = boundAntenna != null && tag.getBoolean("ecs_antenna_exclusive");
        memory.clear(); missileTracks.clear(); lastScanHeading = Float.NaN;
        radar = new EcsRadarLink(powered ? EcsSensorState.UNBOUND : EcsSensorState.OFF, null, null);
        ecs2.load(tag.contains("ecs2_doctrine") ? tag.getIntArray("ecs2_doctrine") : null,
                tag.contains("ecs2_custom") ? tag.getIntArray("ecs2_custom") : null,
                tag.contains("ecs2_off") ? tag.getLongArray("ecs2_off") : null);
    }
    @Override public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            if (VsPhysics.isLiveLevel(sl)) stopObserving(sl);
            else { memory.clear(); missileTracks.clear(); }
            ApsEngagementCoordinator.clear(sl, worldPosition);
            com.yourname.radaraddon.ecs2.EcsArmory.invalidate(sl, worldPosition);
            ecs2.clearRuntime();
        } else {
            memory.clear(); missileTracks.clear();
        }
        super.setRemoved();
    }
}
