package com.yourname.radaraddon.network;

import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.combat.CombatRangeConfig;

import com.yourname.radaraddon.FcrStrikeTracker;
import com.yourname.radaraddon.LaserPodRackFire;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 火控：扫描本船挂架 / 发射选定武器并绑定锁定目标。
 * action: 0=刷新列表 1=发射
 */
public class FcrWeaponActionPacket {
    public final BlockPos fcrPos;
    public final BlockPos rackPos;
    public final int action;
    public final int rail;
    public final byte expectedKind;

    public FcrWeaponActionPacket(BlockPos fcrPos, BlockPos rackPos, int action) {
        this(fcrPos, rackPos, action, 0, (byte) 0);
    }

    public FcrWeaponActionPacket(BlockPos fcrPos, BlockPos rackPos, int action, int rail, byte expectedKind) {
        this.rail = rail;
        this.expectedKind = expectedKind;
        this.fcrPos = fcrPos;
        this.rackPos = rackPos;
        this.action = action;
    }

    public static void encode(FcrWeaponActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeBlockPos(p.rackPos != null ? p.rackPos : BlockPos.ZERO);
        buf.writeVarInt(p.action);
        buf.writeByte(p.rail);
        buf.writeByte(p.expectedKind);
    }

    public static FcrWeaponActionPacket decode(FriendlyByteBuf buf) {
        return new FcrWeaponActionPacket(buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt(), buf.readUnsignedByte(), buf.readByte());
    }

