package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.vs2.PhysAutoRemediation;
import com.yourname.radaraddon.vs2.PhysBenchExperiment;
import com.yourname.radaraddon.vs2.PhysScoreRunner;
import com.yourname.radaraddon.vs2.PhysOpsPreset;
import com.yourname.radaraddon.vs2.PhysAttributionExperiment;
import com.yourname.radaraddon.vs2.PhysicsAdvisor;
import com.yourname.radaraddon.vs2.PhysicsHistoryLog;
import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import com.yourname.radaraddon.vs2.PhysicsTelemetry;
import com.yourname.radaraddon.vs2.ShipQosManager;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VSPhysicsSoftTuner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** C2S：诊断界面操作 */
public class PhysDiagActionPacket {

    public enum Action {
        REFRESH, TP_TO_SHIP, PULL_SHIP_HERE, DELETE, RENAME, CLOSE,
        FREEZE, UNFREEZE, SLEEP_PARKED, TOGGLE_AUTO_SLEEP, OPEN_SHIPYARD, OPEN_RECYCLE_BIN,
        ARENA_ABORT, ARENA_OPEN, ARENA_STATUS, TOGGLE_EXTREME,
        ATTRIB_SHIP, ATTRIB_AUTO, ATTRIB_CLEAR, OPS_PRESET,
        REQUEST_HISTORY, EXPORT_REPORT, TOGGLE_SOFT, SYNC_PHYS_ON,
        BENCH_START, BENCH_CANCEL, SCORE_START, SCORE_CANCEL, CALM_ALL, UNFREEZE_ALL, AUTO_SAFE,
        TOGGLE_AUTO_REMEDIATION, TOGGLE_AUTO_RECLAIM_24H, REMEDIATE_ONE,
        SET_AI_BOOST, TOGGLE_SWEEP_ITEMS, TOGGLE_SWEEP_MOBS,
        SET_SWEEP_INTERVAL, SET_ITEM_CAP, SET_MOB_CAP,
        ADD_MOB_FILTER, REMOVE_MOB_FILTER, SWEEP_ITEMS_NOW, SWEEP_MOBS_NOW,
        TOGGLE_PHYS_HUD,
        TOGGLE_OWNER_OFFLINE_RECLAIM, TOGGLE_MARKET_EXPIRE, TOGGLE_UNCLAIMED_EXPIRE,
        TOGGLE_BOOST_PRIORITY, TOGGLE_BOOST_AFFINITY, TOGGLE_SYNC_PHYS, TOGGLE_VOXEL_LOD,
        INVASIVE_ALL_OFF, TOGGLE_PLAYER_MYSHIP, TOGGLE_STRIKE_ZONE, TOGGLE_AI_WRECK,
        TOGGLE_RADAR_DIAG, TOGGLE_BASE_RAID
    }

    public final Action action;
    public final long shipId;
    public final String text;

    public PhysDiagActionPacket(Action action, long shipId, String text) {
        this.action = action;
        this.shipId = shipId;
        this.text = text == null ? "" : text;
    }

    public static void encode(PhysDiagActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeLong(pkt.shipId);
        buf.writeUtf(pkt.text, 128);
    }

    public static PhysDiagActionPacket decode(FriendlyByteBuf buf) {
        return new PhysDiagActionPacket(buf.readEnum(Action.class), buf.readLong(), buf.readUtf(128));
    }

