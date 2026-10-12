package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Mixin 回调：对战中只允许确认敌对目标；阵营不明则清空列表（宁可不打，也不误伤）。 */
public final class ArenaFriendlyFire {

    private static Method shipGetId;

    private ArenaFriendlyFire() {}

    public static long shipId(Object shipOrSelf) {
        if (shipOrSelf == null) return -1L;
        long viaVs = VS2ReflectionHelper.getShipId(shipOrSelf);
        if (viaVs > 0) return viaVs;
        try {
            if (shipGetId == null) {
                shipGetId = shipOrSelf.getClass().getMethod("getId");
            }
            Object v = shipGetId.invoke(shipOrSelf);
            return v instanceof Long l ? l : ((Number) v).longValue();
        } catch (Throwable t) {
            try {
                Method m = shipOrSelf.getClass().getMethod("getId");
                Object v = m.invoke(shipOrSelf);
                return ((Number) v).longValue();
            } catch (Throwable ignored) {
                return -1L;
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void filterPlayers(long shooterShipId, List list) {
        filterPlayers(shooterShipId, null, list);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void filterPlayers(long shooterShipId, Object serverShip, List list) {
        if (!ArenaTeamRegistry.isActive() || list == null) return;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, serverShip);
        if (shooter == ArenaSide.NONE) {
            list.clear();
            return;
        }
        Iterator it = list.iterator();
        while (it.hasNext()) {
            Object o = it.next();
            if (!(o instanceof ServerPlayer sp)) {
                it.remove();
                continue;
            }
            if (!ArenaTeamRegistry.isEnemy(shooter, ArenaTeamRegistry.resolvePlayerSide(sp.getUUID()))) {
                it.remove();
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void filterShips(long shooterShipId, List list) {
        filterShips(shooterShipId, null, list);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void filterShips(long shooterShipId, Object serverShip, List list) {
        if (!ArenaTeamRegistry.isActive() || list == null) return;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, serverShip);
        if (shooter == ArenaSide.NONE) {
            list.clear();
            return;
        }
        Iterator it = list.iterator();
        while (it.hasNext()) {
            Object o = it.next();
            long tid = shipId(o);
            ArenaSide target = ArenaTeamRegistry.resolveShipSide(tid, o);
            if (!ArenaTeamRegistry.isEnemy(shooter, target)) {
                it.remove();
            }
        }
    }

    public static boolean isForbiddenPlayerTarget(long shooterShipId, Object serverShip, ServerPlayer target) {
        if (!ArenaTeamRegistry.isActive() || target == null) return false;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, serverShip);
        if (shooter == ArenaSide.NONE) return true;
        return !ArenaTeamRegistry.isEnemy(shooter, ArenaTeamRegistry.resolvePlayerSide(target.getUUID()));
    }

    public static boolean isForbiddenShipTarget(long shooterShipId, Object serverShip, long targetShipId, Object targetShip) {
        if (!ArenaTeamRegistry.isActive()) return false;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, serverShip);
        if (shooter == ArenaSide.NONE) return true;
        ArenaSide target = ArenaTeamRegistry.resolveShipSide(targetShipId, targetShip);
        return !ArenaTeamRegistry.isEnemy(shooter, target);
    }

    /** 从 AITarget 反射判断并清空非法目标 */
    public static void clearIfForbidden(Object aiTarget, long shooterShipId, Object shooterShip) {
        if (!ArenaTeamRegistry.isActive() || aiTarget == null) return;
        try {
            Object status = aiTarget.getClass().getMethod("status").invoke(aiTarget);
            String st = String.valueOf(status);
            if ("PLAYER".equals(st)) {
                Object uuid = aiTarget.getClass().getMethod("latestSelectedEntityUUID").invoke(aiTarget);
                if (uuid instanceof UUID id) {
                    // 无 level 时仅靠 registry
                    ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, shooterShip);
                    ArenaSide ps = ArenaTeamRegistry.resolvePlayerSide(id);
                    if (shooter == ArenaSide.NONE || !ArenaTeamRegistry.isEnemy(shooter, ps)) {
                        aiTarget.getClass().getMethod("clear").invoke(aiTarget);
                    }
                }
            } else if ("SHIP".equals(st)) {
                Object sid = aiTarget.getClass().getMethod("latestSelectedShip").invoke(aiTarget);
                long tid = sid instanceof Number n ? n.longValue() : -1L;
                if (isForbiddenShipTarget(shooterShipId, shooterShip, tid, null)) {
                    aiTarget.getClass().getMethod("clear").invoke(aiTarget);
                }
            }
        } catch (Throwable ignored) {}
    }
}
