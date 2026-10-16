package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.shipyard.PlayerYardProfile;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 物理 TPS 长期偏低时的排障工具：
 * 蓝图捕获 → 删船 → 原坐标+5 放出（尽量保留水平朝向）。
 * <p>
 * <b>不再自动删船</b>：低 TPS 仅告警（可开关）；真正排障须 OP 在 vsphys 点「审核排障」。
 * 放出失败会把蓝图写入回收站，避免永久丢失。
 */
public final class PhysAutoRemediation {

    private static final long BELOW_25_MS = TimeUnit.MINUTES.toMillis(20);
    private static final long BELOW_33_MS = TimeUnit.MINUTES.toMillis(30);
    private static final long OBSERVE_MS = TimeUnit.SECONDS.toMillis(30);
    private static final double RECOVER_TPS = 40.0;
    private static final long ALERT_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(5);

    private enum Phase { IDLE, OBSERVING }

    private static volatile Phase phase = Phase.IDLE;
    private static long below25SinceMs;
    private static long below33SinceMs;
    private static long observeUntilMs;
    private static final Set<Long> triedThisCycle = new HashSet<>();
    private static long lastRemediatedId;
    private static String lastRemediatedName = "";
    private static String statusLine = "关闭告警";
    private static boolean busy;
    private static long lastAlertMs;
    private static String pendingHint = "";

    private PhysAutoRemediation() {}

    public static boolean isEnabled(MinecraftServer server) {
        if (server == null) return false;
        return ShipYardSavedData.get(server).autoPhysRemediation;
    }

    /** 仅开关「低 TPS 告警」；不再自动删船。 */
    public static String toggle(MinecraftServer server) {
        ShipYardSavedData data = ShipYardSavedData.get(server);
        data.autoPhysRemediation = !data.autoPhysRemediation;
        data.setDirty();
        if (!data.autoPhysRemediation) {
            resetCycle("关闭告警");
        } else {
            statusLine = "告警开 · 待命（删船需点审核排障）";
            below25SinceMs = 0;
            below33SinceMs = 0;
        }
        return data.autoPhysRemediation
                ? "§a已开启：PhysTPS 长期偏低时告警（不会自动删船；请用「审核排障」）"
                : "§e已关闭排障告警";
    }

    public static String statusLine() {
        return statusLine == null ? "" : statusLine;
    }

    public static String pendingHint() {
        return pendingHint == null ? "" : pendingHint;
    }

    public static boolean enabledFlag(MinecraftServer server) {
        return isEnabled(server);
    }

    /**
     * OP 手动审核排障一艘高危船。
     * @return 给玩家的反馈
     */
    public static String runManualNext(MinecraftServer server, ServerPlayer actor) {
        if (server == null) return "§c服务器无效";
        if (busy) return "§e上一艘仍在处理中，请稍候";
        if (!remediateNext(server)) {
            statusLine = "无合格高危船 · 待命";
            pendingHint = "";
            return "§e没有可排障的高危船（需 HIGH+、嫌疑分≥50、非对战/非已冻）";
        }
        String who = actor == null ? "?" : actor.getGameProfile().getName();
        broadcast(server, "§6人工审核排障：由 " + who + " 处理 #" + lastRemediatedId
                + " " + trim(lastRemediatedName, 24));
        return "§a已审核排障 #" + lastRemediatedId + " " + trim(lastRemediatedName, 24)
                + "（保存→删除→原位+5放出，观察30s）";
    }

