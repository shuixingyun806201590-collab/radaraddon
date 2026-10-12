package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 在弹药库所在的图里找最近的炮架。只读已经存在的方块实体。 */
public final class MagazineMountSeek {

    private MagazineMountSeek() {}

    public static MagazineMountBind nearest(ServerLevel level, BlockPos origin) {
        if (level == null || origin == null) return null;
        long ourShip = 0L;
        try {
            ourShip = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, origin));
        } catch (Throwable ignored) {
        }
        BlockPos best = null;
        int bestD = Integer.MAX_VALUE;
        long bestShip = ourShip;
        int x0 = origin.getX() - 64;
        int y0 = origin.getY() - 24;
        int z0 = origin.getZ() - 64;
        int x1 = origin.getX() + 64;
        int y1 = origin.getY() + 24;
        int z1 = origin.getZ() + 64;
        BlockPos[] hold = new BlockPos[1];
        int[] dist = new int[]{Integer.MAX_VALUE};
        long[] shipHold = new long[]{ourShip};
        long filter = ourShip;
        ExistingBlockEntities.forEachBox(level, x0, y0, z0, x1, y1, z1, be -> {
            if (!isMount(be)) return;
            BlockPos p = be.getBlockPos();
            long mountShip = filter;
            try {
                Object ship = VS2ReflectionHelper.getShipManagingPos(level, p);
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id != 0L) mountShip = id;
            } catch (Throwable ignored) {
            }
            if (filter > 0L && mountShip > 0L && mountShip != filter) return;
            int d = Math.abs(p.getX() - origin.getX())
                    + Math.abs(p.getY() - origin.getY())
                    + Math.abs(p.getZ() - origin.getZ());
            if (d < dist[0]) {
                dist[0] = d;
                hold[0] = p.immutable();
                shipHold[0] = mountShip;
            }
        });
        best = hold[0];
        bestD = dist[0];
        bestShip = shipHold[0];
        if (best == null || bestD == Integer.MAX_VALUE) return null;
        if (bestShip <= 0L) bestShip = 0L;
        return new MagazineMountBind(best, bestShip);
    }

    private static boolean isMount(BlockEntity be) {
        if (be == null) return false;
        try {
            return MagazineCannonFilter.bindable(be);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
