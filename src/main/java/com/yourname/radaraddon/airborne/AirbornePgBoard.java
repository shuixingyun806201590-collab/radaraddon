package com.yourname.radaraddon.airborne;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.LaserPodRackFire;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.firecontrol.BombReleaseOwnState;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.network.FcrWeaponActionPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 机载火控精确制导任务板。 */
public final class AirbornePgBoard {

    public static final byte NEW_PG = 0;
    public static final byte DELETE = 1;
    public static final byte PAUSE = 2;
    public static final byte RESUME = 3;
    public static final byte START = 4;
    public static final byte TOGGLE_AUTO = 5;
    public static final byte SELECT = 6;
    public static final byte BIND_PYLON = 7;
    public static final byte ADD_POINT = 8;
    public static final byte ADD_SHIP = 9;
    public static final byte UNDO_LEG = 10;
    public static final byte DROP_NOW = 11;
    public static final byte ADD_EMITTER = 12;
    public static final byte CYCLE_ORD_PF = 13;

    public final List<AirbornePgMission> missions = new ArrayList<>();
    public byte selectedId;
    @Nullable
    public BlockPos bindRack;
    public float ownAlt;
    public float maxRange;
    private int lastDropTick = -1;
    private int lastFp = Integer.MIN_VALUE;

    @Nullable
    public AirbornePgMission selected() {
        return get(selectedId);
    }

    @Nullable
    public AirbornePgMission get(byte id) {
        for (AirbornePgMission m : missions) {
            if (m.id == id) return m;
        }
        return null;
    }

    @Nullable
    public AirbornePgMission primaryLive() {
        AirbornePgMission sel = selected();
        if (sel != null && (sel.status == AirbornePgMission.ACTIVE || sel.status == AirbornePgMission.PAUSED)) {
            return sel;
        }
        for (AirbornePgMission m : missions) {
            if (m.status == AirbornePgMission.ACTIVE) return m;
        }
        return sel;
    }

    public boolean hasLive() {
        for (AirbornePgMission m : missions) {
            if (m.status == AirbornePgMission.ACTIVE || m.status == AirbornePgMission.PAUSED) return true;
        }
        return false;
    }

    public void tick(ServerLevel sl, AirborneFcrBlockEntity fcr, BombReleaseOwnState own) {
        Vec3 altRef = null;
        AirbornePgMission liveForAlt = primaryLive();
        if (liveForAlt != null) {
            AirbornePgMission.Leg n = liveForAlt.nextPlanned();
            if (n != null) altRef = n.aim;
        }
        ownAlt = own != null ? BombReleaseSolver.heightAboveTarget(own, altRef) : 0f;
        maxRange = 0f;
        for (AirbornePgMission m : missions) {
            for (AirbornePgMission.Leg l : m.legs) {
                if (LaserPodRackScan.isArmKind(l.kind)) {
                    AirborneEsmPlots.refreshArmAim(sl, l);
                } else if (l.shipId != 0L) {
                    var opt = VsShipCache.get(sl, l.shipId);
                    if (opt.isPresent()) l.aim = opt.get().pos();
                }
                if (l.state == AirbornePgMission.LEG_PLAN) {
                    l.ringR = BombReleaseSolver.envelopeRange(own, l.aim, l.kind);
                    if (l.ringR > maxRange) maxRange = l.ringR;
                    l.inRing = BombReleaseSolver.inEnvelope(own, l.aim, l.ringR, l.kind);
                    if (own != null) {
                        double dx = l.aim.x - own.pos().x;
                        double dz = l.aim.z - own.pos().z;
                        Vec3 vel = own.vel();
                        float vg = vel != null ? (float) Math.hypot(vel.x, vel.z) : 8f;
                        if (vg < 8f) vg = 8f;
                        l.etaSec = (float) Math.max(0.0, (Math.hypot(dx, dz) - l.ringR) / vg);
                    }
                } else if (l.state == AirbornePgMission.LEG_AIR) {
                    trackMunition(sl, l);
                }
            }
            m.refreshDone();
        }
        if (maxRange < 1f) maxRange = BombReleaseSolver.maxReleaseRange(own, altRef);
        if (own != null) {
            AirbornePgMission live = primaryLive();
            if (live != null && live.status == AirbornePgMission.ACTIVE) {
                AirbornePgMission.Leg next = live.nextPlanned();
                if (next != null) {
                    fcr.setGpsPoint(next.aim, next.shipId);
                }
            }
        }
        maybeAutoDrop(sl, fcr);
    }