    /** 每 5 tick：只计时/告警，绝不自动删船 */
    public static void tick(MinecraftServer server) {
        if (server == null || busy) return;
        if (!isEnabled(server)) {
            if (!"关闭告警".equals(statusLine) && phase == Phase.IDLE && !busy) {
                statusLine = "关闭告警";
            }
            // 人工排障观察阶段仍继续
            if (phase != Phase.OBSERVING) return;
        }

        double tps = PhysicsLoadGovernor.lastPhysTps();
        long now = System.currentTimeMillis();
        updateLowTimers(tps, now);

        if (phase == Phase.OBSERVING) {
            statusLine = String.format(Locale.ROOT,
                    "观察中 剩%ds · 刚处理 #%d %s · TPS %.0f",
                    Math.max(0, (observeUntilMs - now) / 1000L),
                    lastRemediatedId, trim(lastRemediatedName, 16),
                    tps < 0 ? -1 : tps);
            if (now < observeUntilMs) return;

            if (tps >= RECOVER_TPS) {
                broadcast(server, "§a排障观察：PhysTPS 已回升至 "
                        + String.format(Locale.ROOT, "%.0f", tps) + "，本轮结束");
                resetCycle(isEnabled(server) ? "已恢复 · 待命" : "关闭告警");
                pendingHint = "";
                return;
            }
            pendingHint = "观察结束 TPS 仍低 · 可再点「审核排障」处理下一艘";
            statusLine = String.format(Locale.ROOT,
                    "待审核续排 · TPS %.0f · 已试 %d 艘",
                    tps < 0 ? -1 : tps, triedThisCycle.size());
            phase = Phase.IDLE;
            return;
        }

        if (!isEnabled(server)) return;

        boolean trigger25 = below25SinceMs > 0 && (now - below25SinceMs) >= BELOW_25_MS;
        boolean trigger33 = below33SinceMs > 0 && (now - below33SinceMs) >= BELOW_33_MS;
        if (!trigger25 && !trigger33) {
            long left25 = below25SinceMs == 0 ? -1 : Math.max(0, BELOW_25_MS - (now - below25SinceMs));
            long left33 = below33SinceMs == 0 ? -1 : Math.max(0, BELOW_33_MS - (now - below33SinceMs));
            if (tps >= 0 && tps < 33) {
                statusLine = String.format(Locale.ROOT,
                        "计时中 TPS %.0f · <25剩%sm · <33剩%sm",
                        tps,
                        left25 < 0 ? "—" : (left25 / 60000L),
                        left33 < 0 ? "—" : (left33 / 60000L));
            } else {
                statusLine = String.format(Locale.ROOT, "待命 · TPS %s",
                        tps < 0 ? "—" : String.format(Locale.ROOT, "%.0f", tps));
            }
            pendingHint = "";
            return;
        }

        String why = trigger25 ? "PhysTPS<25 已满20分钟" : "PhysTPS<33 已满30分钟";
        statusLine = "§c待审核 · " + why + " · 请点「审核排障」";
        pendingHint = why + " · 不会自动删船";
        if (now - lastAlertMs >= ALERT_COOLDOWN_MS) {
            lastAlertMs = now;
            broadcast(server, "§c排障告警：" + why + " — §e不会自动删船，OP 请打开 vsphys →「审核排障」");
        }
    }

    private static void updateLowTimers(double tps, long now) {
        if (tps < 0) return;
        if (tps < 25) {
            if (below25SinceMs == 0) below25SinceMs = now;
        } else {
            below25SinceMs = 0;
        }
        if (tps < 33) {
            if (below33SinceMs == 0) below33SinceMs = now;
        } else {
            below33SinceMs = 0;
        }
    }

    private static boolean remediateNext(MinecraftServer server) {
        ServerLevel level = pickLevel(server);
        if (level == null) return false;
        PhysicsTelemetry.tick(level);
        PhysicsTelemetrySnap snap = PhysicsTelemetry.snapshot(level);
        if (snap == null || snap.topSuspects() == null || snap.topSuspects().isEmpty()) return false;

        for (PhysicsTelemetryShipSample s : snap.topSuspects()) {
            if (!isEligible(s)) continue;
            return remediateOne(server, level, s);
        }
        return false;
    }

