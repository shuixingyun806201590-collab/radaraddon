package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * 同舰螺旋桨扫描：驾驶台「全桨 AUTO」等。
 */
public final class AirshipRotorScan {

    private AirshipRotorScan() {}

    /** @return 设为 AUTO 的桨数量 */
    public static int enableAllAuto(ServerLevel level, BlockPos from) {
        if (level == null || from == null) return 0;
        Object ship = VsPhysics.shipAt(level, from);
        long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        int n = 0;
        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        if (yard != null) {
            int minX = (int) Math.floor(yard.minX) - 1;
            int maxX = (int) Math.ceil(yard.maxX) + 1;
            int minY = (int) Math.floor(yard.minY) - 1;
            int maxY = (int) Math.ceil(yard.maxY) + 1;
            int minZ = (int) Math.floor(yard.minZ) - 1;
            int maxZ = (int) Math.ceil(yard.maxZ) + 1;
            MutableBlockPos m = new MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        m.set(x, y, z);
                        n += tryEnable(level, m, shipId);
                    }
                }
            }
            if (n > 0) return n;
        }
        MutableBlockPos m = new MutableBlockPos();
        for (int dx = -48; dx <= 48; dx += 2) {
            for (int dy = -16; dy <= 24; dy += 2) {
                for (int dz = -48; dz <= 48; dz += 2) {
                    m.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    n += tryEnable(level, m, shipId);
                }
            }
        }
        return n;
    }

    private static int tryEnable(ServerLevel level, BlockPos pos, long shipId) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof HeliRotorBlockEntity rotor)) return 0;
        if (shipId != 0L) {
            Object other = VsPhysics.shipAt(level, pos);
            if (other == null || VS2ReflectionHelper.getShipId(other) != shipId) return 0;
        }
        rotor.setAutoEnabled(true);
        return 1;
    }
}
