package com.yourname.radaraddon.testflight;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Explicit, ride-bound ownership. Only the server thread reads/writes these maps; the VS adapter publishes immutable,
 * expiring physics commands. A missing rider, a new seat, a different loaded hull or a missed heartbeat always releases.
 */
public final class TestFlightSessions {
    private static final Map<UUID, TestFlightSession> PLAYERS = new HashMap<>();
    private static final Map<Long, UUID> SHIPS = new HashMap<>();
    private static MinecraftServer ownerServer;
    private static long nextToken;

    private TestFlightSessions() {}

    /** Null means success; a failure leaves no newly created physics lease behind. */
    public static String enable(ServerPlayer player, double speed) {
        String invalid = eligibility(player);
        if (invalid != null) return invalid;
        if (!validSpeed(speed)) return "速度必须是 0–1000 m/s 的有限数值。";
        if (com.yourname.radaraddon.testflight.craft.CraftSessions.active(player)) return "请先用 /radar_fly off 解除控制学模式。";
        useServer(player.getServer());
        Entity seat = player.getVehicle();
        Object associated = VsPhysics.seatedShip(player);
        long shipId = VsPhysics.shipId(associated);
        Object ship = VsPhysics.loadedShipById(player.serverLevel(), shipId);
        if (shipId <= 0 || ship == null || !VsPhysics.isShipInDimension(player.level(), ship)) {
            return "没有找到当前坐垫所属的已加载 VS 结构。请先坐上飞机的坐垫。";
        }
        UUID owner = SHIPS.get(shipId);
        if (owner != null && !owner.equals(player.getUUID())) return "这架飞机已有另一名玩家启用测试飞行。";
        if (VsPhysics.isStaticHeld(shipId)) return "这架飞机被显式冻结；请先解除原有冻结，再启用测试飞行。";
        if (VsPhysics.cruiseStepsPerSecond(ship) >= 0) return "这架飞机正在巡航测试；请先执行 /radar_cruise stop。";
        var attitude = VsPhysics.testFlightRotation(ship);
        if (attitude == null) return "无法读取船体的有效姿态，未启用测试飞行。";

        // An explicit 'on' may replace this player's previous lease; background ticks never do this.
        disable(player, "", false);
        long token = ++nextToken;
        if (token == 0) token = ++nextToken;
        TestFlightSession session = new TestFlightSession(player.getUUID(), seat.getUUID(), player.level().dimension(),
                shipId, ship, token, attitude, speed);
        try {
            String error = publish(player, session);
            if (error != null) {
                VsPhysics.testFlightStop(ship, token);
                return error;
            }
            PLAYERS.put(session.playerId, session);
            SHIPS.put(shipId, session.playerId);
            return null;
        } catch (RuntimeException | LinkageError failure) {
            VsPhysics.testFlightStop(ship, token);
            RadarAddonMod.LOGGER.warn("[RadarFly] cannot start test flight for ship {}", shipId, failure);
            return "测试飞行初始化失败，已解除本次接管；详细原因已记录到日志。";
        }
    }

    public static String changeSpeed(ServerPlayer player, double speed) {
        if (!validSpeed(speed)) return "速度必须是 0–1000 m/s 的有限数值。";
        TestFlightSession session = PLAYERS.get(player.getUUID());
        if (session == null) return "请先坐上飞机并执行 /radar_fly on。";
        String invalid = stillRiding(player, session);
        if (invalid != null) {
            disable(player, "", false);
            return invalid;
        }
        if (!VsPhysics.testFlightActive(session.shipId)) {
            String error = backendError(session, "控制心跳已过期，请重新执行 /radar_fly on。");
            disable(player, "", false);
            return error;
        }
        session.speed = speed;
        session.holdPosition = null;
        try {
            String error = publish(player, session);
            if (error != null) disable(player, "", false);
            return error;
        } catch (RuntimeException | LinkageError failure) {
            disable(player, "", false);
            RadarAddonMod.LOGGER.warn("[RadarFly] cannot update test flight for ship {}", session.shipId, failure);
            return "更新测试飞行时发生错误，已解除接管；详细原因已记录到日志。";
        }
    }

    public static String hover(ServerPlayer player) {
        return changeSpeed(player, 0.0);
    }

    public static boolean disable(ServerPlayer player, String reason, boolean notify) {
        if (player == null) return false;
        TestFlightSession session = PLAYERS.remove(player.getUUID());
        if (session == null) return false;
        release(session);
        if (notify && reason != null && !reason.isBlank()) player.sendSystemMessage(Component.literal(reason));
        return true;
    }

    /** Only active leases are visited. No ship, block-entity, or global player scan is performed. */
    public static void tick(MinecraftServer server) {
        if (server == null) return;
        useServer(server);
        if (PLAYERS.isEmpty()) return;
        for (TestFlightSession session : new ArrayList<>(PLAYERS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.playerId);
            try {
                String reason = stillRiding(player, session);
                if (reason == null && !VsPhysics.testFlightActive(session.shipId)) {
                    reason = backendError(session, "控制心跳已过期，请重新执行 /radar_fly on。");
                }
                if (reason == null) reason = publish(player, session);
                if (reason != null) end(session, player, reason);
            } catch (RuntimeException | LinkageError failure) {
                RadarAddonMod.LOGGER.warn("[RadarFly] test flight tick failed for ship {}", session.shipId, failure);
                end(session, player, "测试飞行遇到错误，已解除接管；详细原因已记录到日志。");
            }
        }
    }

