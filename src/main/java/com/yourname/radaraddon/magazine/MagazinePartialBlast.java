package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;

import java.util.List;

/** Magazine pulse profiles; surrounding damage is queued by the unified destruction service. */
public final class MagazinePartialBlast {

    private MagazinePartialBlast() {}

    public static BlockPos centroid(List<BlockPos> members, BlockPos fallback) {
        if (members == null || members.isEmpty()) return fallback;
        long x = 0, y = 0, z = 0;
        for (BlockPos p : members) {
            x += p.getX();
            y += p.getY();
            z += p.getZ();
        }
        int n = members.size();
        return BlockPos.containing(x / (double) n, y / (double) n, z / (double) n);
    }

    public static double radius(int volume, int ammoCount, List<BlockPos> members) {
        double ext = 0.5;
        if (members != null && !members.isEmpty()) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos p : members) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
                maxZ = Math.max(maxZ, p.getZ());
            }
            double dx = maxX - minX + 1;
            double dy = maxY - minY + 1;
            double dz = maxZ - minZ + 1;
            ext = 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        double r = ext
                + MagazineConfig.COOKOFF_PARTIAL_RADIUS_BASE
                + Math.cbrt(Math.max(1, volume)) * MagazineConfig.COOKOFF_PARTIAL_RADIUS_CBRT
                + Math.min(3.0, ammoCount * 0.015);
        return Math.min(MagazineConfig.COOKOFF_PARTIAL_RADIUS_MAX, r);
    }

    public static int centerAdded(int volume, int ammoCount) {
        float added = MagazineConfig.COOKOFF_PARTIAL_ADDED_BASE
                + (float) (Math.cbrt(Math.max(1, volume)) * MagazineConfig.COOKOFF_PARTIAL_ADDED_CBRT)
                + ammoCount * 0.05f;
        return Math.max(4, Math.round(Math.min(MagazineConfig.COOKOFF_PARTIAL_ADDED_MAX, added)));
    }

    public static int pulses(boolean large, boolean tiny) {
        if (large) return 5;
        if (tiny) return 3;
        return 4;
    }

    public static int pulseGapTicks(boolean large, boolean tiny) {
        if (large) return 80;
        if (tiny) return 100;
        return 110;
    }

    /**
     * 从下一 tick 开始排队，保留连响间隔；每拍使用独立事件和 CBC 累伤。
     */
    public static void applyAndSchedule(ServerLevel level, BlockPos origin,
                                        int volume, int ammoCount, List<BlockPos> members,
                                        boolean large, boolean tiny) {
        if (level == null || origin == null) return;
        double radius = radius(volume, ammoCount, members);
        int added = centerAdded(volume, ammoCount);
        int n = pulses(large, tiny);
        int gap = pulseGapTicks(large, tiny);
        com.yourname.radaraddon.destruction.WeaponDestructionService.cookoff(level,origin,added/10.0,radius,n,gap);
        MagazineDiagLog.ok("COOKOFF", "durable partial blast origin="+origin+" pulses="+n+" gap="+gap);
    }

}
