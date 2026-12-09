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

    public static final double DEFAULT_RANGE = AirborneDisplayRange.DEFAULT_METERS;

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
        // Per-point geometry does not enumerate the feed or query the world for a larger scale.
        double base = AirborneDisplayRange.snap(f != null ? f.displayRange : DEFAULT_RANGE, 0.0);
        if (f != null && f.mode == AirborneRadarBlockEntity.AirborneMode.STT) {
            if (f.primaryLockedId != 0) {
                for (var t : f.targets) {
                    if (t.shipId() == f.primaryLockedId) {
                        return AirborneContactStyle.displayRange(base, true, true, t.distance());
                    }
                }
            }
        }
        return base;
    }

    /** Effective server scan window. Its centre may be steered away from the aircraft nose. */
    public static float scanAzCenter(@Nullable SensorFeedCache.AirborneFeed f, float ownHeading) {
        if (f == null) return ownHeading;
        if (f.scan != null && f.scan.interleaved && Float.isFinite(f.scan.userAzWorld)) return f.scan.userAzWorld;
        if (f.scan != null && Float.isFinite(f.scan.volAzWorld)) return f.scan.volAzWorld;
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT && f.primaryLockedId != 0L) {
            Vec3 point = primaryObservation(f);
            if (point != null && f.radarPos != null)
                return (float) Math.toDegrees(Math.atan2(point.z - f.radarPos.z, point.x - f.radarPos.x));
        }
        return Float.isFinite(f.scrScanAngle) ? f.scrScanAngle : ownHeading;
    }

    public static float scanElCenter(@Nullable SensorFeedCache.AirborneFeed f) {
        if (f == null) return 0f;
        if (f.scan != null && f.scan.interleaved && Float.isFinite(f.scan.userElWorld)) return f.scan.userElWorld;
        if (f.scan != null && Float.isFinite(f.scan.volAzWorld) && Float.isFinite(f.scan.volElWorld))
            return f.scan.volElWorld;
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT && f.primaryLockedId != 0L && f.radarPos != null) {
            Vec3 point = primaryObservation(f);
            if (point != null) {
                double dx = point.x - f.radarPos.x, dz = point.z - f.radarPos.z;
                return (float) Math.toDegrees(Math.atan2(point.y - f.radarPos.y, Math.hypot(dx, dz)));
            }
        }
        return f.scrScanEl;
    }

    @Nullable
    private static Vec3 primaryObservation(SensorFeedCache.AirborneFeed f) {
        if (f.targets != null) for (var target : f.targets)
            if (target != null && target.shipId() == f.primaryLockedId) return target.pos();
        return f.targetDistance > 0 ? f.targetPos : null;
    }

    public static int scanAzHalf(@Nullable SensorFeedCache.AirborneFeed f) {
        if (f != null && f.scan != null && f.scan.interleaved)
            return Math.max(5, Math.min(120, Math.round(f.scan.userAzHalf)));
        if (f != null && f.scan != null && Float.isFinite(f.scan.volAzWorld))
            return Math.max(5, Math.min(120, Math.round(f.scan.volAzHalf)));
        if (f != null && f.mode == AirborneRadarBlockEntity.AirborneMode.STT && f.primaryLockedId != 0L) return 15;
        float half = f != null && f.scan != null ? f.scan.userAzHalf : 60f;
        return Math.max(5, Math.min(120, Math.round(half)));
    }

    public static int scanElHalf(@Nullable SensorFeedCache.AirborneFeed f) {
        if (f != null && f.scan != null && f.scan.interleaved)
            return Math.max(5, Math.min(60, Math.round(f.scan.userElHalf)));
        if (f != null && f.scan != null && Float.isFinite(f.scan.volAzWorld))
            return Math.max(5, Math.min(60, Math.round(f.scan.volElHalf)));
        if (f != null && f.mode == AirborneRadarBlockEntity.AirborneMode.STT && f.primaryLockedId != 0L) return 15;
        float half = f != null && f.scan != null ? f.scan.userElHalf : 20f;
        return Math.max(5, Math.min(60, Math.round(half)));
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

    /** Exact painter origin/radius, before the texture is scaled into a GUI or wall assembly. */
    public static int[] ppiOrigin(int canvasSize, boolean aesa) {
        return ppiOrigin(canvasSize,aesa,60f);
    }

    public static int[] ppiOrigin(int canvasSize, SensorFeedCache.AirborneFeed f) {
        return ppiOrigin(canvasSize,isAesa(f),scanAzHalf(f));
    }

    private static int[] ppiOrigin(int canvasSize, boolean aesa,float half) {
        if (aesa) {
            AesaFan fan = aesaFan(canvasSize,half);
            return new int[]{fan.ox(), fan.oy(), fan.fanR()};
        }
        int pad = Math.max(4, canvasSize / 40);
        int scope = canvasSize - pad * 2;
        return new int[]{pad + scope / 2, pad + scope / 2, scope / 2 - 4};
    }

    public static float[] ppiUv(double dx, double dz, float ownHdg, double range, int canvasSize, boolean aesa) {
        return ppiUv(dx,dz,ownHdg,range,ppiOrigin(canvasSize,aesa),canvasSize);
    }

    public static float[] ppiUv(double dx, double dz, float ownHdg, double range, int canvasSize, SensorFeedCache.AirborneFeed f) {
        return ppiUv(dx,dz,ownHdg,range,ppiOrigin(canvasSize,f),canvasSize);
    }

    private static float[] ppiUv(double dx,double dz,float ownHdg,double range,int[] origin,int canvasSize) {
        int[] pixel = new int[2];
        toPixels(dx, dz, ownHdg, origin[2] / Math.max(1.0, range), origin[0], origin[1], pixel);
        return new float[]{pixel[0] / (float) canvasSize, pixel[1] / (float) canvasSize};
    }

    public static boolean inPpiSector(@Nullable SensorFeedCache.AirborneFeed f, double dx, double dz, float ownHdg) {
        // A vertical displacement has no plan-view bearing; its return belongs at the origin.
        if (!isAesa(f) || dx == 0.0 && dz == 0.0) return true;
        float worldAz = (float) Math.toDegrees(Math.atan2(dz, dx));
        return Math.abs(AirborneContactStyle.relativeAz(worldAz, scanAzCenter(f, ownHdg))) <= scanAzHalf(f) + 1f;
    }

    /** Shared by draw and pick: an unpainted retained STT/sector contact is not clickable. */
    public static boolean inPpiView(@Nullable SensorFeedCache.AirborneFeed f, long id,
                                     double dx, double dz, float ownHdg) {
        if (f == null) return false;
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT && f.primaryLockedId != 0L && id != f.primaryLockedId)
            return false;
        return Math.hypot(dx, dz) <= rangeMeters(f) && inPpiSector(f, dx, dz, ownHdg);
    }

    /**
     * AESA 120° 扇形：原点在显示区底边中点，半径吃满标题与底栏之间的高度
     * （原先半径被限制成半宽，扇形只占下半格）。
     */
    public record AesaFan(int ox, int oy, int fanR, int pad, int scope, int top, int foot, float fovHalf) {
        public static final float NOSE = 270f;

        public boolean inFan(int x, int y) {
            double dx = x - ox;
            double dy = y - oy;
            if (Math.hypot(dx, dy) > fanR + 1.5) return false;
            float disp = (float) Math.toDegrees(Math.atan2(dy, dx));
            return Math.abs(PpiFx.wrapDeg(disp - NOSE)) <= fovHalf + 1.5f;
        }
    }

    public static AesaFan aesaFan(int size) {
        return aesaFan(size,60f);
    }

    public static AesaFan aesaFan(int size,float half) {
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int ox = pad + scope / 2;
        int top = pad + Math.max(16, size / 26);
        int foot = Math.max(14, size / 28);
        half=Math.max(5,Math.min(120,half));
        double radians=Math.toRadians(half);
        double widest=Math.sin(Math.min(Math.PI/2,radians));
        double vertical=1-Math.min(0,Math.cos(radians));
        int fanR=Math.max(1,(int)Math.floor(Math.min(scope*.5/widest,(pad+scope-foot-top)/vertical)));
        int oy=top+fanR;
        return new AesaFan(ox, oy, fanR, pad, scope, top, foot,half);
    }

    public static boolean isAesa(@Nullable SensorFeedCache.AirborneFeed f) {
        return f != null && f.aesa;
    }
}