    private static boolean isEligible(PhysicsTelemetryShipSample s) {
        if (s == null || s.id() <= 0) return false;
        if (triedThisCycle.contains(s.id())) return false;
        // 对战船绝不碰
        if (ArenaTeamRegistry.isActive()
                && ArenaTeamRegistry.sideOfShipRaw(s.id()) != com.yourname.radaraddon.arena.ArenaSide.NONE) {
            return false;
        }
        // 已冻结的先跳过（人工冻结 / 救急隔离）
        if (s.frozen()) return false;
        // 只处理 HIGH / CRITICAL，且嫌疑分够高
        if (s.risk().ordinal() < PhysicsTelemetryRisk.HIGH.ordinal()) return false;
        if (s.suspectScore() < 50) return false;
        // 纯停泊低分不碰
        if ("PARKED".equals(s.life()) && s.suspectScore() < 80 && !s.nan() && !s.huge()) return false;
        return true;
    }

    private static boolean remediateOne(MinecraftServer server, ServerLevel level,
                                       PhysicsTelemetryShipSample sample) {
        busy = true;
        long shipId = sample.id();
        triedThisCycle.add(shipId);
        lastRemediatedId = shipId;
        lastRemediatedName = sample.name() == null ? "" : sample.name();
        statusLine = "处理中 #" + shipId + " " + trim(lastRemediatedName, 16);

        AircraftBlueprint bp = null;
        UUID owner = null;
        boolean shipGone = false;
        try {
            Object ship = VS2ReflectionHelper.getShipById(level, shipId);
            if (ship == null) {
                        broadcast(server, "§e排障：船 #" + shipId + " 已不存在，跳过");
                busy = false;
                return remediateNext(server);
            }

            Vec3 worldPos = VS2ReflectionHelper.getShipPos(ship);
            if (worldPos == null) worldPos = sample.pos();
            Direction nose = VS2ReflectionHelper.getShipForwardHorizontal(ship);
            double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
            String slug = VS2ReflectionHelper.getShipSlug(ship);
            ShipYardSavedData data = ShipYardSavedData.get(server);
            owner = data.worldClaims.get(shipId);

            if (!VS2ShipOps.deleteReady(level, ship)) {
                // 捕获会改世界：删不了先不动
                broadcast(server, "§e排障：#" + shipId + " 未完全加载，跳过");
                enterObserve();
                return true;
            }
            ShipYardCaptureGuard.begin();
            try {
                bp = FullShipIO.captureKeepItems(level, ship,
                        slug == null || slug.isBlank() ? ("auto#" + shipId) : slug);
                if (bp == null) {
                    broadcast(server, "§c排障：#" + shipId + " 捕获失败，跳过");
                    enterObserve();
                    return true;
                }
                bp.nose = nose;
                bp.yawRad = yaw;
                bp.captureWorldX = worldPos.x;
                bp.captureWorldY = worldPos.y;
                bp.captureWorldZ = worldPos.z;
                BlueprintControlCraft.deleteCompanionShips(level, bp.companions);
                if (!VS2ShipOps.deleteShipConfirmed(level, ship, com.yourname.radaraddon.combat.ShipLostReason.UNKNOWN)) {
                    // 删失败：原船保留在世界，不另进回收站（旧做法一船两份）
                    broadcast(server, "§c排障：#" + shipId + " 删除失败，原船保留");
                    enterObserve();
                    return true;
                }
                shipGone = true;
            } finally {
                ShipYardCaptureGuard.end();
            }

            com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry.remove(level, shipId);
            data.worldClaims.remove(shipId);
            data.unclaimedSeenSince.remove(shipId);
            if (owner != null) {
                PlayerYardProfile p = data.profiles.get(owner);
                if (p != null) p.removeBound(shipId);
            }

            int sx = Math.max(1, bp.sizeX);
            int sz = Math.max(1, bp.sizeZ);
            Rotation rot = BlueprintIO.rotationBetween(Direction.SOUTH, nose);
            int outSx = BlueprintIO.sizeXAfter(sx, sz, rot);
            int outSz = BlueprintIO.sizeZAfter(sx, sz, rot);
            double tx = worldPos.x;
            double ty = worldPos.y + 5.0;
            double tz = worldPos.z;
            // 临时改捕获坐标，避免 deploy 延迟回调误用旧 y
            bp.captureWorldX = tx;
            bp.captureWorldY = ty;
            bp.captureWorldZ = tz;
            BlockPos origin = BlockPos.containing(tx - outSx / 2.0, ty, tz - outSz / 2.0);

            Object newShip = FullShipIO.deployKeepItems(level, bp, origin, rot);
            if (newShip == null) {
                ShipYardOps.stashBlueprintToUnclaimed(server, bp,
                        "排障放出失败 · 原#" + shipId + " · @"
                                + String.format(Locale.ROOT, "%.0f,%.0f,%.0f", tx, ty, tz));
                broadcast(server, "§c排障：#" + shipId + " 放出失败，蓝图已保存到回收站");
                data.setDirty();
                enterObserve();
                return true;
            }

            long newId = VS2ReflectionHelper.getShipId(newShip);
            VS2ShipOps.teleportShipPose(level, newShip, new Vec3(tx, ty, tz),
                    Double.isNaN(yaw) ? Double.NaN : yaw);
            if (slug != null && !slug.isBlank()) VS2ShipOps.renameShip(newShip, slug);

            if (owner != null && newId > 0) {
                data.worldClaims.put(newId, owner);
                PlayerYardProfile p = data.profile(owner);
                p.addBound(newId);
                // EW-06：同一条船换了 id，保单跟着迁过去（主人不变，累计数保留）。
                com.yourname.radaraddon.shipyard.InsuranceHooks.remapped(data, owner, shipId, newId);
            }
            data.setDirty();

            triedThisCycle.add(newId);
            lastRemediatedId = newId;
            broadcast(server, "§a排障：#" + shipId + " → #" + newId
                    + " @" + String.format(Locale.ROOT, "%.0f,%.0f,%.0f", tx, ty, tz)
                    + " 朝向 " + nose.getSerializedName()
                    + " · 观察 30s");

            statusLine = "观察中 · #" + newId;
            enterObserve();
            return true;
        } catch (Throwable t) {
            System.err.println("[PhysAutoRemediation] failed: " + t.getMessage());
            t.printStackTrace();
            // 只有原船已删才备份：原船还在时再存一份就是一船两份。
            boolean stash = bp != null && shipGone;
            if (stash) {
                ShipYardOps.stashBlueprintToUnclaimed(server, bp,
                        "排障异常备份 · #" + shipId + " · " + t.getClass().getSimpleName());
            }
            broadcast(server, "§c排障异常: " + t.getClass().getSimpleName()
                    + (stash ? "（蓝图已进回收站）" : ""));
            enterObserve();
            return true;
        }
    }

    private static void enterObserve() {
        phase = Phase.OBSERVING;
        observeUntilMs = System.currentTimeMillis() + OBSERVE_MS;
        busy = false;
    }

    private static ServerLevel pickLevel(MinecraftServer server) {
        ServerLevel best = null;
        int bestN = -1;
        for (ServerLevel level : server.getAllLevels()) {
            try {
                PhysicsTelemetrySnap s = PhysicsTelemetry.snapshot(level);
                int n = s == null || s.topSuspects() == null ? 0 : s.topSuspects().size();
                if (n > bestN) {
                    bestN = n;
                    best = level;
                }
            } catch (Exception ignored) {}
        }
        return best != null ? best : server.overworld();
    }

    private static void resetCycle(String status) {
        phase = Phase.IDLE;
        triedThisCycle.clear();
        observeUntilMs = 0;
        below25SinceMs = 0;
        below33SinceMs = 0;
        statusLine = status == null ? "待命" : status;
        busy = false;
    }

    private static void broadcast(MinecraftServer server, String msg) {
        if (server == null || msg == null) return;
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.hasPermissions(2)) p.displayClientMessage(c, false);
        }
        System.out.println("[PhysAutoRemediation] " + msg.replaceAll("§.", ""));
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }
}
