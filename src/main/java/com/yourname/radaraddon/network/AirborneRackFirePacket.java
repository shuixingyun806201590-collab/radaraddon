package com.yourname.radaraddon.network;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.LaserPodRackFire;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/** 机载 HUD：发射同船挂架。反辐射允许无锁。发射后按火控同样绑定 target_ship。 */
public class AirborneRackFirePacket {
    public final int rail;
    public final byte expectedKind;
    public final BlockPos radarPos;
    public final BlockPos rackPos;
    /** 客户端导引头请求。0 不是红外锁，服务端仍要自己判定捕获。 */
    public final long seekerShipId;

    public AirborneRackFirePacket(BlockPos radarPos, BlockPos rackPos) {
        this(radarPos, rackPos, 0L);
    }

    public AirborneRackFirePacket(BlockPos radarPos, BlockPos rackPos, long seekerShipId) {
        this(radarPos, rackPos, seekerShipId, 0, (byte) 0);
    }

    public AirborneRackFirePacket(BlockPos radarPos, BlockPos rackPos, long seekerShipId, int rail, byte expectedKind) {
        this.rail = rail;
        this.expectedKind = expectedKind;
        this.radarPos = radarPos;
        this.rackPos = rackPos;
        this.seekerShipId = seekerShipId;
    }

