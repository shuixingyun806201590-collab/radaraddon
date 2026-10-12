package com.yourname.radaraddon.client;

/**
 * 坐标指示器 RTS 小雷达布局常量（渲染 / 点击共用，禁止两处各写一套）。
 */
public final class DesignatorRtsRadarLayout {
    private DesignatorRtsRadarLayout() {}

    public static final int RADAR_X = 16;
    public static final int RADAR_Y = 36;
    public static final int RADAR_SIZE = 176;
    public static final int RADAR_CENTER = RADAR_SIZE / 2;
    public static final float RADAR_RANGE = 500f;

    /**
     * 固定北向上：世界 +X→右，+Z→下（MC 南）。不乘 yaw，避免俯视 yaw 抖动导致跳点。
     */
    public static int[] worldToRadar(double wx, double wz, double camX, double camZ) {
        float dx = (float) (wx - camX);
        float dz = (float) (wz - camZ);
        if (Math.abs(dx) > RADAR_RANGE || Math.abs(dz) > RADAR_RANGE) return null;
        int px = RADAR_X + RADAR_CENTER + (int) ((dx / RADAR_RANGE) * RADAR_CENTER);
        int py = RADAR_Y + RADAR_CENTER + (int) ((dz / RADAR_RANGE) * RADAR_CENTER);
        return new int[]{px, py};
    }

    public static net.minecraft.world.phys.Vec3 radarToWorld(int mx, int my, double camX, double camZ, double worldY) {
        int cx = RADAR_X + RADAR_CENTER;
        int cy = RADAR_Y + RADAR_CENTER;
        float dx = ((mx - cx) / (float) RADAR_CENTER) * RADAR_RANGE;
        float dz = ((my - cy) / (float) RADAR_CENTER) * RADAR_RANGE;
        if (Math.hypot(dx, dz) > RADAR_RANGE) return null;
        return new net.minecraft.world.phys.Vec3(camX + dx, worldY, camZ + dz);
    }
}
