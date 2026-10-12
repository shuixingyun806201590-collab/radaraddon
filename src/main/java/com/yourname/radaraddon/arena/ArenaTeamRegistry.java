package com.yourname.radaraddon.arena;

import net.minecraft.server.level.ServerPlayer;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 对战期间船/玩家 → 阵营。供 TAOV 炮控 Mixin 过滤友军。
 * 解析失败时回退 ArenaRoom / AI blackboard，避免「未登记 → 原版乱射队友」。
 */
public final class ArenaTeamRegistry {

    private static final Map<Long, ArenaSide> SHIPS = new ConcurrentHashMap<>();
    private static final Map<UUID, ArenaSide> PLAYERS = new ConcurrentHashMap<>();
    private static volatile boolean active;

    private ArenaTeamRegistry() {}

    public static void clear() {
        SHIPS.clear();
        PLAYERS.clear();
        active = false;
    }

    public static void beginMatch() {
        SHIPS.clear();
        PLAYERS.clear();
        active = true;
    }

    public static boolean isActive() {
        return active;
    }

    public static void bindShip(long shipId, ArenaSide side) {
        if (shipId <= 0 || side == null || side == ArenaSide.NONE) return;
        SHIPS.put(shipId, side);
    }

    public static void bindPlayer(UUID playerId, ArenaSide side) {
        if (playerId == null || side == null || side == ArenaSide.NONE) return;
        PLAYERS.put(playerId, side);
    }

    public static void unbindShip(long shipId) {
        SHIPS.remove(shipId);
    }

    public static void unbindPlayer(UUID playerId) {
        if (playerId != null) PLAYERS.remove(playerId);
    }

    /** 直接查表，不做回退 */
    public static ArenaSide sideOfShipRaw(long shipId) {
        if (shipId <= 0) return ArenaSide.NONE;
        return SHIPS.getOrDefault(shipId, ArenaSide.NONE);
    }

    public static ArenaSide sideOfPlayerRaw(UUID playerId) {
        if (playerId == null) return ArenaSide.NONE;
        return PLAYERS.getOrDefault(playerId, ArenaSide.NONE);
    }

    /**
     * 解析船阵营：登记表 → ArenaRoom.shipEntityId → AI blackboard → 位置贴近席位船。
     */
    public static ArenaSide resolveShipSide(long shipId, Object serverShip) {
        if (!active) return ArenaSide.NONE;
        if (shipId > 0) {
            ArenaSide s = sideOfShipRaw(shipId);
            if (s != ArenaSide.NONE) return s;
            try {
                for (ArenaParticipant p : ArenaRoom.get().all()) {
                    if (p.shipEntityId == shipId && p.isFighter()) {
                        bindShip(shipId, p.side);
                        return p.side;
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (serverShip != null) {
            ArenaSide s = TaovAiBridge.readArenaSide(serverShip);
            if (s != ArenaSide.NONE) {
                if (shipId > 0) bindShip(shipId, s);
                long realId = VS2ReflectionHelper.getShipId(serverShip);
                if (realId > 0) bindShip(realId, s);
                return s;
            }
            // 用世界坐标贴近房间里已部署的船
            Vec3 pos = VS2ReflectionHelper.getShipPos(serverShip);
            if (pos != null) {
                ArenaSide near = matchSideByPosition(pos.x, pos.z, 64.0);
                if (near != ArenaSide.NONE) {
                    if (shipId > 0) bindShip(shipId, near);
                    long realId = VS2ReflectionHelper.getShipId(serverShip);
                    if (realId > 0) bindShip(realId, near);
                    return near;
                }
            }
        }
        return ArenaSide.NONE;
    }

    /** 仅当唯一最近席位明显领先第二近时才认，避免两船靠近时误绑对面。 */
    private static ArenaSide matchSideByPosition(double x, double z, double maxDist) {
        try {
            ArenaSide best = ArenaSide.NONE;
            double bestD = maxDist * maxDist;
            double secondD = Double.MAX_VALUE;
            for (ArenaParticipant p : ArenaRoom.get().all()) {
                if (!p.isFighter() || p.shipEntityId <= 0) continue;
                double dx = p.shipX - x;
                double dz = p.shipZ - z;
                double d = dx * dx + dz * dz;
                if (d < bestD) {
                    secondD = bestD;
                    bestD = d;
                    best = p.side;
                } else if (d < secondD) {
                    secondD = d;
                }
            }
            double margin = 16.0 * 16.0;
            if (best == ArenaSide.NONE || secondD - bestD < margin) return ArenaSide.NONE;
            return best;
        } catch (Throwable t) {
            return ArenaSide.NONE;
        }
    }

    public static ArenaSide sideOfShip(long shipId) {
        return resolveShipSide(shipId, null);
    }

    /**
     * 解析玩家阵营：登记表 → ArenaRoom 席位。
     */
    public static ArenaSide resolvePlayerSide(UUID playerId) {
        if (!active || playerId == null) return ArenaSide.NONE;
        ArenaSide s = sideOfPlayerRaw(playerId);
        if (s != ArenaSide.NONE) return s;
        try {
            ArenaParticipant p = ArenaRoom.get().get(playerId);
            if (p != null && p.isFighter() && !p.dead) {
                bindPlayer(playerId, p.side);
                return p.side;
            }
        } catch (Throwable ignored) {}
        return ArenaSide.NONE;
    }

    public static ArenaSide sideOfPlayer(UUID playerId) {
        return resolvePlayerSide(playerId);
    }

    public static ArenaSide sideOfPlayer(ServerPlayer player) {
        return player == null ? ArenaSide.NONE : resolvePlayerSide(player.getUUID());
    }

    public static boolean isAlly(ArenaSide a, ArenaSide b) {
        return a != null && b != null && a != ArenaSide.NONE && a == b;
    }

    public static boolean isEnemy(ArenaSide a, ArenaSide b) {
        return a == ArenaSide.BLUE && b == ArenaSide.RED
                || a == ArenaSide.RED && b == ArenaSide.BLUE;
    }

    public static boolean isFriendlyFirePlayer(long shooterShipId, ServerPlayer target) {
        if (!active || target == null) return false;
        ArenaSide shooter = resolveShipSide(shooterShipId, null);
        if (shooter == ArenaSide.NONE) return false;
        return isAlly(shooter, resolvePlayerSide(target.getUUID()));
    }

    public static boolean isFriendlyFireShip(long shooterShipId, long targetShipId) {
        if (!active) return false;
        return isAlly(resolveShipSide(shooterShipId, null), resolveShipSide(targetShipId, null));
    }

    public static java.util.Set<Map.Entry<Long, ArenaSide>> shipEntries() {
        return java.util.Collections.unmodifiableSet(SHIPS.entrySet());
    }

    /** 开战中定期把房间席位刷回登记表（防漏绑） */
    public static void resyncFromRoom() {
        if (!active) return;
        try {
            ArenaRoom room = ArenaRoom.get();
            for (ArenaParticipant p : room.all()) {
                if (!p.isFighter() || p.dead) continue;
                if (!p.isDevBot) {
                    bindPlayer(p.playerId, p.side);
                }
                if (p.shipEntityId > 0) {
                    bindShip(p.shipEntityId, p.side);
                }
            }
        } catch (Throwable ignored) {}
    }
}