    public static void encode(AirborneRackFirePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.radarPos);
        buf.writeBlockPos(p.rackPos);
        buf.writeVarLong(p.seekerShipId);
        buf.writeByte(p.rail);
        buf.writeByte(p.expectedKind);
    }

    public static AirborneRackFirePacket decode(FriendlyByteBuf buf) {
        return new AirborneRackFirePacket(buf.readBlockPos(), buf.readBlockPos(), buf.readVarLong(), buf.readUnsignedByte(), buf.readByte());
    }

    public static void handle(AirborneRackFirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.radarPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = sl.getBlockEntity(pkt.radarPos);
            if (be instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity) {
                boolean ok = com.yourname.radaraddon.wingman.WingmanOps.tryFireFromStation(
                        sl, player, pkt.radarPos, pkt.rackPos, pkt.rail, pkt.expectedKind);
                if (!ok) {
                    player.displayClientMessage(Component.literal("§c发射失败"), true);
                } else {
                    long lock = pkt.seekerShipId != 0L
                            ? pkt.seekerShipId
                            : com.yourname.radaraddon.wingman.WingmanOps.lockOf(sl, pkt.radarPos);
                    if (lock != 0L && pkt.rail == 0) {
                        Vec3 spawn = com.yourname.radaraddon.bread.cannon.ContraptionRackAccess
                                .spawnWorldFor(sl, pkt.rackPos);
                        BlockPos bindAt = spawn != null ? BlockPos.containing(spawn) : pkt.rackPos;
                        bindGuidance(sl, bindAt, lock, false, (byte) 0);
                    }
                    player.displayClientMessage(Component.literal("§a僚机发射"), true);
                }
                ctx.get().setPacketHandled(true);
                return;
            }
            com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr = null;
            AirborneRadarBlockEntity radar = null;
            if (be instanceof AirborneRadarBlockEntity r) {
                radar = r;
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity f) {
                fcr = f;
            } else {
                return;
            }
            if (fcr == null) fcr = AirborneCrewBus.findFcr(sl, pkt.radarPos);
            if ((radar != null && !radar.isPowered()) || (fcr != null && !fcr.isPowered())) {
                player.displayClientMessage(Component.literal("§c座舱未开机"), true);
                return;
            }
            LaserPodRackScan.invalidateCacheNear(pkt.radarPos);
            List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, pkt.radarPos, LaserPodRackScan.FCR_MAX_SLOTS);
            LaserPodRackScan.Slot hit = null;
            for (LaserPodRackScan.Slot s : slots) {
                if (s.pos().equals(pkt.rackPos) && s.loaded()) {
                    hit = s;
                    break;
                }
            }
            if (hit == null && sameShip(sl, pkt.radarPos, pkt.rackPos)) {
                var live = LaserPodRackScan.classify(sl.getBlockState(pkt.rackPos), pkt.rackPos, sl.getBlockEntity(pkt.rackPos));
                if (live != null && live.loaded()) hit = live;
            }
            if (pkt.rail != 0 && hit != null) hit = hit.selectedRail(pkt.rail, pkt.expectedKind);
            if (hit == null) {
                player.displayClientMessage(Component.literal("§c武器不可用"), true);
                return;
            }
            String deny = com.yourname.radaraddon.munition.MunitionLoad.denyReason(sl, pkt.rackPos, hit);
            if (deny != null) {
                player.displayClientMessage(Component.literal(deny), true);
                return;
            }
            if (LaserPodRackScan.isLmurKind(hit.kind())) {
                if (pkt.rail != 0) return;
                var source = radar != null ? radar : fcr != null ? fcr.pairedRadar(sl) : null;
                if (com.yourname.radaraddon.eo.LmurLaunches.airborne(player, pkt.rackPos, pkt.radarPos, source)) {
                    if (source != null) source.forceSync();
                    if (fcr != null) fcr.forceSync();
                }
                return;
            }
            // Kh-38MT launches only on an infrared lock from the targeting pod (its launcher refuses anything else);
            // say so instead of a bare "发射失败".
            if (hit.kind() == LaserPodRackScan.KIND_KH38MT) {
                player.displayClientMessage(Component.literal("§eKh-38MT 需在光电吊舱里红外锁定后发射（进吊舱 → 热像 → F 锁定 → 开火）"), true);
                return;
            }
            // Fleet rounds (60..77) fire by the rules of the old kind they shared (FleetRackKinds.base).
            boolean isArm = com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind()) == 15;
            // 飞行员导引头（HUD 选中反辐射挂架按 K）锁定的源：发射时导弹直接锁它
            com.yourname.radaraddon.guidance.ArmPilotLockState armLock = isArm
                    ? com.yourname.radaraddon.guidance.ArmPilotLock.lockFor(player, pkt.radarPos) : null;
            BlockPos armEmitter = armLock != null ? armLock.emitter() : null;
            long armShip = armLock != null ? armLock.ship() : 0L;
            boolean isAa = hit.kind() == 21;
            boolean isRocket = LaserPodRackScan.isRocketKind(hit.kind());
            boolean isDecoy = LaserPodRackScan.isDecoyKind(hit.kind());
            boolean isBomb = LaserPodRackScan.isBombKind(hit.kind());
            boolean isDumb = LaserPodRackScan.isDumbBombKind(hit.kind());
            boolean isUmpk = sl.getBlockState(pkt.rackPos).getBlock() instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock heavy
                    && heavy.type.glide();
            boolean isLineCharge = LaserPodRackScan.isLineChargeKind(hit.kind());
            boolean isAgm = LaserPodRackScan.isAgmKind(hit.kind());
            boolean isOptical = LaserPodRackScan.isOpticalMitlKind(hit.kind());
            boolean isLaser = LaserPodRackScan.isLaserSeekerKind(hit.kind());
            boolean isCruise = LaserPodRackScan.isCruiseKind(hit.kind());
            boolean irAam = com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind()) == 13 || com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind()) == 16;
            boolean gpsCapable = (!isDumb && isBomb) || isAgm || isCruise || isOptical
                    || LaserPodRackScan.isOrdinanceKind(hit.kind());
            long gpsShip = (fcr != null && fcr.hasGps()) ? fcr.gpsShipId() : 0L;
            long targetId = 0L;
            if (radar != null) {
                targetId = radar.getPrimaryLockedShipId();
                if (targetId == 0L && radar.getLockedShipIds() != null && !radar.getLockedShipIds().isEmpty()) {
                    targetId = radar.getLockedShipIds().get(0);
                }
            }
            if (targetId == 0L && fcr != null) {
                targetId = fcr.fireTargetId(sl);
            }
            // 武器官 GPS 锁舰：座舱雷达没锁时也要用，不能只看 airborne radar
            if (gpsShip != 0L && (gpsCapable || LaserPodRackScan.isRadarSeekerKind(hit.kind()))) {
                targetId = gpsShip;
            }
            com.yourname.radaraddon.guidance.aam.IrLaunchDecision ir = null;
            if (irAam) {
                ir = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.evaluate(
                        sl, player, pkt.radarPos, pkt.rackPos, targetId, pkt.seekerShipId,
                        sameShip(sl, pkt.radarPos, pkt.rackPos),
                        NetworkGuards.requireNearBlock(player, pkt.rackPos, NetworkGuards.DEFAULT_BLOCK_RANGE),
                        com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind()));
                if (!ir.captured()) {
                    player.displayClientMessage(Component.literal(ir.message), true);
                    return;
                }
                targetId = ir.targetId;
            } else if (pkt.seekerShipId != 0L && targetId == 0L) {
                targetId = pkt.seekerShipId;
            }
            boolean gpsCoordOk = fcr != null && fcr.hasGps() && gpsShip == 0L && gpsCapable;
            AirborneRadarBlockEntity launchRadar = radar != null ? radar : fcr != null ? fcr.pairedRadar(sl) : null;
            boolean radarShot = !isArm && !irAam && (LaserPodRackScan.isRadarSeekerKind(hit.kind())
                    || pkt.rail != 0 && com.yourname.radaraddon.fleet.FleetRackKinds.isFleetRadarKind(hit.kind()));
            // EO head-aim support retains its own optical contract; GPS/client target ids do not create RF tracks.
            boolean eoCue = launchRadar != null && targetId != 0L && launchRadar.getEoLockId() == targetId;
            BlockPos rfRadarPos = radarShot && !eoCue && launchRadar != null ? launchRadar.getBlockPos() : null;
            if (radarShot && !eoCue && !stableRadarShot(launchRadar, targetId)) {
                player.displayClientMessage(Component.literal("§e雷达航迹尚未稳定，暂不能发射"), true);
                return;
            }
            if (targetId == 0L && !irAam && !isArm && !isAa && !isRocket && !isDecoy && !isOptical && !isDumb && !isUmpk && !isLineCharge && !gpsCoordOk) {
                player.displayClientMessage(Component.literal("§c请先锁定目标"), true);
                return;
            }
            if (fcr != null && isBomb && fcr.lastCcrp() != null && !fcr.lastCcrp().inBasket()) {
                player.displayClientMessage(Component.literal("§eUNSAFE 投放"), true);
            }
            if (targetId != 0L) {
                player.getPersistentData().putLong("locked_ship", targetId);
            }
            Vec3 pendingAim = null;
            long pendingShip = 0L;
            AirbornePgMission.Leg planned = fcr != null && pkt.rail == 0 ? fcr.pgBoard().plannedLegForRack(pkt.rackPos) : null;
            if (planned != null) {
                pendingAim = planned.aim;
                pendingShip = planned.shipId;
            } else if (targetId != 0L && !isArm && !isAa && !isRocket && !isDecoy && !isDumb) {
                if (isAgm || (pkt.rail != 0 && com.yourname.radaraddon.fleet.FleetRackKinds.isFleetRadarKind(hit.kind())) || LaserPodRackScan.isRadarSeekerKind(hit.kind())
                        || LaserPodRackScan.isOrdinanceKind(hit.kind()) || gpsShip != 0L) {
                    pendingShip = targetId;
                }
                if (isBomb || isLaser) {
                    pendingAim = shipImpactOrCenter(sl, targetId);
                    if (pendingShip == 0L) pendingShip = targetId;
                }
            } else if (gpsCoordOk) {
                pendingAim = fcr.resolveAim(sl);
            }
            if (rfRadarPos != null) {
                pendingShip = targetId;
                pendingAim = com.yourname.radaraddon.guidance.RadarGuidanceLink.position(launchRadar.getRadarObservation(targetId));
                com.yourname.radaraddon.guidance.RadarGuidanceLink.beginAirborneLaunch(rfRadarPos, targetId);
            }
            if (irAam && ir != null) {
                // 红外：导引头捕获的热源（可以是玩家/生物/干扰弹）当初始指向，不带坐标
                com.yourname.radaraddon.airborne.PendingPgBind.begin(null, ir.targetId, ir.shotId, ir.irCue);
            } else {
                com.yourname.radaraddon.airborne.PendingPgBind.begin(pendingAim, pendingShip,
                        ir != null ? ir.shotId : 0L);
            }
            boolean ok;
            try {
                if (pkt.rail != 0) {
                    ok = com.yourname.radaraddon.bread.cannon.RackMunitionLaunch.fireCombined(sl, pkt.rackPos, pkt.rail, pkt.expectedKind);
                } else if (LaserPodRackScan.isOrdinanceKind(hit.kind()) && pendingShip != 0L) {
                    com.yourname.radaraddon.GuidanceMode mode = radar != null
                            ? radar.getGuidanceMode()
                            : com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;
                    ok = com.yourname.radaraddon.ordnance.OrdinanceLaunch.tryFire(sl, pkt.rackPos,
                            com.yourname.radaraddon.ordnance.OrdinanceFirePlan.sam(
                                    mode, pendingShip, pendingAim));
                    if (!ok) ok = LaserPodRackScan.fire(sl, pkt.rackPos);
                } else {
                    ok = LaserPodRackScan.fire(sl, pkt.rackPos);
                }
                if (!ok && pkt.rail == 0) ok = LaserPodRackFire.fireDirect(sl, pkt.rackPos);
            } finally {
                com.yourname.radaraddon.airborne.PendingPgBind.end();
                if (rfRadarPos != null) com.yourname.radaraddon.guidance.RadarGuidanceLink.endAirborneLaunch();
            }
            Entity spawned = com.yourname.radaraddon.airborne.PendingPgBind.spawned();
            if (!ok) {
                if (isDecoy) {
                    var pos = pkt.rackPos;
                    var block = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl,pos);
                    String reason;
                    if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(sl,pos)) reason="车组正在接管该挂点";
                    else if (!(block instanceof com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity cm)) reason="挂点数据未就绪";
                    else if (cm.getAmmo()<=0) reason="已空";
                    else if (cm.getLastFireTick()<=sl.getGameTime() && sl.getGameTime()-cm.getLastFireTick()<com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps.FIRE_INTERVAL) reason="冷却中";
                    else if (!com.yourname.radaraddon.munition.MunitionLoad.canFire(sl,pos)) reason="挂点状态不同步";
                    else reason="未收到生成回执";
                    player.displayClientMessage(Component.literal("§e诱饵弹 · "+reason),true);
                    if (!reason.equals("冷却中")) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ConvoyHUD] decoy rejected reason={} pos={} rail={} tick={}",reason,pos,pkt.rail,sl.getGameTime());
                    return;
                }
                if (ir != null) {
                    com.yourname.radaraddon.guidance.aam.IrShotTrace.note(ir.shotId, "spawn", "fail");
                }
                player.displayClientMessage(Component.literal("§c发射失败"), true);
                return;
            }
            if (rfRadarPos != null && spawned != null)
                FcrWeaponActionPacket.bindAirborneEntity(sl, spawned, pendingShip, rfRadarPos);
            if (irAam) {
                if (!com.yourname.radaraddon.airborne.PendingPgBind.committed()) {
                    com.yourname.radaraddon.guidance.aam.IrShotTrace.note(ir.shotId, "spawn", "missing");
                    player.displayClientMessage(Component.literal("§c红外未交接"), true);
                    return;
                }
                com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(spawned);
                com.yourname.radaraddon.guidance.aam.IrShotTrace.note(ir.shotId, "bind", "entity");
                BreadMissileVsSafety.scheduleUnstickIfRidingMunition(sl, player);
                LaserPodRackScan.invalidateCacheNear(pkt.radarPos);
                player.displayClientMessage(Component.literal("§a红外已交接"), true);
                if (radar != null) radar.forceSync();
                if (fcr != null) fcr.forceSync();
                ctx.get().setPacketHandled(true);
                return;
            }
            LaserPodRackScan.invalidateCacheNear(pkt.radarPos);
            BreadMissileVsSafety.scheduleUnstickIfRidingMunition(sl, player);
            if (ok && (isRocket || isDecoy || isDumb)) {
                player.displayClientMessage(Component.literal(isDecoy
                        ? "§a喷洒 " + hit.label()
                        : isDumb
                        ? "§a投放 " + hit.label()
                        : "§a发射 " + hit.label() + " → 无制导直射"), true);
                if (radar != null) radar.forceSync();
                if (fcr != null) fcr.forceSync();
                ctx.get().setPacketHandled(true);
                return;
            }
            Vec3 missionAim = fcr != null && pkt.rail == 0 ? fcr.pgBoard().consumeManualFire(sl, fcr, pkt.rackPos) : null;
            if (isUmpk) {
                // Same GPS mission/store sources, but no point is also a valid unpowered release.
                Vec3 fixedAim = missionAim != null ? missionAim : pendingAim;
                if (spawned != null) {
                    if (fixedAim != null) com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(spawned, fixedAim);
                    spawned.getPersistentData().putBoolean("radaraddon_gps_only", true);
                    MissileGuidanceSystem.releaseToBreadGps(spawned);
                }
                player.displayClientMessage(Component.literal("§a投放滑翔炸弹"), true);
                if (radar != null) radar.forceSync();
                if (fcr != null) fcr.forceSync();
                ctx.get().setPacketHandled(true);
                return;
            }
            if (pkt.rail != 0 && spawned != null) {
                com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(spawned);
                if (pendingShip != 0L) {
                    if (hit.kind() == 14 || hit.kind() == 17)
                        com.yourname.radaraddon.combat.MunitionFlightBudget.markFarActiveIns(spawned);
                    stampStableShipAim(sl, spawned, pendingShip);
                }
            } else if (missionAim != null) {
                // 任务腿已 bindAndTag：勿再用 FCR 锁舰 register，否则 GPS AGM 被抢舵
            } else if (isArm && armEmitter != null) {
                bindArm(sl, pkt.rackPos, armShip, armEmitter);
            } else if (pendingShip != 0L) {
                bindGuidance(sl, pkt.rackPos, pendingShip, isArm, hit.kind(), rfRadarPos);
            } else if (pendingAim != null) {
                tagGpsNearby(sl, pkt.rackPos, pendingAim);
            } else if (gpsCoordOk) {
                Vec3 aim = fcr.resolveAim(sl);
                if (aim != null) tagGpsNearby(sl, pkt.rackPos, aim);
                else bindGuidance(sl, pkt.rackPos, targetId, isArm, hit.kind(), rfRadarPos);
            } else {
                bindGuidance(sl, pkt.rackPos, targetId, isArm, hit.kind(), rfRadarPos);
            }
            player.displayClientMessage(Component.literal("§a发射 " + hit.label()), true);
            if (radar != null) radar.forceSync();
            if (fcr != null) fcr.forceSync();
        });
        ctx.get().setPacketHandled(true);
    }

    private static void bindArm(ServerLevel sl, BlockPos rackPos, long preferShip, BlockPos emitter) {
        Entity munition = FcrWeaponActionPacket.tagArmNearby(sl, rackPos, preferShip, emitter);
        if (munition == null) {
            sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1,
                    () -> FcrWeaponActionPacket.tagArmNearby(sl, rackPos, preferShip, emitter)));
        }
    }

    private static void bindGuidance(ServerLevel sl, BlockPos rackPos, long targetId, boolean isArm, byte rackKind) {
        bindGuidance(sl, rackPos, targetId, isArm, rackKind, null);
    }

    private static void bindGuidance(ServerLevel sl, BlockPos rackPos, long targetId, boolean isArm, byte rackKind,
                                     @Nullable BlockPos radarPos) {
        final byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(rackKind);
        if (isArm) {
            Entity munition = FcrWeaponActionPacket.tagArmNearby(sl, rackPos, targetId);
            if (munition == null) {
                sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1,
                        () -> FcrWeaponActionPacket.tagArmNearby(sl, rackPos, targetId)));
            }
            return;
        }
        Entity exact = radarPos == null ? null : com.yourname.radaraddon.airborne.PendingPgBind.spawned();
        Entity munition = exact != null ? FcrWeaponActionPacket.bindAirborneEntity(sl, exact, targetId, radarPos)
                : FcrWeaponActionPacket.tagNearby(sl, rackPos, targetId, radarPos);
        if (munition != null) {
            try {
                com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(munition);
                if (LaserPodRackScan.isOrdinanceKind(kind)) {
                    stampOrdinance(sl, rackPos, munition, targetId, true, null);
                }
                if ((kind == 14 || kind == 17)
                        && targetId != 0L) {
                    com.yourname.radaraddon.combat.MunitionFlightBudget.markFarActiveIns(munition);
                }
                stampStableShipAim(sl, munition, targetId);
            } catch (Throwable ignored) {
            }
        } else {
            sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1, () -> {
                Entity late = FcrWeaponActionPacket.tagNearby(sl, rackPos, targetId, radarPos);
                if (late == null) return;
                try {
                    com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(late);
                    if (LaserPodRackScan.isOrdinanceKind(kind)) {
                        stampOrdinance(sl, rackPos, late, targetId, true, null);
                    }
                    if (kind == 14 || kind == 17) {
                        com.yourname.radaraddon.combat.MunitionFlightBudget.markFarActiveIns(late);
                    }
                    stampStableShipAim(sl, late, targetId);
                } catch (Throwable ignored) {
                }
            }));
        }
    }

    private static void tagGpsNearby(ServerLevel sl, BlockPos rackPos, Vec3 aim) {
        Entity e = FcrWeaponActionPacket.tagNearby(sl, rackPos, 0L);
        if (e != null) {
            AirbornePgBoard.applyGps(e, aim);
            e.getPersistentData().putBoolean("radaraddon_gps_only", true);
            stampOrdinance(sl, rackPos, e, 0L, false, aim);
            return;
        }
        sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 1, () -> {
            Entity late = FcrWeaponActionPacket.tagNearby(sl, rackPos, 0L);
            if (late == null) return;
            AirbornePgBoard.applyGps(late, aim);
            late.getPersistentData().putBoolean("radaraddon_gps_only", true);
            stampOrdinance(sl, rackPos, late, 0L, false, aim);
        }));
    }

    @Nullable
    private static Vec3 shipImpactOrCenter(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0L) return null;
        Vec3 voxel = WorldShipRayClip.firstVoxelOnShip(sl, shipId);
        if (voxel != null) return voxel;
        var opt = VsShipCache.get(sl, shipId);
        if (opt.isEmpty()) {
            VsShipCache.update(sl);
            opt = VsShipCache.get(sl, shipId);
        }
        if (opt.isEmpty()) return null;
        var ship = opt.get();
        return MissileGuidanceSystem.shipImpactAim(ship.pos(), ship.dx(), ship.dy(), ship.dz());
    }

    private static boolean sameShip(ServerLevel sl, BlockPos a, BlockPos b) {
        if (!VS2ReflectionHelper.isVS2Present()) {
            return a.distSqr(b) <= 96 * 96;
        }
        Object sa = VS2ReflectionHelper.getShipManagingPos(sl, a);
        Object sb = VS2ReflectionHelper.getShipManagingPos(sl, b);
        if (sa == null && sb == null) return a.distSqr(b) <= 96 * 96;
        if (sa == null || sb == null) return false;
        return VS2ReflectionHelper.getShipId(sa) == VS2ReflectionHelper.getShipId(sb);
    }

    private static void stampStableShipAim(ServerLevel sl, Entity munition, long shipId) {
        if (sl == null || munition == null || shipId == 0L) return;
        if (com.yourname.radaraddon.guidance.RadarGuidanceLink.managed(munition)) {
            var observation = com.yourname.radaraddon.guidance.RadarGuidanceLink.effective(sl, munition, shipId);
            com.yourname.radaraddon.guidance.RadarGuidanceLink.writeAim(munition, observation);
            if (observation != null && munition instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) {
                var nbt = munition.getPersistentData();
                nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVX, observation.vx);
                nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVY, observation.vy);
                nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVZ, observation.vz);
                nbt.putBoolean(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_HAS_TV, true);
            }
            return;
        }
        var cached = VsShipCache.get(sl, shipId);
        if (cached.isEmpty()) {
            VsShipCache.update(sl);
            cached = VsShipCache.get(sl, shipId);
        }
        if (cached.isEmpty()) return;
        var ship = cached.get();
        Vec3 fallback = MissileGuidanceSystem.shipImpactAim(
                munition.position(), ship.pos(), ship.dx(), ship.dy(), ship.dz());
        Vec3 aim = ShipAimSelector.resolve(sl, munition, shipId, fallback);
        Vec3 velocity = ShipAimSelector.pointVelocity(sl, munition, shipId, ship.vel());
        var nbt = munition.getPersistentData();
        nbt.putLong("target_ship", shipId);
        nbt.putDouble("target_x", aim.x);
        nbt.putDouble("target_y", aim.y);
        nbt.putDouble("target_z", aim.z);
        nbt.putDouble("x_target", aim.x);
        nbt.putDouble("y_target", aim.y);
        nbt.putDouble("z_target", aim.z);
        if (munition instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) {
            nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVX, velocity.x);
            nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVY, velocity.y);
            nbt.putDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_TVZ, velocity.z);
            nbt.putBoolean(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_HAS_TV, true);
        }
    }

    static boolean stableRadarShot(AirborneRadarBlockEntity radar, long target) {
        if (radar == null || target == 0L || !radar.isRfReady() || !radar.getRadarLockedShipIds().contains(target)) return false;
        var observation = radar.getRadarObservation(target);
        return observation != null && observation.stable();
    }

    private static void stampOrdinance(ServerLevel sl, BlockPos rackPos, Entity e, long shipId, boolean sam,
                                       @Nullable Vec3 gps) {
        if (!(e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity)) {
            return;
        }
        com.yourname.radaraddon.GuidanceMode mode = com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;
        com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr = null;
        try {
            fcr = AirborneCrewBus.findFcr(sl, rackPos);
            AirborneRadarBlockEntity ar = AirborneCrewBus.findRadar(sl, rackPos);
            if (ar != null) {
                mode = ar.getGuidanceMode();
            }
        } catch (Throwable ignored) {
        }
        byte pf = fcr != null ? fcr.ordnanceProfile()
                : (sam ? com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_SAM
                : com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM);
        if (shipId != 0L) {
            com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampFromRadar(e, mode, shipId, gps);
            return;
        }
        if (pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_SAM) {
            pf = com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM;
        }
        com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampProfile(e,
                pf, mode != com.yourname.radaraddon.GuidanceMode.PROPORTIONAL, shipId, gps);
    }
}
