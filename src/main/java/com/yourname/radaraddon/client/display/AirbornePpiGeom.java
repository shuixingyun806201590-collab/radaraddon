package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 机载 PPI：机头朝上坐标。航向约定与 {@link PpiFx} 相同（0=东/+X，90=南/+Z）。
 */
public final class AirbornePpiGeom {

    public static final double DEFAULT_RANGE = 8000.0;

    private AirbornePpiGeom() {}

    public static float ownHeadingDeg(@Nullable Level level, @Nullable BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (level != null && pos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
                if (fwd != null) return PpiFx.worldDirToPpiHeading(fwd.x, fwd.z);
            }
        }
        if (mc.player != null) return PpiFx.playerYawToPpiHeading(mc.player.getYRot());
        return 270f;
    }

    public static double rangeMeters(@Nullable SensorFeedCache.AirborneFeed f) {
        double base = (f != null && f.displayRange > 1.0) ? f.displayRange : DEFAULT_RANGE;
        if (f != null && f.mode == AirborneRadarBlockEntity.AirborneMode.STT) {
            if (f.primaryLockedId != 0) {
                for (var t : f.targets) {
                    if (t.shipId() == f.primaryLockedId) {
                        return Math.max(500.0, Math.min(base, t.distance() * 2.0));
                    }
                }
            }
            return Math.min(base, 2000.0);
        }
        return base;
    }

    public static void toPixels(double dx, double dz, float ownHdg, double scale, int cx, int cy, int[] out) {
        double rot = Math.toRadians(-(ownHdg + 90.0));
        double cos = Math.cos(rot);
        double sin = Math.sin(rot);
        out[0] = cx + (int) Math.round((dx * cos - dz * sin) * scale);
        out[1] = cy + (int) Math.round((dx * sin + dz * cos) * scale);
    }

    public static float worldToDisplayAngle(float worldHdg, float ownHdg) {
        return PpiFx.wrapDeg(worldHdg - ownHdg - 90f);
    }

    public static float screenDeltaToWorldHeading(double dx, double dy, float ownHdg) {
        float display = (float) Math.toDegrees(Math.atan2(dy, dx));
        return PpiFx.wrapDeg(display + ownHdg + 90f);
    }

    public static float[] toUv(double dx, double dz, float ownHdg, double range) {
        double rot = Math.toRadians(-(ownHdg + 90.0));
        double cos = Math.cos(rot);
        double sin = Math.sin(rot);
        double rx = dx * cos - dz * sin;
        double rz = dx * sin + dz * cos;
        return new float[]{
                (float) (0.5 + rx / (2.0 * range)),
                (float) (0.5 + rz / (2.0 * range))
        };
    }

    /**
     * AESA 120° 扇形：原点在显示区底边中点，半径吃满标题与底栏之间的高度
     * （原先半径被限制成半宽，扇形只占下半格）。
     */
    public record AesaFan(int ox, int oy, int fanR, int pad, int scope, int top, int foot) {
        public static final float NOSE = 270f;
        public static final float FOV_HALF = 60f;

        public boolean inFan(int x, int y) {
            double dx = x - ox;
            double dy = y - oy;
            if (Math.hypot(dx, dy) > fanR + 1.5) return false;
            float disp = (float) Math.toDegrees(Math.atan2(dy, dx));
            return Math.abs(PpiFx.wrapDeg(disp - NOSE)) <= FOV_HALF + 1.5f;
        }
    }

    public static AesaFan aesaFan(int size) {
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int ox = pad + scope / 2;
        int top = pad + Math.max(16, size / 26);
        int foot = Math.max(14, size / 28);
        int oy = pad + scope - foot;
        int fanR = Math.max(36, oy - top);
        return new AesaFan(ox, oy, fanR, pad, scope, top, foot);
    }

    public static boolean isAesa(@Nullable SensorFeedCache.AirborneFeed f) {
        return f != null && f.aesa;
    }
}
