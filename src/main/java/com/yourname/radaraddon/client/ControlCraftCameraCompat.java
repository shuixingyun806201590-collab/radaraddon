package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 控制学摄像头 / 船载坐垫 客户端镜头：
 * <ul>
 *   <li>重连/退档清掉 {@code ClientCameraManager} 静态链接和额外 chunk 缓存</li>
 *   <li>链接摄像头时用方块实体的世界坐标 + {@code getAbsViewForward}
 *       （控制学会在 GUI 阶段把 {@code getMainCamera()} 还原到玩家/第三人称，
 *       且每 tick 强制 {@code THIRD_PERSON_BACK}）</li>
 *   <li>未链接时也把世界渲染镜头拍下来，给坐垫/VS 船载相机：GUI 与 F 锁定
 *       不再读 {@code player.getViewVector}（那是船坞系）</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ControlCraftCameraCompat {

    private static final Method IS_LINKED;
    private static final Method DE_LINK;
    private static final Method LATEST_POS;
    private static final Method GET_LINKED;
    private static final Method CACHE_CLEAR;
    private static final Field LAST_SUCCESS;
    private static Method mCamPos;
    private static Method mAbsFwd;
    private static Method mAbsXf;
    private static boolean beBound;

    /** 约 5 个逻辑 tick，避免卡顿时空窗把 F 锁定打回玩家镜头。 */
    private static final long SNAP_TTL_NS = 250_000_000L;

    private static Vec3 snapPos;
    private static final Vector3f SNAP_LOOK = new Vector3f();
    private static final Vector3f SNAP_UP = new Vector3f();
    private static long snapNs;

    static {
        Method isLinked = null;
        Method deLink = null;
        Method latest = null;
        Method getLinked = null;
        Method clear = null;
        Field last = null;
        try {
            Class<?> mgr = Class.forName("com.verr1.controlcraft.foundation.managers.ClientCameraManager");
            isLinked = mgr.getMethod("isLinked");
            deLink = mgr.getMethod("deLink");
            latest = mgr.getMethod("latestCameraWorldPos");
            try {
                getLinked = mgr.getMethod("getLinkedCamera");
            } catch (Throwable ignored) {
            }
            try {
                last = mgr.getDeclaredField("lastSuccessfulLinkCameraPos");
                last.setAccessible(true);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cache = Class.forName(
                    "com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension");
            clear = cache.getMethod("clear");
        } catch (Throwable ignored) {
        }
        IS_LINKED = isLinked;
        DE_LINK = deLink;
        LATEST_POS = latest;
        GET_LINKED = getLinked;
        CACHE_CLEAR = clear;
        LAST_SUCCESS = last;
    }

    private ControlCraftCameraCompat() {}

    public static boolean present() {
        return IS_LINKED != null;
    }

    public static boolean isLinked() {
        if (IS_LINKED == null) return false;
        try {
            return Boolean.TRUE.equals(IS_LINKED.invoke(null));
        } catch (Throwable t) {
            return false;
        }
    }

    public static void forceClientReset() {
        if (DE_LINK != null) {
            try {
                DE_LINK.invoke(null);
            } catch (Throwable ignored) {
            }
        }
        if (LAST_SUCCESS != null) {
            try {
                LAST_SUCCESS.set(null, null);
            } catch (Throwable ignored) {
            }
        }
        if (CACHE_CLEAR != null) {
            try {
                CACHE_CLEAR.invoke(null);
            } catch (Throwable ignored) {
            }
        }
        snapNs = 0L;
        snapPos = null;
    }

    /**
     * 机载 HUD 投影 / 黄框 / F 锁定用的有效镜头。
     * 优先控制学摄像头世界位姿，其次世界渲染快照，最后才是当前 {@code getMainCamera()}。
     */
    @Nullable
    public static ControlCraftCameraView view() {
        ControlCraftCameraView linked = linkedBeView();
        if (linked != null) return linked;
        if (snapPos == null || snapNs == 0L) return null;
        if (System.nanoTime() - snapNs > SNAP_TTL_NS) return null;
        return new ControlCraftCameraView(snapPos, SNAP_LOOK, SNAP_UP);
    }

    @Nullable
    public static ControlCraftCameraView resolve(Minecraft mc) {
        ControlCraftCameraView v = view();
        if (v != null) return v;
        if (mc == null || mc.gameRenderer == null) return null;
        Camera cam = mc.gameRenderer.getMainCamera();
        if (cam == null) return null;
        Vector3f look = new Vector3f(cam.getLookVector());
        Vector3f up = new Vector3f(cam.getUpVector());
        if (look.lengthSquared() < 1.0e-8f) look.set(0f, 0f, 1f);
        if (up.lengthSquared() < 1.0e-8f) up.set(0f, 1f, 0f);
        return new ControlCraftCameraView(cam.getPosition(), look, up);
    }

    public static Vec3 eyePos(Minecraft mc) {
        ControlCraftCameraView v = resolve(mc);
        if (v != null && v.pos() != null) return v.pos();
        if (mc != null && mc.player != null) return mc.player.getEyePosition(1f);
        return Vec3.ZERO;
    }

    public static Vec3 lookVec(Minecraft mc) {
        ControlCraftCameraView v = resolve(mc);
        if (v != null && v.look() != null) {
            return new Vec3(v.look().x(), v.look().y(), v.look().z());
        }
        if (mc != null && mc.player != null) return mc.player.getViewVector(1f);
        return new Vec3(0, 0, 1);
    }

    @Nullable
    public static Vec3 latestWorldPos() {
        if (LATEST_POS == null) return null;
        try {
            Object v = LATEST_POS.invoke(null);
            return v instanceof Vec3 vec ? vec : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        forceClientReset();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        forceClientReset();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_SKY
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        capture(event.getCamera());
    }

    private static void capture(Camera cam) {
        if (cam == null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gameRenderer != null) cam = mc.gameRenderer.getMainCamera();
        }
        if (cam == null) return;

        ControlCraftCameraView be = linkedBeView();
        if (be != null && be.pos() != null) {
            snapPos = be.pos();
            SNAP_LOOK.set(be.look());
            SNAP_UP.set(be.up());
            snapNs = System.nanoTime();
            return;
        }

        Vec3 p = cam.getPosition();
        if (isLinked()) {
            Vec3 latest = latestWorldPos();
            if (latest != null && latest.distanceToSqr(p) > 1.0) {
                p = latest;
            }
        }
        snapPos = p;
        SNAP_LOOK.set(cam.getLookVector());
        SNAP_UP.set(cam.getUpVector());
        if (SNAP_LOOK.lengthSquared() < 1.0e-8f) {
            SNAP_LOOK.set(0f, 0f, 1f);
        }
        if (SNAP_UP.lengthSquared() < 1.0e-8f) {
            SNAP_UP.set(0f, 1f, 0f);
        }
        snapNs = System.nanoTime();
    }

    @Nullable
    private static ControlCraftCameraView linkedBeView() {
        if (!isLinked() || GET_LINKED == null) return null;
        try {
            Object be = GET_LINKED.invoke(null);
            if (be == null) return null;
            bindBe(be);
            Vec3 pos = jomlToVec3(mCamPos != null ? mCamPos.invoke(be) : null);
            if (pos == null) pos = latestWorldPos();
            Vec3 look = jomlToVec3(mAbsFwd != null ? mAbsFwd.invoke(be) : null);
            if (pos == null || look == null || look.lengthSqr() < 1.0e-8) return null;
            Vector3f lookF = new Vector3f((float) look.x, (float) look.y, (float) look.z);
            if (lookF.lengthSquared() < 1.0e-8f) return null;
            lookF.normalize();
            Vector3f upF = new Vector3f(0f, 1f, 0f);
            if (mAbsXf != null) {
                Object xf = mAbsXf.invoke(be);
                if (xf instanceof Quaterniondc q) {
                    org.joml.Vector3d up = q.transform(new org.joml.Vector3d(0.0, 1.0, 0.0));
                    if (up.lengthSquared() > 1.0e-8) {
                        up.normalize();
                        upF.set((float) up.x, (float) up.y, (float) up.z);
                    }
                }
            }
            if (Math.abs(lookF.dot(upF)) > 0.98f) {
                upF.set(0f, 1f, 0f);
            }
            return new ControlCraftCameraView(pos, lookF, upF);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void bindBe(Object be) {
        if (beBound || be == null) return;
        Class<?> c = be.getClass();
        try {
            mCamPos = c.getMethod("getCameraPosition");
        } catch (Throwable ignored) {
        }
        try {
            mAbsFwd = c.getMethod("getAbsViewForward");
        } catch (Throwable ignored) {
        }
        try {
            mAbsXf = c.getMethod("getAbsViewTransform");
        } catch (Throwable ignored) {
        }
        beBound = true;
    }

    @Nullable
    private static Vec3 jomlToVec3(Object v) {
        if (v == null) return null;
        if (v instanceof Vec3 vec) return vec;
        if (v instanceof Vector3dc c) return new Vec3(c.x(), c.y(), c.z());
        try {
            double x = ((Number) v.getClass().getMethod("x").invoke(v)).doubleValue();
            double y = ((Number) v.getClass().getMethod("y").invoke(v)).doubleValue();
            double z = ((Number) v.getClass().getMethod("z").invoke(v)).doubleValue();
            return new Vec3(x, y, z);
        } catch (Throwable t) {
            return null;
        }
    }
}
