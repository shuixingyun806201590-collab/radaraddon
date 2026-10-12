package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 船上方块与玩家的距离判定（船坞坐标 ↔ 世界坐标）。
 */
public final class ShipBlockAccess {

    private ShipBlockAccess() {}

    public static Vec3 blockWorldCenter(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl) {
            return VsShipCache.getBlockWorldPos(sl, pos);
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (w != null) return w;
            Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
            if (shipPos != null) return shipPos;
        }
        return Vec3.atCenterOf(pos);
    }

    /**
     * 世界距离与船坞距离取较小值；同船直接放行。
     * 大船上若只用「到舰体重心 ≤16」会误拒电源/水听等全部操作包。
     * 高速时玩家世界坐标与船体 transform/AABB 会错开一两拍，必须再比船坞系距离并按舰速放宽。
     */
    public static boolean isPlayerNear(Player player, Level level, BlockPos pos, double range) {
        if (player == null || level == null || pos == null) return false;
        double r2 = range * range;
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= r2) {
            return true;
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship == null) return false;
        return isPlayerNearKnownShip(player, level, pos, range, ship);
    }

    /** 调用方已拿到管理该块的舰，避免每个玩家再查一次。 */
    public static boolean isPlayerNearKnownShip(Player player, Level level, BlockPos pos, double range, Object ship) {
        if (player == null || level == null || pos == null || ship == null) return false;
        double r2 = range * range;
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= r2) {
            return true;
        }
        Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(
                ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (world == null) {
            world = VS2ReflectionHelper.getShipPos(ship);
        }
        if (world != null && player.position().distanceToSqr(world) <= r2) return true;

        double pad = speedPad(ship);
        double need = range + pad;

        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, player.getX(), player.getY(), player.getZ());
        if (yard != null && yard.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= need * need) {
            return true;
        }

        Object atPlayer = VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
        if (atPlayer != null && VS2ReflectionHelper.getShipId(atPlayer) == VS2ReflectionHelper.getShipId(ship)) {
            return true;
        }

        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        if (aabb != null && aabb.inflate(Math.max(4.0, range * 0.25) + pad).contains(player.position())) {
            return true;
        }
        double hull = VS2ReflectionHelper.distanceToShipHull(player.position(), ship);
        return hull <= Math.max(range, 24.0) + pad;
    }

    /** 约 4 tick 的实体/物理不同步，高速船上世界坐标会漂出 stillValid 半径。 */
    private static double speedPad(Object ship) {
        Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
        if (v == null) return 0;
        return Math.min(48.0, v.length() * 0.2);
    }
}
