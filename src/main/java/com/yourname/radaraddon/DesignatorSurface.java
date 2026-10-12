package com.yourname.radaraddon;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 垂发指示器手动装定：目标默认取地形/海面表层高度（与 RTS 的 F 锁定一致）。
 */
public final class DesignatorSurface {

    private DesignatorSurface() {}

    /**
     * 世界柱上的表层 Y：陆地取固体顶面，水面取海平面。
     */
    public static double surfaceY(Level level, double x, double z) {
        int sea = RadarSeaMask.seaLevelAt(level, x, z);
        if (level == null) return sea;
        int gx = Mth.floor(x);
        int gz = Mth.floor(z);
        try {
            if (!level.hasChunk(gx >> 4, gz >> 4)) return sea;
            int solid = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
            // 海柱/水下地形：瞄准海面；陆地：瞄准地表
            if (solid <= sea) return sea;
            return solid;
        } catch (Throwable t) {
            return sea;
        }
    }
}