    private void maybeAutoDrop(ServerLevel sl, AirborneFcrBlockEntity fcr) {
        int now = sl.getServer().getTickCount();
        if (lastDropTick >= 0 && now - lastDropTick < 12) return;
        for (AirbornePgMission m : missions) {
            if (m.status != AirbornePgMission.ACTIVE || !m.autoDrop) continue;
            AirbornePgMission.Leg leg = m.nextInRing();
            if (leg == null) continue;
            if (dropLeg(sl, fcr, m, leg, nearbyCrew(sl, fcr))) {
                lastDropTick = now;
                return;
            }
            // A refused release retries after 2 s, not every tick (it flooded the crew with failure lines).
            lastDropTick = now + 28;
            return;
        }
    }

    public boolean dropLeg(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m,
                           AirbornePgMission.Leg leg, @Nullable ServerPlayer player) {
        if (leg == null || leg.state != AirbornePgMission.LEG_PLAN) return false;
        if (!rackStillLoaded(sl, leg.rack)) {
            BlockPos alt = LaserPodRackScan.isArmKind(leg.kind)
                    ? nextFreeArm(sl, fcr, m) : nextFreeBomb(sl, fcr, m);
            if (alt != null) leg.rack = alt;
        }
        LaserPodRackScan.invalidateCacheNear(fcr.getBlockPos());
        PendingPgBind.begin(leg.aim, LaserPodRackScan.isArmKind(leg.kind) ? 0L : leg.shipId);
        boolean ok;
        try {
            ok = LaserPodRackScan.fire(sl, leg.rack);
            if (!ok) ok = LaserPodRackFire.fireDirect(sl, leg.rack);
        } finally {
            PendingPgBind.end();
        }
        if (!ok) {
            if (player != null) player.displayClientMessage(Component.literal("§c" + pgVerb(leg.kind) + "失败"), true);
            return false;
        }
        LaserPodRackScan.invalidateCacheNear(fcr.getBlockPos());
        if (player != null) BreadMissileVsSafety.scheduleUnstickIfRidingMunition(sl, player);
        bindAndTag(sl, fcr, leg);
        leg.state = AirbornePgMission.LEG_AIR;
        m.refreshDone();
        lastDropTick = sl.getServer().getTickCount();
        if (player != null) {
            player.displayClientMessage(Component.literal("§a" + pgVerb(leg.kind) + " → "
                    + String.format("%.0f %.0f %.0f", leg.aim.x, leg.aim.y, leg.aim.z)), true);
        }
        return true;
    }