    public static void handle(PhysDiagActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !player.hasPermissions(3)) return;
            if (!(player.level() instanceof ServerLevel sl)) return;
            try {

            switch (pkt.action) {
                case CLOSE -> { /* 客户端自行关屏 */ }
                case REFRESH -> sync(player, sl);
                case TP_TO_SHIP -> {
                    String err = VS2ShipOps.teleportPlayerToShip(player, pkt.shipId, "", 0, 0, 0);
                    if (err != null) {
                        player.displayClientMessage(Component.literal(err), true);
                    } else {
                        player.displayClientMessage(Component.literal("§a已传送到船 #" + pkt.shipId), true);
                    }
                    sync(player, sl);
                }
                case PULL_SHIP_HERE -> {
                    ServerLevel shipLevel = sl;
                    Object ship = VS2ReflectionHelper.getShipById(shipLevel, pkt.shipId);
                    if (ship == null) {
                        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, pkt.shipId);
                        if (loc != null) {
                            shipLevel = loc.level;
                            ship = loc.ship;
                        }
                    }
                    if (ship == null) {
                        player.displayClientMessage(Component.literal("§c找不到船"), true);
                    } else {
                        VS2ShipOps.forceLoadAround(shipLevel, player.getX(), player.getZ(), 2);
                        Vec3 dest = player.position().add(0, 2, 0);
                        boolean ok = VS2ShipOps.ensureLoadedThenTeleport(player.serverLevel(), ship, dest);
                        player.displayClientMessage(Component.literal(ok
                                ? "§a已把船拉到身边 #" + pkt.shipId
                                : "§e未能瞬移，已尝试推船；建议用「到船」"), true);
                    }
                    sync(player, sl);
                }
                case DELETE -> {
                    boolean ok = VS2ShipOps.deleteShipById(sl, pkt.shipId);
                    player.displayClientMessage(Component.literal(ok
                            ? "§c已删除船 #" + pkt.shipId
                            : "§c删除失败 #" + pkt.shipId), false);
                    PhysicsTelemetry.tick(sl);
                    sync(player, sl);
                }
                case RENAME -> {
                    Object ship = VS2ReflectionHelper.getShipById(sl, pkt.shipId);
                    if (ship == null) {
                        player.displayClientMessage(Component.literal("§c找不到船"), true);
                    } else {
                        boolean ok = VS2ShipOps.renameShip(ship, pkt.text);
                        player.displayClientMessage(Component.literal(ok
                                ? "§a已改名 → " + pkt.text
                                : "§c改名失败（该版本可能无 setSlug）"), true);
                    }
                    PhysicsTelemetry.tick(sl);
                    sync(player, sl);
                }
                case FREEZE -> {
                    // 手动冻结：仅选中船；近玩家船也会冻（明确操作）。解冻用「解冻/解冻全部」
                    boolean ok = ShipQosManager.freezeShip(sl, pkt.shipId);
                    player.displayClientMessage(Component.literal(ok
                            ? "§b已冻结船 #" + pkt.shipId + "（恢复：解冻 / 解冻全部）"
                            : "§c冻结失败 #" + pkt.shipId), true);
                    sync(player, sl);
                }
                case UNFREEZE -> {
                    boolean ok = ShipQosManager.unfreezeShip(sl, pkt.shipId);
                    player.displayClientMessage(Component.literal(ok
                            ? "§a已解冻船 #" + pkt.shipId
                            : "§e已移除冻结标记 #" + pkt.shipId), true);
                    sync(player, sl);
                }
                case SLEEP_PARKED -> {
                    int n = ShipQosManager.sleepAllParked(sl);
                    player.displayClientMessage(Component.literal("§b已休眠停泊/远船 " + n + " 艘"), false);
                    sync(player, sl);
                }
                case CALM_ALL -> {
                    int n = ShipQosManager.forceCalmAll(sl);
                    player.displayClientMessage(Component.literal(
                            "§b救急收尾：清速休眠 " + n + " 艘（有人船跳过）。恢复请点「解冻全部」或 /vsphys unfreeze"), false);
                    sync(player, sl);
                }
                case UNFREEZE_ALL -> {
                    int n = ShipQosManager.unfreezeAll(sl);
                    player.displayClientMessage(Component.literal(
                            "§a已解冻 " + n + " 次（QoS 冻结 + 活动/竞技场静态锁；玩家自设 static 的船不动）"), false);
                    sync(player, sl);
                }
                case AUTO_SAFE -> {
                    int n = PhysicsAdvisor.executeAllSafe(sl, player, false);
                    player.displayClientMessage(Component.literal(
                            n > 0
                                    ? "§a已批量执行 " + n + " 项安全操作（不含删船/跑分）"
                                    : "§7没有可自动过的安全项"), false);
                    sync(player, sl);
                }
                case TOGGLE_AUTO_SLEEP -> {
                    boolean next = !ShipQosManager.isAutoSleep();
                    ShipQosManager.setAutoSleep(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a自动休眠：开"
                            : "§e自动休眠：关"), true);
                    sync(player, sl);
                }
                case TOGGLE_EXTREME -> {
                    boolean next = !PhysicsLoadGovernor.isExtremeMode();
                    PhysicsLoadGovernor.setExtremeMode(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a极致外围优化：开（PhysTPS 紧急休眠+施力削峰）"
                            : "§e极致外围优化：关（仅基础 2 分钟休眠）"), false);
                    sync(player, sl);
                }
                case TOGGLE_SOFT -> {
                    boolean next = !VSPhysicsSoftTuner.isEnabled();
                    VSPhysicsSoftTuner.setEnabled(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a社区软调档：开（过载降 subSteps/iterations）"
                            : "§e社区软调档：关（已恢复基线）"), false);
                    sync(player, sl);
                }
                case SYNC_PHYS_ON -> {
                    player.displayClientMessage(Component.literal(
                            VSPhysicsSoftTuner.setSynchronizePhysics(true)), false);
                    sync(player, sl);
                }
                case BENCH_START -> {
                    boolean ok = PhysBenchExperiment.start(sl, player, 40);
                    player.displayClientMessage(Component.literal(ok
                            ? "§b[对比] §f已开始 A/B（约96秒）。请尽量同时移动船。"
                            : "§e" + PhysBenchExperiment.statusLine()), false);
                    sync(player, sl);
                }
                case BENCH_CANCEL -> {
                    PhysBenchExperiment.clear(sl);
                    player.displayClientMessage(Component.literal("§e对比已取消"), true);
                    sync(player, sl);
                }
                case SCORE_START -> {
                    boolean ok = PhysScoreRunner.start(sl, player, 100);
                    player.displayClientMessage(Component.literal(ok
                            ? "§b[跑分] §f真服逐档：巡航/混合/互撞/究极 + 回升曲线（A/B）。"
                            : "§e" + PhysScoreRunner.statusLine()), false);
                    // 跑分开始后延迟刷新 GUI，避免同 tick 大包+施力导致踢人
                    if (ok) {
                        sl.getServer().tell(new net.minecraft.server.TickTask(
                                sl.getServer().getTickCount() + 5, () -> {
                                    if (player.isAlive()) sync(player, sl);
                                }));
                    } else {
                        sync(player, sl);
                    }
                }
                case SCORE_CANCEL -> {
                    PhysScoreRunner.clear(sl);
                    player.displayClientMessage(Component.literal("§e跑分已取消"), true);
                    sync(player, sl);
                }
                case ATTRIB_SHIP -> {
                    boolean ok = PhysAttributionExperiment.start(sl, pkt.shipId, false);
                    player.displayClientMessage(Component.literal(ok
                            ? "§b开始归因实验：#" + pkt.shipId
                            : "§c"+PhysAttributionExperiment.conclusion()), false);
                    sync(player, sl);
                }
                case ATTRIB_AUTO -> {
                    boolean ok = PhysAttributionExperiment.startAuto(sl);
                    player.displayClientMessage(Component.literal(ok
                            ? "§b自动归因已启动"
                            : "§e" + PhysAttributionExperiment.conclusion()), false);
                    sync(player, sl);
                }
                case ATTRIB_CLEAR -> {
                    PhysAttributionExperiment.clear(sl);
                    player.displayClientMessage(Component.literal("§7已清除归因实验"), true);
                    sync(player, sl);
                }
                case OPS_PRESET -> {
                    String msg = PhysOpsPreset.run(sl, player);
                    player.displayClientMessage(Component.literal(msg), false);
                    sync(player, sl);
                }
                case REQUEST_HISTORY -> {
                    PhysicsHistoryLog.ensureLoaded();
                    RadarAddonNetwork.INSTANCE.send(
                            PacketDistributor.PLAYER.with(() -> player),
                            new PhysHistorySyncPacket(PhysicsHistoryLog.viewForGui()));
                }
                case EXPORT_REPORT -> {
                    String msg = PhysicsHistoryLog.exportReport(player.server);
                    player.displayClientMessage(Component.literal(msg), false);
                }
                case OPEN_SHIPYARD -> ShipYardActionPacket.open(player);
                case OPEN_RECYCLE_BIN -> RecycleBinActionPacket.open(player);
                case ARENA_ABORT -> player.displayClientMessage(
                        Component.literal(ArenaOps.adminAbort(player)), false);
                case ARENA_OPEN -> {
                    ArenaOps.openGui(player);
                    player.displayClientMessage(Component.literal("§a已打开对战大厅"), true);
                }
                case ARENA_STATUS -> player.displayClientMessage(
                        Component.literal(ArenaOps.adminStatus()), false);
                case TOGGLE_AUTO_REMEDIATION -> {
                    player.displayClientMessage(Component.literal(
                            PhysAutoRemediation.toggle(player.server)), false);
                    sync(player, sl);
                }
                case REMEDIATE_ONE -> {
                    player.displayClientMessage(Component.literal(
                            PhysAutoRemediation.runManualNext(player.server, player)), false);
                    sync(player, sl);
                }
                case TOGGLE_AUTO_RECLAIM_24H -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardOps.toggleAutoReclaimUnclaimed(player)), false);
                    sync(player, sl);
                }
                case SET_AI_BOOST -> {
                    int v = (int) pkt.shipId;
                    if (v < 100) v = parseInt(pkt.text, 100);
                    player.displayClientMessage(Component.literal("§aTAOV 刷怪加速 "
                            + com.yourname.radaraddon.ops.ServerOpsControl.setAiBoost(player.getServer(), v) + "%（≥100 只加快）"), true);
                    sync(player, sl);
                }
                case TOGGLE_SWEEP_ITEMS -> {
                    boolean on = com.yourname.radaraddon.ops.ServerOpsControl.toggleAutoItems(player.getServer());
                    player.displayClientMessage(Component.literal(on ? "§a自动清掉落：开→回收站" : "§e自动清掉落：关"), true);
                    sync(player, sl);
                }
                case TOGGLE_SWEEP_MOBS -> {
                    boolean on = com.yourname.radaraddon.ops.ServerOpsControl.toggleAutoMobs(player.getServer());
                    player.displayClientMessage(Component.literal(on ? "§a自动清实体：开" : "§e自动清实体：关"), true);
                    sync(player, sl);
                }
                case SET_SWEEP_INTERVAL -> {
                    int sec = (int) pkt.shipId;
                    if (sec <= 0) sec = parseInt(pkt.text, 120);
                    player.displayClientMessage(Component.literal("§a清扫间隔 "
                            + com.yourname.radaraddon.ops.ServerOpsControl.setIntervalSec(player.getServer(), sec) + "s"), true);
                    sync(player, sl);
                }
                case SET_ITEM_CAP -> {
                    int cap = (int) pkt.shipId;
                    if (cap <= 0) cap = parseInt(pkt.text, 200);
                    player.displayClientMessage(Component.literal("§a掉落物上限 "
                            + com.yourname.radaraddon.ops.ServerOpsControl.setItemCap(player.getServer(), cap)), true);
                    sync(player, sl);
                }
                case SET_MOB_CAP -> {
                    int cap = (int) pkt.shipId;
                    if (cap <= 0) cap = parseInt(pkt.text, 80);
                    player.displayClientMessage(Component.literal("§a清扫实体上限 "
                            + com.yourname.radaraddon.ops.ServerOpsControl.setMobCap(player.getServer(), cap)), true);
                    sync(player, sl);
                }
                case ADD_MOB_FILTER -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.ops.ServerOpsControl.addMobFilter(player.getServer(), pkt.text)), true);
                    sync(player, sl);
                }
                case REMOVE_MOB_FILTER -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.ops.ServerOpsControl.removeMobFilter(player.getServer(), pkt.text)), true);
                    sync(player, sl);
                }
                case SWEEP_ITEMS_NOW -> {
                    var d = com.yourname.radaraddon.ops.ServerOpsControl.data(player.getServer());
                    int n = 0;
                    for (var lvl : player.getServer().getAllLevels()) {
                        n += com.yourname.radaraddon.ops.ServerOpsControl.sweepItems(lvl, d, true);
                    }
                    player.displayClientMessage(Component.literal(
                            "§e已扫掉落 " + n + " → 回收站（优先最久的；刚丢约 5 秒内跳过）"), false);
                    sync(player, sl);
                }
                case SWEEP_MOBS_NOW -> {
                    var d = com.yourname.radaraddon.ops.ServerOpsControl.data(player.getServer());
                    int n = 0;
                    for (var lvl : player.getServer().getAllLevels()) {
                        n += com.yourname.radaraddon.ops.ServerOpsControl.sweepMobs(lvl, d, true);
                    }
                    player.displayClientMessage(Component.literal("§e已清匹配实体 " + n), false);
                    sync(player, sl);
                }
                case TOGGLE_PHYS_HUD -> {
                    boolean on = com.yourname.radaraddon.vs2.PhysTpsHudPush.toggle(player);
                    player.displayClientMessage(Component.literal(
                            on ? "§a已开启服务端 PhysTPS 覆盖层（左上角，专用服请看这个而不是官方 VS HUD）"
                                    : "§7已关闭服务端 PhysTPS 覆盖层"), true);
                    sync(player, sl);
                }
                case TOGGLE_OWNER_OFFLINE_RECLAIM -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardOps.toggleAutoReclaimOwnerOffline(player)), false);
                    sync(player, sl);
                }
                case TOGGLE_MARKET_EXPIRE -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardOps.toggleAutoMarketExpire(player)), false);
                    sync(player, sl);
                }
                case TOGGLE_UNCLAIMED_EXPIRE -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardOps.toggleAutoExpireUnclaimed(player)), false);
                    sync(player, sl);
                }
                case TOGGLE_BOOST_PRIORITY -> {
                    boolean next = !com.yourname.radaraddon.vs2.PhysicsThreadBooster.isBoostPriority();
                    com.yourname.radaraddon.vs2.PhysicsThreadBooster.setBoostPriority(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a物理线程提权：开"
                            : "§e物理线程提权：关"), false);
                    sync(player, sl);
                }
                case TOGGLE_BOOST_AFFINITY -> {
                    boolean next = !com.yourname.radaraddon.vs2.PhysicsThreadBooster.isAffinityEnabled();
                    com.yourname.radaraddon.vs2.PhysicsThreadBooster.setAffinityEnabled(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a物理线程绑核：开（下一物理步进生效）"
                            : "§e物理线程绑核：关"), false);
                    sync(player, sl);
                }
                case TOGGLE_SYNC_PHYS -> {
                    Boolean cur = VSPhysicsSoftTuner.getSynchronizePhysics();
                    boolean next = !Boolean.TRUE.equals(cur);
                    player.displayClientMessage(Component.literal(
                            VSPhysicsSoftTuner.setSynchronizePhysics(next)), false);
                    sync(player, sl);
                }
                case TOGGLE_VOXEL_LOD -> {
                    boolean next = !com.yourname.radaraddon.vs2.PhysicsVoxelGovernor.isEnabled();
                    com.yourname.radaraddon.vs2.PhysicsVoxelGovernor.setEnabled(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a体素负载观测：开（保持碰撞精度，不再自动修改LOD）"
                            : "§e体素负载观测：关（碰撞精度不变）"), false);
                    sync(player, sl);
                }
                case INVASIVE_ALL_OFF -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.vs2.VsPhysInvasiveToggles.allOff(player.server)), false);
                    sync(player, sl);
                }
                case TOGGLE_PLAYER_MYSHIP -> {
                    boolean next = com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.toggle(player.server);
                    player.displayClientMessage(Component.literal(next
                            ? "§a普通玩家 /myship：开"
                            : "§e普通玩家 /myship：关（OP 仍可用）"), false);
                    sync(player, sl);
                }
                case TOGGLE_BASE_RAID -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.campaign.CampaignRaids.toggle(player.server)), false);
                    sync(player, sl);
                }
                case TOGGLE_STRIKE_ZONE -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.strike.StrikeZoneOps.toggleMessage(player.server)), false);
                    sync(player, sl);
                }
                case TOGGLE_AI_WRECK -> {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.wreck.AiWreckOps.toggle(player.server)), false);
                    sync(player, sl);
                }
                case TOGGLE_RADAR_DIAG -> {
                    boolean next = !com.yourname.radaraddon.diag.RadarDiagGate.on();
                    com.yourname.radaraddon.diag.RadarDiagGate.set(next);
                    player.displayClientMessage(Component.literal(next
                            ? "§a诊断记录：开（重启后回到关）"
                            : "§e诊断记录：关"), false);
                    sync(player, sl);
                }
            }
            if (pkt.action != Action.REFRESH && pkt.action != Action.REQUEST_HISTORY
                    && pkt.action != Action.CLOSE) {
                com.yourname.radaraddon.debug.AgentDebugLog.info(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_VSPHYS,
                        "PhysDiagActionPacket." + pkt.action,
                        String.valueOf(pkt.action),
                        "{\"shipId\":" + pkt.shipId
                                + ",\"text\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(pkt.text)
                                + "\",\"player\":\""
                                + com.yourname.radaraddon.debug.AgentDebugLog.esc(player.getGameProfile().getName())
                                + "\"}");
            }
            } catch (Throwable t) {
                com.yourname.radaraddon.debug.AgentDebugLog.error(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_VSPHYS,
                        "PhysDiagActionPacket.handle", "UNCAUGHT",
                        String.valueOf(pkt.action) + " crashed", t,
                        com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player));
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void sync(ServerPlayer player, ServerLevel sl) {
        PhysicsTelemetry.tick(sl);
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new PhysDiagSyncPacket(PhysicsTelemetry.snapshot(sl),
                        com.yourname.radaraddon.ops.OpsDiag.from(player.getServer())));
    }

    public static void open(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel sl)) return;
        PhysicsTelemetry.tick(sl);
        PhysicsHistoryLog.ensureLoaded();
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new PhysDiagOpenPacket(PhysicsTelemetry.snapshot(sl),
                        com.yourname.radaraddon.ops.OpsDiag.from(player.getServer())));
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new PhysHistorySyncPacket(PhysicsHistoryLog.viewForGui()));
        com.yourname.radaraddon.vs2.PhysTpsHudPush.set(player, true);
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s == null ? "" : s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }
}