    public static void handle(FcrWeaponActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            // 须开着这台火控的界面或人在旁边，不能远程发射任意火控挂架
            boolean menuThis = player.containerMenu instanceof com.yourname.radaraddon.menu.TrackingRadarMenu m
                    && pkt.fcrPos.equals(m.getBlockPos());
            if (!menuThis && !NetworkGuards.requireNearBlock(player, pkt.fcrPos)) return;
            BlockEntity be = sl.getBlockEntity(pkt.fcrPos);
            if (pkt.action == 2) {
                openFueler(sl, player, pkt.fcrPos);
                return;
            }
            if (!(be instanceof TrackingRadarBlockEntity fcr)) return;

            if (pkt.action == 0) {
                syncList(sl, player, pkt.fcrPos);
                return;
            }
            fire(sl, player, fcr, pkt.fcrPos, pkt.rackPos, false, pkt.rail, pkt.expectedKind);
        });
        ctx.get().setPacketHandled(true);
    }

    /**
     * 发射一具挂架（原 action 1 全部流程，FC-1 抽出供操作台火控席复用）。{@code console = true}：由操作台核心代坐在席位上的
     * 操作员发出，免"开着本火控界面"一门（距离 / 席位由核心自己校验）；其余检查（开机、挂架在本船清单、弹药就绪、
     * 锁定要求、射击计算机占用、IR 自主捕获）与界面发射完全相同，提示照发给该操作员。
     *
     * @return 发射成功（含重型防空的"发射程序已启动"）
     */
    public static boolean fire(ServerLevel sl, ServerPlayer player, TrackingRadarBlockEntity fcr, BlockPos fcrPos, BlockPos rackPos, boolean console) {
        return fire(sl, player, fcr, fcrPos, rackPos, console, 0, (byte)0);
    }

    public static boolean fire(ServerLevel sl, ServerPlayer player, TrackingRadarBlockEntity fcr, BlockPos fcrPos, BlockPos rackPos, boolean console, int rail, byte expectedKind) {
        if (!fcr.isPowered()) {
            player.displayClientMessage(Component.literal("§c火控未开机"), true);
            return false;
        }

        // 校验挂架仍在本船清单内（先取 kind，反辐射可无锁定）
        List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, fcrPos, LaserPodRackScan.FCR_MAX_SLOTS);
        LaserPodRackScan.Slot hit = null;
        for (LaserPodRackScan.Slot s : slots) {
            if (s.pos().equals(rackPos) && s.loaded()) {
                hit = rail == 0 ? s : s.selectedRail(rail, expectedKind);
                break;
            }
        }
        if (hit == null) {
            player.displayClientMessage(Component.literal("§c武器不可用"), true);
            syncList(sl, player, fcrPos);
            return false;
        }
        if (LaserPodRackScan.isOrdinanceKind(hit.kind())
                && com.yourname.radaraddon.navalfc.OrdinanceCicClaim.claimed(sl, rackPos)) {
            player.displayClientMessage(Component.literal("§c该弹体已被射击计算机任务占用，先删除任务"), true);
            syncList(sl, player, fcrPos);
            return false;
        }
        String deny = com.yourname.radaraddon.munition.MunitionLoad.denyReason(sl, rackPos, hit);
        if (deny != null) {
            player.displayClientMessage(Component.literal(deny), true);
            syncList(sl, player, fcrPos);
            return false;
        }

        // Kh-38MT launches only on an infrared lock from the targeting pod (its launcher refuses anything else);
        // say so instead of a bare "发射失败".
        if (hit.kind() == LaserPodRackScan.KIND_KH38MT) {
            player.displayClientMessage(Component.literal("§eKh-38MT 需在光电吊舱里红外锁定后发射（进吊舱 → 热像 → F 锁定 → 开火）"), true);
            return false;
        }
        // Fleet rounds carry their own kind (60..77); fire / lock rules follow the old kind they shared (FleetRackKinds.base).
        byte baseKind = com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind());
        boolean isArm = baseKind == 15;
        boolean isAaLauncher = baseKind == 21;
        boolean isOrdinance = LaserPodRackScan.isOrdinanceKind(hit.kind());
        boolean isRocket = LaserPodRackScan.isRocketKind(hit.kind());
        boolean isDecoy = LaserPodRackScan.isDecoyKind(hit.kind());
        boolean isDumb = LaserPodRackScan.isDumbBombKind(hit.kind());
        boolean isLineCharge = LaserPodRackScan.isLineChargeKind(hit.kind());
        boolean irAam = com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(hit.kind());
        long targetId = fcr.getLockedShipId();
        boolean permitted = player.containerMenu instanceof com.yourname.radaraddon.menu.TrackingRadarMenu menu
                && fcrPos.equals(menu.getBlockPos())
                && menu.stillValid(player);
        com.yourname.radaraddon.guidance.aam.IrLaunchDecision ir = null;
        if (irAam) {
            // 火控席没有 HUD 捕获会话（旧版永远"预热中"发不出去）：按挂架光轴自主捕获，
            // 没捕获就无锁发射，弹上导引头飞行中自己找热点（IR-R1）。
            ir = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.evaluateAutonomous(sl, rackPos, baseKind);
            targetId = ir.captured() ? ir.targetId : 0L;
            if (!ir.captured()) player.displayClientMessage(Component.literal("§e红外未捕获：无锁发射，导引头飞行中自寻"), true);
        }
        if (!permitted && !console) {
            player.displayClientMessage(Component.literal("§c不在火控席"), true);
            return false;
        }
        if (LaserPodRackScan.isLmurKind(hit.kind())) {
            boolean fired = rail == 0 && com.yourname.radaraddon.eo.LmurLaunches.ground(player, rackPos, fcr);
            syncList(sl, player, fcrPos);
            return fired;
        }
        // 反辐射 / 舰载防空 / 火箭巢 / 热诱弹 / 非制导航弹 / 模块化弹 / 排雷索：允许无锁定发射
        if (targetId == 0L && !irAam && !isArm && !isAaLauncher && !isRocket && !isDecoy && !isDumb && !isOrdinance && !isLineCharge) {
            player.displayClientMessage(Component.literal("§c请先锁定目标"), true);
            return false;
        }
        if (targetId != 0L) {
            player.getPersistentData().putLong("locked_ship", targetId);
        }

        Vec3 bindGps = targetId != 0L
                ? VsShipCache.get(sl, targetId).map(c -> c.pos()).orElse(null)
                : null;
        com.yourname.radaraddon.airborne.PendingPgBind.begin(bindGps, targetId,
                ir != null ? ir.shotId : 0L, ir != null && ir.captured() ? ir.irCue : null);
        var samIntent=new com.yourname.radaraddon.fleet.SamRadarIntent(player.getUUID(),fcrPos);
        com.yourname.radaraddon.fleet.SamRadarScope.begin(samIntent);
        boolean ok;
        try {
        if (rail != 0) {
            ok = com.yourname.radaraddon.bread.cannon.RackMunitionLaunch.fireCombined(sl, rackPos, rail, expectedKind);
        } else if (LaserPodRackScan.isOrdinanceKind(hit.kind())) {
            ok = com.yourname.radaraddon.ordnance.OrdinanceLaunch.tryFire(sl, rackPos,
                    com.yourname.radaraddon.ordnance.OrdinanceFirePlan.sam(
                            fcr.getGuidanceMode(), targetId, bindGps));
            if (!ok) ok = LaserPodRackScan.fire(sl, rackPos);
        } else {
            ok = LaserPodRackScan.fire(sl, rackPos);
            if (!ok) ok = LaserPodRackFire.fireDirect(sl, rackPos);
        }
        } finally {
            com.yourname.radaraddon.airborne.PendingPgBind.end();
            com.yourname.radaraddon.fleet.SamRadarScope.end();
        }
        if(ok && samIntent.reserved){
            LaserPodRackScan.invalidateCacheNear(fcrPos);
            player.displayClientMessage(Component.literal("§a发射程序已启动 → #"+targetId),true);
            syncList(sl,player,fcrPos);
            return true;
        }
        Entity irSpawned = com.yourname.radaraddon.airborne.PendingPgBind.spawned();
        if (!ok) {
            player.displayClientMessage(Component.literal("§c发射失败"), true);
            return false;
        }
        if (irAam && ir != null && ir.captured()) {
            if (!com.yourname.radaraddon.airborne.PendingPgBind.committed()) {
                com.yourname.radaraddon.guidance.aam.IrShotTrace.note(ir.shotId, "spawn", "missing");
                player.displayClientMessage(Component.literal("§c红外未交接"), true);
                return false;
            }
            com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(irSpawned);
            com.yourname.radaraddon.guidance.aam.IrShotTrace.note(ir.shotId, "bind", "entity");
            LaserPodRackScan.invalidateCacheNear(fcrPos);
            player.displayClientMessage(Component.literal("§a红外已交接"), true);
            return true;
        }
        LaserPodRackScan.invalidateCacheNear(fcrPos);
        com.yourname.radaraddon.BreadMissileVsSafety.scheduleUnstickIfRidingMunition(sl, player);

        Vec3 radarPos = VsShipCache.getBlockWorldPos(sl, fcrPos);
        double range = 200;
        if (targetId != 0L) {
            Object ship = VS2ReflectionHelper.getShipById(sl, targetId);
            if (ship != null) {
                AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
                if (aabb != null) {
                    Vec3 c = aabb.getCenter();
                    range = radarPos.distanceTo(c);
                }
            }
        }

        Entity munition = null;
        if (isRocket || isDecoy || isDumb) {
            // 无制导 / 诱饵 / 自由落体航弹，不绑雷达锁
        } else if (isArm) {
            munition = tagArmNearby(sl, rackPos, targetId);
            if (irSpawned != null && irSpawned == munition)
                com.yourname.radaraddon.guidance.ArmPilotLock.released(
                        player, fcrPos, rackPos, irSpawned, null, targetId, false);
            if (munition == null) {
                final BlockPos rack = rackPos;
                final long tid = targetId;
                sl.getServer().tell(new net.minecraft.server.TickTask(sl.getServer().getTickCount() + 1, () -> {
                    Entity late = tagArmNearby(sl, rack, tid);
                    if (late != null) FcrStrikeTracker.attach(sl, player, fcrPos, late);
                }));
            }
        } else {
            munition = rail != 0 ? irSpawned : tagNearby(sl, rackPos, targetId);
            if (munition != null) {
                com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(munition);
                if (LaserPodRackScan.isOrdinanceKind(hit.kind())) {
                    com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampFromRadar(
                            munition, fcr.getGuidanceMode(), targetId, bindGps);
                }
                ShipAimSelector.stampAim(sl, munition, targetId, null);
                if ((baseKind == 14 || baseKind == 17)
                        && range > com.yourname.radaraddon.combat.CombatRangeConfig.FAR_AAM_ACTIVE_AFTER) {
                    com.yourname.radaraddon.combat.MunitionFlightBudget.markFarActiveIns(munition);
                }
            } else {
                final BlockPos rack = rackPos;
                final long tid = targetId;
                final byte kind = hit.kind();
                final byte lateBase = baseKind;
                final double fireRange = range;
                sl.getServer().tell(new net.minecraft.server.TickTask(sl.getServer().getTickCount() + 1, () -> {
                    Entity late = tagNearby(sl, rack, tid);
                    if (late != null) {
                        try {
                            if ((lateBase == 14 || lateBase == 17) && fireRange > com.yourname.radaraddon.combat.CombatRangeConfig.FAR_AAM_ACTIVE_AFTER) {
                                com.yourname.radaraddon.combat.MunitionFlightBudget.markFarActiveIns(late);
                            }
                            com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(late);
                            if (LaserPodRackScan.isOrdinanceKind(kind)) {
                                com.yourname.radaraddon.ordnance.OrdinanceLaunch.stampFromRadar(
                                        late, fcr.getGuidanceMode(), tid, bindGps);
                            }
                            ShipAimSelector.stampAim(sl, late, tid, null);
                            FcrStrikeTracker.attach(sl, player, fcrPos, late);
                        } catch (Throwable ignored) {
                        }
                    }
                }));
            }
        }
        // 与 MissileGuidanceSystem FlightProfile 大致对齐的有效地速 (m/s ≈ blocks/tick * 20)
        // Named fleet rounds: their own range, speed and minimum safe range decide the envelope (FleetRackKinds, same as the heavy-SAM panel).
        com.yourname.radaraddon.fleet.FleetRound named = sl.getBlockEntity(rackPos)
                instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity launcher ? launcher.kind().round
                : com.yourname.radaraddon.fleet.FleetRound.byId(com.yourname.radaraddon.fleet.FleetRackKinds.roundId(hit.kind()));
        float speed = named != null && named.speed > 0 ? (float) (named.speed * 20.0) : missileCruiseSpeedMps(hit.kind());
        float etaSec = named != null && named.speed > 0
                ? com.yourname.radaraddon.fleet.FleetRackKinds.etaSec(named.speed, range)
                : (float) Math.max(1.2, Math.min(480.0, range / Math.max(8f, speed)));
        if (hit.kind() == 8) etaSec *= 1.20f; // 攻顶弹道略长
        if (hit.kind() == 3 || hit.kind() == 4 || hit.kind() == 6 || LaserPodRackScan.isBombKind(hit.kind())) etaSec *= 1.15f;
        float maxR = named != null && named.range > 0 ? (float) named.range : weaponMaxRange(hit.kind(), sl, rackPos);
        float minR = com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(hit.kind())
                ? com.yourname.radaraddon.fleet.FleetRackKinds.minRange(hit.kind()) : weaponMinRange(hit.kind());
        // 明显超射程 / 安全距离内：TOI 仍播完，但结局直接判未命中
        boolean preMiss = targetId != 0L
                && com.yourname.radaraddon.fleet.FleetRackKinds.envelope(maxR, minR, range) != 0;
        long toiTarget = targetId != 0L ? targetId : -1L;
        int munId = munition != null ? munition.getId() : 0;
        UUID munUuid = munition != null ? munition.getUUID() : null;
        float rx = Float.NaN, ry = Float.NaN, rz = Float.NaN, vx = 0f, vz = 0f;
        if (munition != null) {
            Vec3 r = munition.position().subtract(radarPos);
            rx = (float) r.x;
            ry = (float) r.y;
            rz = (float) r.z;
            Vec3 v = munition.getDeltaMovement().scale(20.0);
            vx = (float) v.x;
            vz = (float) v.z;
        }
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new FcrStrikeStatusPacket(fcrPos, toiTarget, hit.label(), etaSec, true, (byte) -1,
                        -1f, -1f, -1f, 0f, munId, rx, ry, rz, vx, vz));
        if ((isArm || isAaLauncher || isRocket || isDecoy || isDumb) && targetId == 0L) {
            player.displayClientMessage(Component.literal("§a发射 " + hit.label()
                    + (isDecoy ? " → 喷洒诱饵" : (isDumb ? " → 无制导投放" : (isRocket ? " → 无制导直射" : (isArm ? " → 自主寻源" : " → 红外/自主"))))
                    + String.format("  TOI≈%.0fs", etaSec)), true);
        } else {
            player.displayClientMessage(Component.literal("§a发射 " + hit.label() + " → #" + targetId
                    + String.format("  TOI %.0fs%s", etaSec, preMiss ? " §c(射程/安全距不利)" : "")), true);
        }
        syncList(sl, player, fcrPos);

        // 超时兜底：实体还在时 tracker 不会按时钟结算
        int delayTicks = Math.max(80, (int) (etaSec * 20f * 2.2f));
        if (targetId != 0L && !isRocket && !isDecoy && !isDumb) {
            FcrStrikeTracker.schedule(sl, player, fcrPos, targetId, hit.label(), delayTicks,
                    munId, range, maxR, minR, speed, rackPos, munUuid);
        }
        return true;
    }

    /** 有效巡航地速 m/s，对齐制导 maxSpeed≈blocks/tick */
    private static float missileCruiseSpeedMps(byte kind) {
        if (kind == FleetRackKinds.MEDIUM_RADAR_A) return (float) (CombatRangeConfig.MEDIUM_RADAR_A_MAX_BPT * 20);
        if (kind == FleetRackKinds.MEDIUM_RADAR_D) return (float) (CombatRangeConfig.MEDIUM_RADAR_D_MAX_BPT * 20);
        if(kind==84)return 32f;
        if(com.yourname.radaraddon.fleet.FleetRackKinds.imported(kind))kind=com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(kind)) {
            return (float) (com.yourname.radaraddon.fleet.FleetRackKinds.speedBpt(kind) * 20.0);
        }
        return switch (kind) {
            case 5, 28 -> 48f;   // 巡航 / 核巡航
            case 12 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.VLS_SAM_MAX_BPT * 20.0);
            case 3, 4, 6, 22, 23, 24, 25, 26, 27, 36, 37, 38 -> 55f; // 航弹 / 核航弹 / 布雷
            case 30 -> 40f;      // 滑翔炸弹
            case 7, 9 -> 70f;    // AGM1 / 混架 ~3.5 b/t
            case 8 -> 68f;       // AGM2
            case 33 -> 70f;      // 光学制导 MITL
            case 10, 11 -> 60f;
            case 13 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.CLOSE_AAM_1_MAX_BPT * 20.0);
            case 16 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.IR_AAM_MAX_BPT * 20.0);
            case LaserPodRackScan.KIND_CLOSE_3 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.CLOSE_AAM_3_MAX_BPT * 20.0);
            case 14, 17 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.FAR_AAM_MAX_BPT * 20.0);
            case 15 -> 85f;  // 反辐射
            case 18, 19 -> 70f; // AGM 二型
            case 20 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.AAM_MAX_BPT * 20.0);  // 中距空空
            case 21 -> (float) (com.yourname.radaraddon.combat.CombatRangeConfig.IR_AAM_MAX_BPT * 20.0);  // 舰载防空
            case 35 -> (float) (com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.SAM_SPEED * 20.0);  // 重型防空 / 弹道导弹
            case 31 -> 80f;  // 轻型火箭巢
            case 32 -> 90f;  // 中型火箭巢
            default -> 65f;
        };
    }

    private static float weaponMaxRange(byte kind, ServerLevel sl, BlockPos rack) {
        if (kind == 10 || kind == 11 || kind == 12) {
            int pct = com.yourname.radaraddon.munition.MunitionLoad.vlsFuelPct(sl, rack);
            return com.yourname.radaraddon.munition.MunitionLoad.rangeOfFuelPct(kind, pct);
        }
        return weaponMaxRange(kind);
    }

    private static float weaponMaxRange(byte kind) {
        if (kind == FleetRackKinds.MEDIUM_RADAR_A) return CombatRangeConfig.MEDIUM_RADAR_A_FLY;
        if (kind == FleetRackKinds.MEDIUM_RADAR_D) return CombatRangeConfig.MEDIUM_RADAR_D_FLY;
        if(kind==84)return 8000f;
        if(com.yourname.radaraddon.fleet.FleetRackKinds.imported(kind))kind=com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(kind)) {
            return com.yourname.radaraddon.fleet.FleetRackKinds.maxRange(kind);
        }
        return switch (kind) {
            case 10 -> com.yourname.radaraddon.combat.CombatRangeConfig.VLS_HE_FLY;
            case 11 -> com.yourname.radaraddon.combat.CombatRangeConfig.VLS_CLUSTER_FLY;
            case 12 -> com.yourname.radaraddon.combat.CombatRangeConfig.VLS_SAM_FLY;
            case 13, 16, LaserPodRackScan.KIND_CLOSE_3 -> com.yourname.radaraddon.combat.CombatRangeConfig.closeAamFly(kind);
            case 14, 17 -> 8000f;     // 远距空空 / 二型（超5000主动+惯导）
            case 15 -> 6000f;        // 反辐射（无锁4000，有辐射锁可飞6000；发射门限取上限）
            case 18, 19 -> 2000f;     // AGM 二型
            case 7, 8, 9 -> 2000f;    // AGM
            case 33 -> 2000f;        // 光学制导 MITL
            case 5 -> 8000f;         // 巡航
            case 3, 4, 6, 22, 23, 24, 25, 26, 27, 36, 37, 38 -> 400f;     // 航弹/钻地/核航弹/布雷
            case 30 -> 2500f;        // 滑翔炸弹
            case 28 -> 8000f;        // 核巡航
            case 20 -> 5000f;        // 中距空空
            case 21 -> 4000f;        // 舰载防空（双模）
            case 35 -> 20000f;       // 模块化弹道导弹
            case 31 -> 800f;         // 轻型火箭巢
            case 32 -> 1200f;        // 中型火箭巢
            default -> 500f;
        };
    }

    /** 垂发等有最小安全距离，过近会自毁/拒射 → 判未命中 */
    private static float weaponMinRange(byte kind) {
        if(kind==84)return 300f;
        if(com.yourname.radaraddon.fleet.FleetRackKinds.imported(kind))kind=com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return switch (kind) {
            case 10, 11, 12 -> 35f;
            default -> 0f;
        };
    }

    /** 火控 GUI 开着时由方块 tick 推送，注油/待发不必关界面。 */
    public static void syncOpenMenus(ServerLevel sl, BlockPos fcrPos) {
        if (sl == null || fcrPos == null) return;
        try {
            for (ServerPlayer p : sl.players()) {
                if (p.containerMenu instanceof com.yourname.radaraddon.menu.TrackingRadarMenu m
                        && fcrPos.equals(m.getBlockPos())) {
                    syncList(sl, p, fcrPos);
                }
            }
        } catch (NoClassDefFoundError | RuntimeException t) {
            // tick 同步绝不能崩世界；内部 record CNF 已抽顶层，这里兜底其它加载器坑
        }
    }

    private static void syncList(ServerLevel sl, ServerPlayer player, BlockPos fcrPos) {
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new FcrWeaponListPacket(fcrPos, buildList(sl, fcrPos)));
    }

    /** 火控武器清单（界面 WEAPONS 列表同源；FC-1 操作台火控席按序号选用）。 */
    public static java.util.List<FcrWeaponListEntry> buildList(ServerLevel sl, BlockPos fcrPos) {
        List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, fcrPos, LaserPodRackScan.FCR_MAX_SLOTS);
        java.util.ArrayList<FcrWeaponListEntry> entries = new java.util.ArrayList<>();
        for (LaserPodRackScan.Slot s : slots) {
            if (s.rails() != 0) {
                for (AirbornePylonSnap shot : AirbornePylonSnap.fromScan(sl, List.of(s)))
                    entries.add(new FcrWeaponListEntry(s.pos(), shot.label(), shot.loaded, shot.kind, shot.armingPct,
                            shot.readyCount, shot.tubeMax, shot.fuelPct, shot.fuelTgt, shot.call, shot.cells, shot.rail));
                continue;
            }
            if (LaserPodRackScan.isOrdinanceKind(s.kind())
                    && com.yourname.radaraddon.navalfc.OrdinanceCicClaim.claimed(sl, s.pos())) {
                continue;
            }
            // 优先发方块译名 key，客户端 I18n；同时 label 已是中文兜底
            String key = s.descriptionIdHint();
            try {
                var st = sl.getBlockState(s.pos());
                if (st != null && !st.isAir()) key = st.getBlock().getDescriptionId();
            } catch (Exception ignored) {}
            com.yourname.radaraddon.munition.MunitionLoadHud h = com.yourname.radaraddon.munition.MunitionLoad.hud(sl, s.pos(), s.kind(), s.count());
            entries.add(new FcrWeaponListEntry(s.pos(), key, s.loaded(), s.kind(),
                    h.armingPct(), h.ready(), h.tubes(), h.fuelPct(), h.fuelTgt(),
                    com.yourname.radaraddon.aam.AamRackSettings.readCall(sl, s.pos()), cellState(sl, s), 0));
        }
        return entries;
    }

    /** Heavy-SAM panel data (FCR-W1): the launcher's cells, launch sequence and the rounds the FCR still tracks from it. */
    static com.yourname.radaraddon.fleet.FleetCellState cellState(ServerLevel sl, LaserPodRackScan.Slot s) {
        if (!com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(s.kind())) return com.yourname.radaraddon.fleet.FleetCellState.NONE;
        var launcher = com.yourname.radaraddon.munition.MunitionLoad.fleetAt(sl, s.pos());
        return launcher != null ? launcher.cellState(FcrStrikeTracker.inFlight(sl, s.pos()))
                : com.yourname.radaraddon.fleet.FleetCellState.NONE;
    }

    public static Entity tagNearby(ServerLevel sl, BlockPos rackPos, long targetShipId) {
        return tagNearby(sl, rackPos, targetShipId, null);
    }

    /** Airborne caller supplies its exact radar; legacy ship/ground fire-control keeps the three-argument path. */
    public static Entity tagNearby(ServerLevel sl, BlockPos rackPos, long targetShipId, BlockPos airborneRadarPos) {
        // RF handoff must use PendingPgBind's actual spawn. A nearby or later unrelated round is not that shot.
        if (airborneRadarPos != null) return null;
        // 船上挂架坐标是船坞格：必须用世界坐标搜弹，否则 AABB 落在船坞远处
        Vec3 rackW = com.yourname.radaraddon.bread.procedures.RackVsLaunch.rackWorldCenter(sl, rackPos);
        AABB box = new AABB(rackW, rackW).inflate(16.0);
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : sl.getEntities((Entity) null, box, ent -> ent != null && ent.isAlive())) {
            String n = e.getType().toShortString().toLowerCase();
            if (!(n.contains("missile") || n.contains("tanshe") || n.contains("jdam")
                    || n.contains("cruise") || n.contains("agm") || n.contains("bomb")
                    || n.contains("arm") || n.contains("rocket"))) continue;
            double d = e.distanceToSqr(rackW);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        if (best == null) {
            AABB wide = box.inflate(48.0);
            for (Entity e : sl.getEntities((Entity) null, wide, ent -> ent != null && ent.isAlive())) {
                String n = e.getType().toShortString().toLowerCase();
                if (!(n.contains("missile") || n.contains("tanshe") || n.contains("jdam")
                        || n.contains("cruise") || n.contains("agm") || n.contains("bomb")
                        || n.contains("arm") || n.contains("rocket"))) continue;
                if (e.tickCount > 8) continue;
                double d = e.distanceToSqr(rackW);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        if (best == null) {
            for (Entity e : sl.getAllEntities()) {
                if (e == null || !e.isAlive() || e.tickCount > 6) continue;
                String n = e.getType().toShortString().toLowerCase();
                if (!(n.contains("missile") || n.contains("tanshe") || n.contains("jdam")
                        || n.contains("cruise") || n.contains("agm") || n.contains("bomb")
                        || n.contains("arm") || n.contains("rocket"))) continue;
                double d = e.distanceToSqr(rackW);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        if (best != null) {
            String cn = best.getClass().getName().toLowerCase();
            if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsClusterName(cn)) {
                stampClusterGps(sl, best, targetShipId);
                return best;
            }
            com.yourname.radaraddon.guidance.aam.AamKind kind =
                    com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(best);
            // 红外：HUD 预热锁舰也要绑 target_ship，出膛后走导引；无锁才锥内自主截获
            if (targetShipId != 0L) {
                MissileGuidanceSystem.register(best, targetShipId);
            } else if (kind.isIrOnly() || targetShipId == 0L) {
                best.getPersistentData().remove("target_ship");
                if (targetShipId == 0L) {
                    MissileGuidanceSystem.releaseToBreadGps(best);
                }
            }
        }
        return best;
    }

    public static Entity bindAirborneEntity(ServerLevel level, Entity missile, long target, BlockPos radarPos) {
        if (level == null || missile == null || !missile.isAlive() || target == 0L || radarPos == null) return null;
        var observation = com.yourname.radaraddon.guidance.RadarGuidanceLink.bindAirborneLaunch(level, missile, radarPos, target);
        // A source lost during native spawn retains only its measured memory; it cannot fall back to ship truth.
        missile.getPersistentData().putLong("target_ship", target);
        if (observation != null && observation.usable()) MissileGuidanceSystem.register(missile, target);
        return missile;
    }

    /** 集束只飞 GPS/区域：火控锁舰时把当时船位写成坐标，不进 MGS。 */
    private static void stampClusterGps(ServerLevel sl, Entity missile, long shipId) {
        if (missile == null) return;
        Vec3 p = null;
        if (shipId != 0L) {
            p = VsShipCache.get(sl, shipId).map(c -> c.pos()).orElse(null);
            if (p == null) {
                Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
                if (ship != null) p = VS2ReflectionHelper.getShipPos(ship);
            }
        }
        if (p == null) return;
        var nbt = missile.getPersistentData();
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
        nbt.putDouble("x_target", p.x);
        nbt.putDouble("y_target", p.y);
        nbt.putDouble("z_target", p.z);
        nbt.putDouble("target_x", p.x);
        nbt.putDouble("target_y", p.y);
        nbt.putDouble("target_z", p.z);
        nbt.remove("target_ship");
    }

    /** 反辐射：写入寻源轴 + 可选优先舰；不强制 register（无锁时由 ArmSeeker 自寻）。 */
    public static Entity tagArmNearby(ServerLevel sl, BlockPos rackPos, long preferShipId) {
        return tagArmNearby(sl, rackPos, preferShipId, null);
    }

    /** emitter 非空 = 飞行员导引头发射前已锁定的源，导弹直接锁它。 */
    public static Entity tagArmNearby(ServerLevel sl, BlockPos rackPos, long preferShipId,
                                      @org.jetbrains.annotations.Nullable BlockPos emitter) {
        Vec3 rackW = com.yourname.radaraddon.bread.procedures.RackVsLaunch.rackWorldCenter(sl, rackPos);
        AABB box = new AABB(rackW, rackW).inflate(8.0);
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : sl.getEntities((Entity) null, box, ent -> ent != null && ent.isAlive())) {
            if (!com.yourname.radaraddon.AntiRadiationHelper.isArmCapable(e)) continue;
            double d = e.distanceToSqr(rackW);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        if (best == null) return null;

        com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContext(best);
        if (preferShipId != 0L) {
            best.getPersistentData().putLong(
                    com.yourname.radaraddon.guidance.ArmSeeker.NBT_PREFER_SHIP, preferShipId);
        }
        // 若挂架朝向尚未写入，用当前速度/朝向兜底
        if (!best.getPersistentData().contains(com.yourname.radaraddon.guidance.ArmSeeker.NBT_SEEK_DX)) {
            Vec3 vel = best.getDeltaMovement();
            if (vel.lengthSqr() > 1e-8) {
                com.yourname.radaraddon.guidance.ArmSeeker.storeSeekDir(best, vel);
            }
        }
        if (emitter != null && com.yourname.radaraddon.guidance.ArmSeeker.lockSpecific(sl, best, emitter)) {
            return best;
        }
        // 有优先舰时立刻尝试截获；无锁则留给 trail 自主寻源
        com.yourname.radaraddon.guidance.ArmSeeker.tryAutonomousAcquire(best);
        return best;
    }

    private static void openFueler(ServerLevel sl, ServerPlayer player, BlockPos fcrPos) {
        if (!NetworkGuards.requireNearBlock(player, fcrPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
        BlockPos fueler = com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity.findOnShip(sl, fcrPos);
        if (fueler == null) {
            player.displayClientMessage(Component.literal("§c附近未找到导弹注油机"), true);
            return;
        }
        net.minecraftforge.network.NetworkHooks.openScreen(player, new net.minecraft.world.MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("container.radaraddon.missile_fueler");
            }

            @Override
            public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv, net.minecraft.world.entity.player.Player p) {
                return new com.yourname.radaraddon.menu.MissileFuelerMenu(id, inv, fueler, fcrPos);
            }
        }, buf -> {
            buf.writeBlockPos(fueler);
            buf.writeBlockPos(fcrPos);
        });
    }
}