    @Nullable
    private static ServerPlayer nearbyCrew(ServerLevel sl, AirborneFcrBlockEntity fcr) {
        Vec3 w;
        try {
            w = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(sl, fcr.getBlockPos());
        } catch (Throwable t) {
            w = Vec3.atCenterOf(fcr.getBlockPos());
        }
        ServerPlayer best = null;
        double bestD = 96.0 * 96.0;
        for (ServerPlayer p : sl.players()) {
            double d = p.distanceToSqr(w);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private static boolean rackStillLoaded(ServerLevel sl, BlockPos rack) {
        if (rack == null) return false;
        var slot = LaserPodRackScan.classify(sl.getBlockState(rack), rack, sl.getBlockEntity(rack));
        return slot != null && slot.loaded() && LaserPodRackScan.isPgWeaponKind(slot.kind());
    }

    private void bindAndTag(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission.Leg leg) {
        // GPS 地图点 shipId=0：禁止用飞行员 FCR 锁舰抢舵，否则面包坐标制导被跳过、弹飞直线
        long tid = leg.shipId;
        if (LaserPodRackScan.isArmKind(leg.kind)) {
            Entity munition = FcrWeaponActionPacket.tagArmNearby(sl, leg.rack, tid);
            if (munition != null && leg.emitter != null) {
                com.yourname.radaraddon.AntiRadiationHelper.tagMissile(munition, leg.emitter);
                munition.getPersistentData().putLong(
                        com.yourname.radaraddon.guidance.ArmSeeker.NBT_PREFER_SHIP, tid);
            }
            if (munition != null) {
                rememberMunition(leg, munition);
            } else {
                BlockPos rack = leg.rack;
                BlockPos em = leg.emitter;
                sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1, () -> {
                    Entity late = FcrWeaponActionPacket.tagArmNearby(sl, rack, tid);
                    if (late != null && em != null) {
                        com.yourname.radaraddon.AntiRadiationHelper.tagMissile(late, em);
                        late.getPersistentData().putLong(
                                com.yourname.radaraddon.guidance.ArmSeeker.NBT_PREFER_SHIP, tid);
                    }
                    if (late != null) rememberMunition(leg, late);
                }));
            }
            return;
        }
        Entity munition = FcrWeaponActionPacket.tagNearby(sl, leg.rack, tid);
        if (tid == 0L) {
            applyGps(munition, leg.aim);
            com.yourname.radaraddon.MissileGuidanceSystem.releaseToBreadGps(munition);
            applyGps(munition, leg.aim);
            if (munition != null) {
                munition.getPersistentData().putBoolean("radaraddon_gps_only", true);
            }
        } else if (munition != null && (LaserPodRackScan.isJdamKind(leg.kind) || LaserPodRackScan.isGlideKind(leg.kind))) {
            applyGps(munition, leg.aim);
        }
        if (munition != null) {
            stampOrdinanceFromFcr(fcr, munition, tid, tid == 0L ? leg.aim : null);
            rememberMunition(leg, munition);
        } else {
            Vec3 aim = leg.aim;
            BlockPos rack = leg.rack;
            long lateTid = tid;
            sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1, () -> {
                Entity late = FcrWeaponActionPacket.tagNearby(sl, rack, lateTid);
                if (lateTid == 0L) {
                    applyGps(late, aim);
                    com.yourname.radaraddon.MissileGuidanceSystem.releaseToBreadGps(late);
                    applyGps(late, aim);
                    if (late != null) {
                        late.getPersistentData().putBoolean("radaraddon_gps_only", true);
                    }
                } else if (late != null && (LaserPodRackScan.isJdamKind(leg.kind) || LaserPodRackScan.isGlideKind(leg.kind))) {
                    applyGps(late, aim);
                }
                if (late != null) {
                    stampOrdinanceFromFcr(fcr, late, lateTid, lateTid == 0L ? aim : null);
                    rememberMunition(leg, late);
                }
            }));
        }
    }

    private static void stampOrdinanceFromFcr(AirborneFcrBlockEntity fcr, Entity e, long shipId, @Nullable Vec3 gps) {
        if (!(e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity)) {
            return;
        }
        com.yourname.radaraddon.GuidanceMode mode = com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;
        byte pf = fcr != null ? fcr.ordnanceProfile()
                : com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM;
        if (shipId != 0L) {
            com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampFromRadar(e, mode, shipId, gps);
            return;
        }
        if (pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_SAM) {
            pf = com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM;
        }
        com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampProfile(e, pf, false, shipId, gps);
    }

    public static void applyGps(@Nullable Entity e, Vec3 aim) {
        if (e == null || aim == null) return;
        var nbt = e.getPersistentData();
        nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0F", false);
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
        nbt.putDouble("target_x", aim.x);
        nbt.putDouble("target_y", aim.y);
        nbt.putDouble("target_z", aim.z);
        nbt.putDouble("x_target", aim.x);
        nbt.putDouble("y_target", aim.y);
        nbt.putDouble("z_target", aim.z);
        try {
            com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(e);
        } catch (Throwable ignored) {
        }
    }

    private static void rememberMunition(AirbornePgMission.Leg leg, Entity e) {
        leg.munitionId = e.getId();
        leg.munPos = e.position();
        leg.state = AirbornePgMission.LEG_AIR;
    }

    private static void trackMunition(ServerLevel sl, AirbornePgMission.Leg l) {
        Entity e = l.munitionId != 0 ? sl.getEntity(l.munitionId) : null;
        if (e == null || !e.isAlive()) {
            l.state = AirbornePgMission.LEG_HIT;
            l.etaSec = 0f;
            return;
        }
        l.munPos = e.position();
        double dist = e.position().distanceTo(l.aim);
        Vec3 v = e.getDeltaMovement();
        double spd = v.length() * 20.0;
        if (spd < 12.0) spd = 40.0;
        l.etaSec = (float) Math.max(0.2, dist / spd);
        if (dist < 6.0 || e.onGround() || l.munPos.y < l.aim.y - 4.0) {
            l.state = AirbornePgMission.LEG_HIT;
            l.etaSec = 0f;
        }
    }

    /** 手动发射某挂架时，若属于任务腿则写入该腿坐标并标记已投。 */
    @Nullable
    public Vec3 consumeManualFire(ServerLevel sl, AirborneFcrBlockEntity fcr, BlockPos rack) {
        for (AirbornePgMission m : missions) {
            if (m.status == AirbornePgMission.DONE) continue;
            AirbornePgMission.Leg leg = m.findByRack(rack);
            if (leg == null || leg.state != AirbornePgMission.LEG_PLAN) continue;
            bindAndTag(sl, fcr, leg);
            leg.state = AirbornePgMission.LEG_AIR;
            m.refreshDone();
            lastDropTick = sl.getServer().getTickCount();
            return leg.aim;
        }
        return null;
    }

    @Nullable
    public AirbornePgMission.Leg plannedLegForRack(BlockPos rack) {
        if (rack == null) return null;
        for (AirbornePgMission m : missions) {
            if (m.status == AirbornePgMission.DONE) continue;
            AirbornePgMission.Leg leg = m.findByRack(rack);
            if (leg != null && leg.state == AirbornePgMission.LEG_PLAN) return leg;
        }
        return null;
    }

    public void handle(ServerLevel sl, AirborneFcrBlockEntity fcr, ServerPlayer player,
                       byte op, byte missionId, @Nullable BlockPos rack,
                       boolean hasPoint, Vec3 point, long shipId) {
        switch (op) {
            case NEW_PG -> {
                AirbornePgMission m = createPg();
                if (m == null) {
                    player.displayClientMessage(Component.literal("§c任务已满"), true);
                    return;
                }
                selectedId = m.id;
                player.displayClientMessage(Component.literal("§a新建精确制导任务 #" + m.id), true);
            }
            case DELETE -> {
                AirbornePgMission m = get(missionId != 0 ? missionId : selectedId);
                if (m == null) return;
                missions.remove(m);
                if (selectedId == m.id) selectedId = missions.isEmpty() ? 0 : missions.get(0).id;
                player.displayClientMessage(Component.literal("§e已删除任务 #" + m.id), true);
            }
            case PAUSE -> {
                AirbornePgMission m = get(missionId != 0 ? missionId : selectedId);
                if (m != null && m.status == AirbornePgMission.ACTIVE) {
                    m.status = AirbornePgMission.PAUSED;
                    player.displayClientMessage(Component.literal("§e任务 #" + m.id + " 暂停"), true);
                }
            }
            case RESUME, START -> {
                AirbornePgMission m = ensureSelected(missionId);
                if (m == null || m.legs.isEmpty()) {
                    player.displayClientMessage(Component.literal("§c先在地图上装定目标"), true);
                    return;
                }
                m.status = AirbornePgMission.ACTIVE;
                AirbornePgMission.Leg next = m.nextPlanned();
                if (next != null) fcr.setGpsPoint(next.aim, next.shipId);
                player.displayClientMessage(Component.literal("§a任务 #" + m.id
                        + (m.autoDrop ? " 全自动" : " 半自动") + " 开始"), true);
            }
            case TOGGLE_AUTO -> {
                AirbornePgMission m = ensureSelected(missionId);
                if (m == null) return;
                m.autoDrop = !m.autoDrop;
                player.displayClientMessage(Component.literal(m.autoDrop ? "§a全自动发射" : "§e半自动发射"), true);
            }
            case SELECT -> {
                if (get(missionId) != null) selectedId = missionId;
            }
            case BIND_PYLON -> {
                AirbornePgMission m = ensureOrCreate(player);
                if (m == null) return;
                if (rack == null) {
                    bindRack = null;
                    return;
                }
                if (!sameShip(sl, fcr.getBlockPos(), rack)) {
                    player.displayClientMessage(Component.literal("§c挂架不在本机"), true);
                    return;
                }
                var slot = LaserPodRackScan.classify(sl.getBlockState(rack), rack, sl.getBlockEntity(rack));
                if (slot == null || !LaserPodRackScan.isPgWeaponKind(slot.kind()) || !slot.loaded()) {
                    player.displayClientMessage(Component.literal("§c请选择已装载的 GPS 挂架（炸弹/巡航/AGM/ARM/弹道）"), true);
                    return;
                }
                bindRack = rack.immutable();
                player.displayClientMessage(Component.literal("§a已选 " + LaserPodRackScan.zhName(slot.kind(), slot.count())), true);
            }
            case ADD_POINT -> {
                if (!hasPoint || point == null) return;
                addLeg(sl, fcr, player, rack, point, 0L);
            }
            case ADD_SHIP -> {
                if (shipId == 0L) return;
                Vec3 pos = shipWorldPos(sl, shipId, hasPoint ? point : null);
                addLeg(sl, fcr, player, rack, pos, shipId);
            }
            case ADD_EMITTER -> {
                if (!hasPoint || point == null) return;
                addArmEmitter(sl, fcr, player, rack, point, shipId);
            }
            case UNDO_LEG -> {
                AirbornePgMission m = ensureSelected(missionId);
                if (m == null || m.legs.isEmpty()) return;
                for (int i = m.legs.size() - 1; i >= 0; i--) {
                    if (m.legs.get(i).state == AirbornePgMission.LEG_PLAN) {
                        m.legs.remove(i);
                        player.displayClientMessage(Component.literal("§e已撤销上一标记"), true);
                        return;
                    }
                }
            }
            case DROP_NOW -> {
                AirbornePgMission m = ensureSelected(missionId);
                if (m == null) return;
                AirbornePgMission.Leg leg = m.nextInRing();
                if (leg == null) leg = m.nextPlanned();
                if (leg == null) {
                    player.displayClientMessage(Component.literal("§c没有待投弹药"), true);
                    return;
                }
                if (!leg.inRing) player.displayClientMessage(Component.literal("§eUNSAFE " + pgVerb(leg.kind)), true);
                dropLeg(sl, fcr, m, leg, player);
            }
            case CYCLE_ORD_PF -> {
                byte n = fcr.cycleOrdnanceProfile();
                player.displayClientMessage(Component.literal("§a机载弹道 "
                        + com.yourname.radaraddon.ordnance.OrdinanceFirePlan.airborneZh(n)), true);
            }
            default -> {
            }
        }
        fcr.setChanged();
        fcr.forceSync();
    }

    private void addLeg(ServerLevel sl, AirborneFcrBlockEntity fcr, ServerPlayer player,
                        @Nullable BlockPos prefer, Vec3 aim, long shipId) {
        AirbornePgMission m = ensureOrCreate(player);
        if (m == null) return;
        if (m.legs.size() >= AirbornePgMission.MAX_LEGS) {
            player.displayClientMessage(Component.literal("§c标记已满"), true);
            return;
        }
        if (m.status == AirbornePgMission.DONE) m.status = AirbornePgMission.EDIT;
        BlockPos rack = pickBombRack(sl, fcr, m, prefer);
        if (rack == null) {
            fcr.setGpsPoint(aim, shipId);
            player.displayClientMessage(Component.literal("§a已装定 GPS，没有空闲任务挂架（仍可从 STORES 发射）"), true);
            return;
        }
        var slot = LaserPodRackScan.classify(sl.getBlockState(rack), rack, sl.getBlockEntity(rack));
        AirbornePgMission.Leg leg = new AirbornePgMission.Leg();
        leg.rack = rack.immutable();
        leg.kind = slot != null ? slot.kind() : 3;
        leg.aim = aim;
        leg.shipId = shipId;
        leg.state = AirbornePgMission.LEG_PLAN;
        m.legs.add(leg);
        bindRack = nextFreeBomb(sl, fcr, m);
        fcr.setGpsPoint(aim, shipId);
        String where = shipId != 0L
                ? ("VS #" + shipId)
                : String.format("%.0f %.0f %.0f", aim.x, aim.y, aim.z);
        player.displayClientMessage(Component.literal("§a" + pgTag(leg.kind) + " 标记 " + m.legs.size() + " → " + where), true);
    }

    private void addArmEmitter(ServerLevel sl, AirborneFcrBlockEntity fcr, ServerPlayer player,
                               @Nullable BlockPos prefer, Vec3 point, long shipId) {
        if (!AirborneEsmPlots.hasPoweredEsm(sl, fcr.getBlockPos())) {
            player.displayClientMessage(Component.literal("§c需要本机 ESM 开机才能看见辐射源"), true);
            return;
        }
        var hit = AirborneEsmPlots.nearestEmitter(sl, point, shipId);
        if (hit == null) {
            player.displayClientMessage(Component.literal("§c没有找到开机雷达"), true);
            return;
        }
        AirbornePgMission m = ensureOrCreate(player);
        if (m == null) return;
        if (m.legs.size() >= AirbornePgMission.MAX_LEGS) {
            player.displayClientMessage(Component.literal("§c标记已满"), true);
            return;
        }
        if (m.status == AirbornePgMission.DONE) m.status = AirbornePgMission.EDIT;
        BlockPos rack = pickArmRack(sl, fcr, m, prefer);
        if (rack == null) {
            player.displayClientMessage(Component.literal("§c没有空闲反辐射挂架"), true);
            return;
        }
        Vec3 aim = com.yourname.radaraddon.guidance.RadiatingEmitterIndex.worldPos(sl, hit.rf());
        AirbornePgMission.Leg leg = new AirbornePgMission.Leg();
        leg.rack = rack.immutable();
        leg.kind = 15;
        leg.aim = aim;
        leg.shipId = hit.shipId();
        leg.emitter = hit.pos().immutable();
        leg.state = AirbornePgMission.LEG_PLAN;
        m.legs.add(leg);
        bindRack = nextFreeArm(sl, fcr, m);
        fcr.setGpsPoint(aim, hit.shipId());
        String where = hit.shipId() != 0L ? ("VS #" + hit.shipId()) : "RF";
        player.displayClientMessage(Component.literal("§aARM 标定 " + m.legs.size() + " → " + where), true);
    }

    @Nullable
    private BlockPos pickBombRack(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m,
                                  @Nullable BlockPos prefer) {
        BlockPos want = prefer != null ? prefer : bindRack;
        if (want != null && sameShip(sl, fcr.getBlockPos(), want) && rackHasFreeBomb(sl, m, want)) {
            return want.immutable();
        }
        return nextFreeBomb(sl, fcr, m);
    }

    @Nullable
    private BlockPos pickArmRack(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m,
                                 @Nullable BlockPos prefer) {
        BlockPos want = prefer != null ? prefer : bindRack;
        if (want != null && sameShip(sl, fcr.getBlockPos(), want) && rackHasFreeArm(sl, m, want)) {
            return want.immutable();
        }
        return nextFreeArm(sl, fcr, m);
    }

    private boolean rackHasFree(ServerLevel sl, AirbornePgMission m, BlockPos rack, boolean arm) {
        var slot = LaserPodRackScan.classify(sl.getBlockState(rack), rack, sl.getBlockEntity(rack));
        if (slot == null || !slot.loaded()) return false;
        if (arm) {
            if (!LaserPodRackScan.isArmKind(slot.kind())) return false;
        } else if (!LaserPodRackScan.isPgWeaponKind(slot.kind()) || LaserPodRackScan.isArmKind(slot.kind())) {
            return false;
        }
        int cap = Math.max(1, slot.count());
        int used = 0;
        for (AirbornePgMission.Leg l : m.legs) {
            if (rack.equals(l.rack) && l.state == AirbornePgMission.LEG_PLAN) used++;
        }
        return used < cap;
    }

    private boolean rackHasFreeBomb(ServerLevel sl, AirbornePgMission m, BlockPos rack) {
        return rackHasFree(sl, m, rack, false);
    }

    private boolean rackHasFreeArm(ServerLevel sl, AirbornePgMission m, BlockPos rack) {
        return rackHasFree(sl, m, rack, true);
    }

    @Nullable
    private BlockPos nextFreeBomb(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m) {
        return nextFree(sl, fcr, m, false);
    }

    @Nullable
    private BlockPos nextFreeArm(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m) {
        return nextFree(sl, fcr, m, true);
    }

    @Nullable
    private BlockPos nextFree(ServerLevel sl, AirborneFcrBlockEntity fcr, AirbornePgMission m, boolean arm) {
        List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, fcr.getBlockPos(), LaserPodRackScan.FCR_MAX_SLOTS);
        for (LaserPodRackScan.Slot s : slots) {
            if (s == null || s.pos() == null) continue;
            if (rackHasFree(sl, m, s.pos(), arm)) return s.pos().immutable();
        }
        return null;
    }

    @Nullable
    private AirbornePgMission createPg() {
        if (missions.size() >= AirbornePgMission.MAX_MISSIONS) return null;
        byte id = 1;
        while (get(id) != null && id < 16) id++;
        AirbornePgMission m = new AirbornePgMission(id);
        missions.add(m);
        selectedId = id;
        return m;
    }

    @Nullable
    private AirbornePgMission ensureSelected(byte missionId) {
        AirbornePgMission m = get(missionId != 0 ? missionId : selectedId);
        if (m != null) selectedId = m.id;
        return m;
    }

    @Nullable
    private AirbornePgMission ensureOrCreate(ServerPlayer player) {
        AirbornePgMission m = selected();
        if (m != null) return m;
        m = createPg();
        if (m == null) player.displayClientMessage(Component.literal("§c任务已满"), true);
        return m;
    }

    private static String pgTag(byte kind) {
        if (LaserPodRackScan.isOrdinanceKind(kind)) return "HAS";
        if (LaserPodRackScan.isArmKind(kind)) return "ARM";
        if (LaserPodRackScan.isOpticalMitlKind(kind)) return "TVG";
        if (LaserPodRackScan.isAgmKind(kind)) return "AGM";
        if (LaserPodRackScan.isCruiseKind(kind)) return kind == 28 ? "NCR" : "CRU";
        if (kind == 22) return "NUKE";
        if (LaserPodRackScan.isAirMineKind(kind)) return "MINE";
        if (LaserPodRackScan.isGlideKind(kind)) return "GLD";
        if (LaserPodRackScan.isBombKind(kind) && !LaserPodRackScan.isJdamKind(kind)) return "BOMB";
        return "JDAM";
    }

    private static String pgVerb(byte kind) {
        if (LaserPodRackScan.isOrdinanceKind(kind)) return "弹道发射";
        if (LaserPodRackScan.isArmKind(kind)) return "ARM 发射";
        if (LaserPodRackScan.isOpticalMitlKind(kind)) return "光学弹发射";
        if (LaserPodRackScan.isAgmKind(kind)) return "AGM 发射";
        if (LaserPodRackScan.isCruiseKind(kind)) return "巡航发射";
        if (kind == 22) return "核航弹投放";
        if (LaserPodRackScan.isAirMineKind(kind)) return "布雷投放";
        if (LaserPodRackScan.isGlideKind(kind)) return "滑翔炸弹投放";
        if (LaserPodRackScan.isBombKind(kind) && !LaserPodRackScan.isJdamKind(kind)) return "航弹投放";
        return "JDAM 投放";
    }

    private static Vec3 shipWorldPos(ServerLevel sl, long shipId, @Nullable Vec3 fallback) {
        if (sl != null && shipId != 0L) {
            var opt = VsShipCache.get(sl, shipId);
            if (opt.isEmpty()) {
                VsShipCache.update(sl);
                opt = VsShipCache.get(sl, shipId);
            }
            if (opt.isPresent()) return opt.get().pos();
            for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
                if (VS2ReflectionHelper.getShipId(ship) != shipId) continue;
                Vec3 p = VS2ReflectionHelper.getShipPos(ship);
                if (p != null) return p;
            }
        }
        if (fallback != null && fallback.lengthSqr() > 1) return fallback;
        return Vec3.ZERO;
    }

    private static boolean sameShip(ServerLevel sl, BlockPos a, BlockPos b) {
        if (!VS2ReflectionHelper.isVS2Present()) return a.distSqr(b) <= 96 * 96;
        Object sa = VS2ReflectionHelper.getShipManagingPos(sl, a);
        Object sb = VS2ReflectionHelper.getShipManagingPos(sl, b);
        if (sa == null && sb == null) return a.distSqr(b) <= 96 * 96;
        if (sa == null || sb == null) return false;
        return VS2ReflectionHelper.getShipId(sa) == VS2ReflectionHelper.getShipId(sb);
    }

    public int fingerprint() {
        int fp = selectedId * 31 + missions.size();
        if (bindRack != null) fp = 31 * fp + bindRack.hashCode();
        fp = 31 * fp + Float.floatToIntBits(maxRange);
        for (AirbornePgMission m : missions) {
            fp = 31 * fp + m.id;
            fp = 31 * fp + m.status;
            fp = 31 * fp + (m.autoDrop ? 1 : 0);
            fp = 31 * fp + m.legs.size();
            for (AirbornePgMission.Leg l : m.legs) {
                fp = 31 * fp + l.state;
                fp = 31 * fp + l.munitionId;
                fp = 31 * fp + (l.inRing ? 1 : 0);
                fp = 31 * fp + Float.floatToIntBits(l.etaSec);
            }
        }
        return fp;
    }

    public boolean shouldSync(int tick) {
        int fp = fingerprint();
        if (fp != lastFp || tick % 10 == 0) {
            lastFp = fp;
            return true;
        }
        return false;
    }

    public void save(CompoundTag parent) {
        CompoundTag t = new CompoundTag();
        t.putByte("sel", selectedId);
        if (bindRack != null) {
            t.putInt("bx", bindRack.getX());
            t.putInt("by", bindRack.getY());
            t.putInt("bz", bindRack.getZ());
        }
        ListTag list = new ListTag();
        for (AirbornePgMission m : missions) list.add(m.save());
        t.put("ms", list);
        parent.put("pg_board", t);
    }

    public void load(CompoundTag parent) {
        missions.clear();
        selectedId = 0;
        bindRack = null;
        if (!parent.contains("pg_board")) return;
        CompoundTag t = parent.getCompound("pg_board");
        selectedId = t.getByte("sel");
        if (t.contains("bx")) bindRack = new BlockPos(t.getInt("bx"), t.getInt("by"), t.getInt("bz"));
        ListTag list = t.getList("ms", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && missions.size() < AirbornePgMission.MAX_MISSIONS; i++) {
            missions.add(AirbornePgMission.load(list.getCompound(i)));
        }
        if (get(selectedId) == null) selectedId = missions.isEmpty() ? 0 : missions.get(0).id;
    }
}