    public static String status(ServerPlayer player) {
        TestFlightSession session = PLAYERS.get(player.getUUID());
        if (session == null) return "测试飞行：未启用。坐上 VS 飞机坐垫后执行 /radar_fly on [速度]。";
        String invalid = stillRiding(player, session);
        if (invalid == null && !VsPhysics.testFlightActive(session.shipId)) {
            invalid = backendError(session, "控制心跳已过期，请重新执行 /radar_fly on。");
        }
        if (invalid != null) {
            disable(player, "", false);
            return "测试飞行已解除：" + invalid;
        }
        Vec3 velocity = VsPhysics.linearVelocity(session.ship);
        double actual = finite(velocity) ? TestFlightMath.norm(velocity.x, velocity.y, velocity.z) : Double.NaN;
        return String.format(Locale.ROOT, "测试飞行：船 %d，%s；目标 %.1f m/s，实际 %.1f m/s；机身姿态保持。"
                        + " hover 减速悬停，off 解除接管。", session.shipId,
                session.speed > 0.0 ? "沿准星移动" : session.holdPosition == null ? "减速中" : "悬停", session.speed, actual);
    }

    public static void shutdown(MinecraftServer server) {
        if (ownerServer != null && ownerServer != server) return;
        clear();
        ownerServer = null;
    }

    private static void useServer(MinecraftServer server) {
        if (ownerServer == server) return;
        clear();
        ownerServer = server;
    }

    private static void clear() {
        for (TestFlightSession session : new ArrayList<>(PLAYERS.values())) release(session);
        PLAYERS.clear();
        SHIPS.clear();
        // Clears compatibility suppression as well, including any orphaned adapter lease.
        VsPhysics.clearTestFlights();
    }

    private static String eligibility(ServerPlayer player) {
        if (player == null || player.getServer() == null) return "只能由服务器中的玩家执行测试飞行。";
        if (!player.createCommandSourceStack().hasPermission(2)) return "测试飞行需要管理员权限（OP 2）。";
        if (!player.isAlive() || player.isRemoved() || player.isSpectator()) return "只有存活且非旁观模式的玩家可以测试飞行。";
        Entity seat = player.getVehicle();
        if (seat == null || seat.isRemoved() || seat.level() != player.level()) return "请先坐上 VS 飞机的坐垫。";
        if (!VsPhysics.isLiveLevel(player.level())) return "当前不是可控制 VS 结构的真实游戏世界。";
        return null;
    }

    private static String stillRiding(ServerPlayer player, TestFlightSession session) {
        String invalid = eligibility(player);
        if (invalid != null) return invalid;
        if (player.getServer() != ownerServer || !session.dimension.equals(player.level().dimension())) {
            return "世界或维度已经改变，测试飞行已解除。";
        }
        if (!session.seatId.equals(player.getVehicle().getUUID())) return "已经离开原来的坐垫，测试飞行已解除。";
        Object ship = VsPhysics.loadedShipById(player.serverLevel(), session.shipId);
        if (ship != session.ship || !VsPhysics.isShipInDimension(player.level(), ship)) {
            return "原 VS 结构已卸载、删除或被替换，测试飞行已解除。";
        }
        if (VsPhysics.shipId(VsPhysics.seatedShip(player)) != session.shipId) {
            return "当前坐垫已不属于原 VS 结构，测试飞行已解除。";
        }
        if (VsPhysics.isStaticHeld(session.shipId)) return "船体被其他系统冻结，测试飞行已解除。";
        return null;
    }

    private static String publish(ServerPlayer player, TestFlightSession session) {
        Vec3 target = Vec3.ZERO;
        if (session.speed > 0.0) {
            // VS beta.10 already rotates Entity.getLookAngle into world space for mounted riders.
            // Rotating it again gives the wrong heading; rotating the hull toward this body-attached aim self-steers.
            Vec3 look = player.getLookAngle();
            double[] desired = look == null ? null : TestFlightMath.targetVelocity(look.x, look.y, look.z, session.speed);
            if (desired == null) return "玩家视线无效，测试飞行已解除。";
            target = new Vec3(desired[0], desired[1], desired[2]);
            session.holdPosition = null;
        } else if (session.holdPosition == null) {
            Vec3 velocity = VsPhysics.linearVelocity(session.ship);
            if (!finite(velocity)) return "船体速度无效，测试飞行已解除。";
            // First brake to rest. Holding the position at the instant 'hover' was typed would pull a fast hull backwards.
            if (TestFlightMath.norm(velocity.x, velocity.y, velocity.z) < 1.0) {
                Vec3 position = VsPhysics.worldPos(session.ship);
                if (!finite(position)) return "无法读取船体世界位置，测试飞行已解除。";
                session.holdPosition = position;
            }
        }
        if (VsPhysics.testFlight(session.ship, session.token, target, session.attitude, session.holdPosition)) return null;
        return backendError(session, "无法接管船体；请检查船体是否已加载、冻结或被其他控制器接管。");
    }

    private static String backendError(TestFlightSession session, String fallback) {
        String error = VsPhysics.testFlightError(session.ship, session.token);
        return error == null || error.isBlank() ? fallback : error;
    }

    private static void end(TestFlightSession session, ServerPlayer player, String reason) {
        PLAYERS.remove(session.playerId, session);
        release(session);
        if (player != null) player.sendSystemMessage(Component.literal("测试飞行已停止：" + reason));
    }

    private static void release(TestFlightSession session) {
        SHIPS.remove(session.shipId, session.playerId);
        VsPhysics.testFlightStop(session.ship, session.token);
    }

    private static boolean validSpeed(double speed) {
        return Double.isFinite(speed) && speed >= 0.0 && speed <= TestFlightCommands.MAX_SPEED;
    }

    private static boolean finite(Vec3 value) {
        return value != null && TestFlightMath.finite(value.x, value.y, value.z);
    }
}
