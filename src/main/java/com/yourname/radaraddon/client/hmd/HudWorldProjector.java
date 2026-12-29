package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ControlCraftCameraCompat;
import com.yourname.radaraddon.client.DetachedWorldCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 面罩 / 光电锁定框世界点投影。
 * AFTER_LEVEL 时 pose 经常已弹成 identity，所以在 AFTER_ENTITIES 把
 * <em>这一帧真正画世界的</em> view×proj 拍下来，GUI 绿框才能对上 3D 轮廓。
 * 远距变焦时若只用 ComputeFov 重建透视，和 Oculus / 控制学快照会越偏越远。
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HudWorldProjector {

    private static final Vector4f TMP = new Vector4f();
    private static final Vector3f RIGHT = new Vector3f();
    private static final Vector3f LOOK = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    private static final Matrix4f CAP_VIEW = new Matrix4f();
    private static final Matrix4f CAP_PROJ = new Matrix4f();
    private static Vec3 capCam = Vec3.ZERO;
    private static boolean capValid;
    private static SightRay capturedCenter;
    private static int capGameTime = Integer.MIN_VALUE;
    private static double worldFovDeg = 70.0;
    /** Camera roll set through ViewportEvent (the pod near the zenith/nadir); Camera's own axes do not carry it. */
    private static float viewRollDeg;

    public static void setViewRoll(float deg) {
        viewRollDeg = Float.isFinite(deg) ? deg : 0f;
    }

    /** Picture axes after the camera roll: right' = right cos - up sin, up' = up cos + right sin. */
    private static void applyRoll(Vector3f right, Vector3f up) {
        if (viewRollDeg == 0f) return;
        float c = Mth.cos(viewRollDeg * Mth.DEG_TO_RAD), s = Mth.sin(viewRollDeg * Mth.DEG_TO_RAD);
        float rx = right.x * c - up.x * s, ry = right.y * c - up.y * s, rz = right.z * c - up.z * s;
        float ux = up.x * c + right.x * s, uy = up.y * c + right.y * s, uz = up.z * c + right.z * s;
        right.set(rx, ry, rz);
        up.set(ux, uy, uz);
    }

    private HudWorldProjector() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov()) {
            worldFovDeg = event.getFOV();
        }
    }

    /** 光电 / MITL 在 ComputeFov 里写入实际镜头 FOV（含变焦）。 */
    public static void noteWorldFov(double deg) {
        if (deg > 1.0 && deg < 170.0) worldFovDeg = deg;
    }

    public static double worldFovDeg() {
        return worldFovDeg;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onWorldStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Camera cam = event.getCamera();
        if (cam == null) return;
        CAP_PROJ.set(event.getProjectionMatrix());
        Matrix4f pose = event.getPoseStack().last().pose();
        if (isApproxIdentity(pose)) {
            viewFromCamera(cam, CAP_VIEW);
        } else {
            CAP_VIEW.set(pose);
        }
        capCam = cam.getPosition();
        capturedCenter = null;
        capValid = true;
        if (Minecraft.getInstance().level != null) {
            capGameTime = (int) Minecraft.getInstance().level.getGameTime();
        }
        double vfov = fovFromProj(CAP_PROJ);
        if (vfov > 1.0 && vfov < 170.0) worldFovDeg = vfov;
    }

    private static boolean isApproxIdentity(Matrix4f m) {
        return Math.abs(m.m00() - 1f) < 0.02f
                && Math.abs(m.m11() - 1f) < 0.02f
                && Math.abs(m.m22() - 1f) < 0.02f
                && Math.abs(m.m30()) < 0.05f
                && Math.abs(m.m31()) < 0.05f
                && Math.abs(m.m32()) < 0.05f;
    }

    private static double fovFromProj(Matrix4f p) {
        float m11 = p.m11();
        if (Math.abs(m11) < 1.0e-4f) return 0;
        return Math.toDegrees(2.0 * Math.atan(1.0 / m11));
    }

    /** 相机在原点：x=右 y=上 z=朝后（OpenGL）。 */
    private static void viewFromCamera(Camera cam, Matrix4f dest) {
        Vector3f look = cam.getLookVector();
        Vector3f up = new Vector3f(cam.getUpVector());
        Vector3f left = cam.getLeftVector();
        Vector3f right = new Vector3f(-left.x(), -left.y(), -left.z());
        applyRoll(right, up);
        dest.identity();
        dest.m00(right.x());
        dest.m10(right.y());
        dest.m20(right.z());
        dest.m30(0f);
        dest.m01(up.x());
        dest.m11(up.y());
        dest.m21(up.z());
        dest.m31(0f);
        dest.m02(-look.x());
        dest.m12(-look.y());
        dest.m22(-look.z());
        dest.m32(0f);
        dest.m03(0f);
        dest.m13(0f);
        dest.m23(0f);
        dest.m33(1f);
    }

    public record SightRay(Vec3 origin, Vec3 direction) {}

    /** Inverse of projectCaptured, at the intersection of the optical reticle axes. */
    public static SightRay centerRay(Minecraft mc) {
        var camera=mc.gameRenderer.getMainCamera();
        if (captureFresh(mc) && capCam.distanceToSqr(camera.getPosition())<1e-8) {
            if (capturedCenter==null) capturedCenter=unprojectCenter(CAP_PROJ,CAP_VIEW,capCam);
            if (capturedCenter!=null) return capturedCenter;
        }
        var look=camera.getLookVector();
        return new SightRay(camera.getPosition(),new Vec3(look.x,look.y,look.z).normalize());
    }

    static SightRay unprojectCenter(Matrix4f projection,Matrix4f view,Vec3 camera) {
        var inv=new Matrix4f(projection).mul(view).invert();
        var a=inv.transformProject(new Vector3f(0,0,-1));
        var b=inv.transformProject(new Vector3f(0,0,0));
        var axis=new Vec3(b.x-a.x,b.y-a.y,b.z-a.z);
        if (!(axis.lengthSqr()>1e-12 && Double.isFinite(axis.lengthSqr()))) return null;
        // Recede from the near plane to the optical centre, including view translation.
        var eye=new Matrix4f(view).invert().transformPosition(new Vector3f());
        var origin=camera.add(eye.x,eye.y,eye.z);
        return Double.isFinite(origin.lengthSqr()) ? new SightRay(origin,axis.normalize()) : null;
    }

    private static boolean captureFresh(Minecraft mc) {
        if (!capValid) return false;
        if (mc.level == null) return false;
        int gt = (int) mc.level.getGameTime();
        return Math.abs(gt - capGameTime) <= 1;
    }

    /**
     * 画面内投影。身后/出画返回 null，不把点吸到屏幕边缘（避免远距绿框错位）。
     */
    private static void fillCameraAxes(Minecraft mc) {
        if (DetachedWorldCamera.skipVsShipMountedCamera()) {
            Camera cam = mc.gameRenderer.getMainCamera();
            LOOK.set(cam.getLookVector());
            UP.set(cam.getUpVector());
            return;
        }
        var v = ControlCraftCameraCompat.resolve(mc);
        if (v != null && v.look() != null) {
            LOOK.set(v.look());
            if (v.up() != null) UP.set(v.up());
            else UP.set(0f, 1f, 0f);
            return;
        }
        Camera cam = mc.gameRenderer.getMainCamera();
        LOOK.set(cam.getLookVector());
        UP.set(cam.getUpVector());
    }

    private static Vec3 cameraPos(Minecraft mc) {
        if (DetachedWorldCamera.skipVsShipMountedCamera()) {
            return mc.gameRenderer.getMainCamera().getPosition();
        }
        return ControlCraftCameraCompat.eyePos(mc);
    }

    @Nullable
    public static int[] projectOnScreen(Minecraft mc, Vec3 world, int sw, int sh) {
        if (mc == null || world == null || mc.gameRenderer == null || sw < 8 || sh < 8) return null;
        if (captureFresh(mc)) {
            int[] cap = projectCaptured(world, sw, sh);
            if (cap != null) return cap;
        }
        return projectRebuilt(mc, world, sw, sh, false);
    }

    @Nullable
    private static int[] projectCaptured(Vec3 world, int sw, int sh) {
        TMP.set(
                (float) (world.x - capCam.x),
                (float) (world.y - capCam.y),
                (float) (world.z - capCam.z),
                1f);
        TMP.mul(CAP_VIEW);
        TMP.mul(CAP_PROJ);
        if (Math.abs(TMP.w) < 1.0e-4f) return null;
        float ndcX = TMP.x / TMP.w;
        float ndcY = TMP.y / TMP.w;
        if (TMP.w < 0f) return null;
        if (Math.abs(ndcX) > 1.15f || Math.abs(ndcY) > 1.15f) return null;
        int x = (int) Math.round((ndcX * 0.5 + 0.5) * sw);
        int y = (int) Math.round((1.0 - (ndcY * 0.5 + 0.5)) * sh);
        return new int[]{x, y};
    }

    @Nullable
    private static int[] projectRebuilt(Minecraft mc, Vec3 world, int sw, int sh, boolean edgeOk) {
        Vec3 cp = cameraPos(mc);
        double dx = world.x - cp.x;
        double dy = world.y - cp.y;
        double dz = world.z - cp.z;
        fillCameraAxes(mc);
        Camera cam = mc.gameRenderer.getMainCamera();
        Vector3f left = cam.getLeftVector();
        if (DetachedWorldCamera.skipVsShipMountedCamera() && left.lengthSquared() > 1.0e-8f) {
            RIGHT.set(-left.x, -left.y, -left.z);
        } else {
            LOOK.cross(UP, RIGHT);
        }
        if (RIGHT.lengthSquared() < 1.0e-8f) {
            RIGHT.set(1f, 0f, 0f);
        } else {
            RIGHT.normalize();
        }
        applyRoll(RIGHT, UP);
        double rx = dx * RIGHT.x + dy * RIGHT.y + dz * RIGHT.z;
        double ry = dx * UP.x + dy * UP.y + dz * UP.z;
        double fwd = dx * LOOK.x + dy * LOOK.y + dz * LOOK.z;
        if (!edgeOk && fwd < 0.08) return null;

        Matrix4f proj = new Matrix4f(mc.gameRenderer.getProjectionMatrix(worldFovDeg));
        TMP.set((float) rx, (float) ry, (float) (-fwd), 1f);
        TMP.mul(proj);
        if (Math.abs(TMP.w) < 1.0e-4f) {
            return edgeOk ? edge(sw / 2, sh / 2, sw, sh, (float) rx, (float) (-ry)) : null;
        }
        float ndcX = TMP.x / TMP.w;
        float ndcY = TMP.y / TMP.w;
        if (!edgeOk) {
            if (fwd < 0.08 || Math.abs(ndcX) > 1.15f || Math.abs(ndcY) > 1.15f) return null;
            int x = (int) Math.round((ndcX * 0.5 + 0.5) * sw);
            int y = (int) Math.round((1.0 - (ndcY * 0.5 + 0.5)) * sh);
            return new int[]{x, y};
        }
        if (fwd > 0.05) {
            double sx = (ndcX * 0.5 + 0.5) * sw;
            double sy = (1.0 - (ndcY * 0.5 + 0.5)) * sh;
            boolean on = Math.abs(ndcX) <= 1.02 && Math.abs(ndcY) <= 1.02
                    && sx >= -16 && sx <= sw + 16 && sy >= -16 && sy <= sh + 16;
            if (on) {
                int x = Mth.clamp((int) Math.round(sx), -64, sw + 64);
                int y = Mth.clamp((int) Math.round(sy), -64, sh + 64);
                return new int[]{x, y, 1};
            }
        }
        return edge(sw / 2, sh / 2, sw, sh, (float) rx, (float) (-ry));
    }

    public static int[] project(Minecraft mc, Vec3 world, int cx, int cy, int sw, int sh) {
        if (mc == null || world == null || mc.gameRenderer == null || sw < 8 || sh < 8) {
            return edge(cx, cy, sw, sh, 0f, 1f);
        }
        if (captureFresh(mc)) {
            int[] cap = projectCaptured(world, sw, sh);
            if (cap != null) return new int[]{cap[0], cap[1], 1};
        }
        int[] rebuilt = projectRebuilt(mc, world, sw, sh, true);
        if (rebuilt != null && rebuilt.length >= 3) return rebuilt;
        if (rebuilt != null) return new int[]{rebuilt[0], rebuilt[1], 1};
        return edge(cx, cy, sw, sh, 0f, 1f);
    }

    private static int[] edge(int cx, int cy, int sw, int sh, float ax, float ay) {
        float mag = Math.max(Math.abs(ax), Math.abs(ay));
        if (mag < 1e-4f) {
            ax = 0f;
            ay = 1f;
            mag = 1f;
        }
        ax /= mag;
        ay /= mag;
        int x = Mth.clamp((int) (cx + ax * (cx - 12)), 12, sw - 12);
        int y = Mth.clamp((int) (cy + ay * (cy - 12)), 12, sh - 12);
        return new int[]{x, y, 0};
    }
}
