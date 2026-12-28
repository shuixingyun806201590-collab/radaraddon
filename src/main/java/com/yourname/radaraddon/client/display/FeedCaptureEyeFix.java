package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/**
 * 抓帧切假镜头时，若假镜头眼高为 0，{@code Camera.tick} 会把 eyeHeight 半速拉向 0，
 * 切回玩家后就像蹲起。假镜头已改为站立眼高；此处负责快照还原 + 字段扫描读写 + 多帧钉高。
 * <p>
 * 注意：本包运行时 {@code getDeclaredField("eyeHeight")} 会失败（字段名非 Mojmap），
 * 必须用 SRG 名或按 float 字段顺序扫描。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class FeedCaptureEyeFix {

    private static final Logger LOG = LoggerFactory.getLogger("radaraddon/eye");
    private static final float STAND = PeriscopeCameraEntity.LENS_EYE;

    private static int sanitizeFrames;
    private static float snapEye = Float.NaN;
    private static float snapEyeOld = Float.NaN;
    private static boolean hasSnap;
    private static String lastSource = "?";
    private static int captureSeq;
    private static long lastSanitizeLogMs;
    private static long lastFailLogMs;

    /**
     * View mode before a capture. GameRenderer.renderLevel places the camera from it, so in third person every seeker /
     * camera feed was taken from behind its fake lens (user 10-21: pod rack tile showed the aircraft). Captures run in
     * first person and the player's mode comes back afterwards.
     */
    @Nullable private static net.minecraft.client.CameraType savedCameraType;

    @Nullable private static Field fEye;
    @Nullable private static Field fEyeOld;
    private static boolean fieldsResolved;
    private static boolean fieldsOk;

    private FeedCaptureEyeFix() {}

    public static void markDirty() {
        sanitizeFrames = 16;
    }

    public static void beginCapture(Minecraft mc, String source) {
        lastSource = source != null ? source : "?";
        captureSeq++;
        if (mc != null && mc.options != null) {
            if (savedCameraType == null) savedCameraType = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }
        ensureFields();
        float eye = readEye(mc);
        float old = readEyeOld(mc);
        if (eye > 0.2f && old > 0.2f) {
            snapEye = eye;
            snapEyeOld = old;
            hasSnap = true;
        } else if (mc.player != null) {
            float stand = mc.player.getEyeHeight(Pose.STANDING);
            snapEye = stand;
            snapEyeOld = stand;
            hasSnap = true;
        } else {
            hasSnap = false;
        }
        if (LOG.isDebugEnabled()) logTelemetry("BEGIN", mc, eye, old, null);
    }

    public static void forceEyeHeight(Minecraft mc, float eye) {
        forceEyeHeight(mc, eye, eye);
    }

    public static void forceEyeHeight(Minecraft mc, float eye, float eyeOld) {
        if (mc == null || mc.gameRenderer == null) return;
        ensureFields();
        if (!fieldsOk) {
            logFail("forceEye FAILED fieldsOk=false");
            return;
        }
        try {
            Camera cam = mc.gameRenderer.getMainCamera();
            fEye.setFloat(cam, eye);
            fEyeOld.setFloat(cam, eyeOld);
        } catch (Throwable t) {
            logFail("forceEye throw: " + t);
        }
    }

    public static void restoreAfterCapture(Minecraft mc, @Nullable Entity prevCam) {
        if (mc != null && mc.options != null && savedCameraType != null) {
            mc.options.setCameraType(savedCameraType);
            savedCameraType = null;
        }
        Entity back = prevCam != null ? prevCam : (mc != null ? mc.player : null);
        if (mc == null || back == null) return;
        // This is a temporary lens, not a player entity change. The vanilla setter closes the global camera PostChain.
        mc.cameraEntity = back;

        float beforeEye = readEye(mc);
        float beforeOld = readEyeOld(mc);

        float eye;
        float eyeOld;
        if (hasSnap && snapEye > 0.2f) {
            eye = snapEye;
            eyeOld = snapEyeOld > 0.2f ? snapEyeOld : snapEye;
        } else if (back == mc.player) {
            eye = mc.player.getEyeHeight(Pose.STANDING);
            eyeOld = eye;
        } else {
            eye = Math.max(back.getEyeHeight(), STAND);
            eyeOld = eye;
        }
        hasSnap = false;

        forceEyeHeight(mc, eye, eyeOld);

        if (mc.player != null && back == mc.player) {
            mc.player.setShiftKeyDown(false);
            if (mc.player.input != null) {
                mc.player.input.shiftKeyDown = false;
            }
        }

        float afterEye = readEye(mc);
        float afterOld = readEyeOld(mc);
        markDirty();
        if (LOG.isDebugEnabled()) logTelemetry("END", mc, beforeEye, beforeOld,
                String.format("restored=%.3f/%.3f after=%.3f/%.3f fields=%s/%s",
                        eye, eyeOld, afterEye, afterOld,
                        fEye != null ? fEye.getName() : "?",
                        fEyeOld != null ? fEyeOld.getName() : "?"));

        if (fieldsOk && afterEye < 0.5f && back == mc.player && !isPlayerCrouching(mc)) {
            LOG.warn("[radaraddon/eye] DIP RISK after restore eye={}/{} src={} #{}",
                    afterEye, afterOld, lastSource, captureSeq);
            forceEyeHeight(mc, mc.player.getEyeHeight(Pose.STANDING));
        }
    }

    public static void sanitizeIfNeeded(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameRenderer == null) return;
        // The common uncaptured frame needs no feed class initialisation or eye inspection.
        boolean designatorGui = mc.screen instanceof com.yourname.radaraddon.client.screen.CoordinateDesignatorScreen;
        if (!designatorGui && sanitizeFrames <= 0) return;
        if (mc.getCameraEntity() != mc.player) return;
        if (DesignatorFeedCapture.isCapturing()
                || MissileChaseFeedCapture.isCapturing()
                || PeriscopeFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing()
                || RcwsFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.PeekCamClient.isCapturing()) {
            return;
        }

        if (sanitizeFrames > 0) sanitizeFrames--;
        // 只钉抓帧还原窗口 / 指示器 GUI。勿用「低于站立眼高 92%」——潜行 1.01、游泳 0.40、VS 水里会每帧钉回 1.62。
        if (!designatorGui && sanitizeFrames <= 0) return;
        if (!designatorGui && isPlayerCrouching(mc)) return;
        Pose pose = mc.player.getPose();
        if (mc.player.isSwimming() || pose == Pose.SWIMMING || pose == Pose.FALL_FLYING
                || pose == Pose.SPIN_ATTACK) {
            return;
        }

        if (designatorGui) {
            mc.player.setShiftKeyDown(false);
            if (mc.player.input != null) mc.player.input.shiftKeyDown = false;
        }

        float want = designatorGui
                ? mc.player.getEyeHeight(Pose.STANDING)
                : resolveStandingEye(mc.player);
        float cur = readEye(mc);
        float curOld = readEyeOld(mc);
        forceEyeHeight(mc, want, want);
        long now = System.currentTimeMillis();
        if (now - lastSanitizeLogMs > 2000L && (cur < want * 0.5f || curOld < want * 0.5f)) {
            lastSanitizeLogMs = now;
            LOG.info("[radaraddon/eye] SANITIZE pin want={} was={}/{} framesLeft={} src={} #{}",
                    fmt(want), fmt(cur), fmt(curOld), sanitizeFrames, lastSource, captureSeq);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        sanitizeIfNeeded(Minecraft.getInstance());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (sanitizeFrames <= 0) return;
        sanitizeIfNeeded(Minecraft.getInstance());
    }

    private static boolean isPlayerCrouching(Minecraft mc) {
        if (mc.player == null) return false;
        return mc.player.isCrouching() || mc.player.isShiftKeyDown()
                || mc.player.getPose() == Pose.CROUCHING;
    }

    private static float resolveStandingEye(Entity e) {
        if (e == null) return STAND;
        try {
            if (e == Minecraft.getInstance().player) {
                return e.getEyeHeight(Pose.STANDING);
            }
            float eye = e.getEyeHeight();
            return eye > 0.2f ? eye : STAND;
        } catch (Throwable t) {
            return STAND;
        }
    }

    private static float readEye(Minecraft mc) {
        ensureFields();
        if (!fieldsOk || mc == null || mc.gameRenderer == null) {
            return mc != null && mc.player != null ? mc.player.getEyeHeight() : STAND;
        }
        try {
            return fEye.getFloat(mc.gameRenderer.getMainCamera());
        } catch (Throwable t) {
            return STAND;
        }
    }

    private static float readEyeOld(Minecraft mc) {
        ensureFields();
        if (!fieldsOk || mc == null || mc.gameRenderer == null) return readEye(mc);
        try {
            return fEyeOld.getFloat(mc.gameRenderer.getMainCamera());
        } catch (Throwable t) {
            return readEye(mc);
        }
    }

    private static void ensureFields() {
        if (fieldsResolved) return;
        fieldsResolved = true;

        // 运行时常见：SRG 名；开发环境：Mojmap 名
        fEye = findFloatField("eyeHeight", "f_90555_", "field_187329_c");
        fEyeOld = findFloatField("eyeHeightOld", "f_90556_", "field_187330_d");

        StringBuilder dump = new StringBuilder();
        ArrayList<Field> floats = new ArrayList<>();
        try {
            for (Field f : Camera.class.getDeclaredFields()) {
                dump.append(f.getName()).append(':').append(f.getType().getSimpleName()).append(' ');
                if (f.getType() == float.class && !Modifier.isStatic(f.getModifiers())) {
                    floats.add(f);
                }
            }
        } catch (Throwable t) {
            dump.append("ERR:").append(t);
        }
        LOG.info("[radaraddon/eye] Camera fields: {}", dump);

        // vanilla 顺序：xRot, yRot, eyeHeight, eyeHeightOld
        if ((fEye == null || fEyeOld == null) && floats.size() >= 4) {
            fEye = floats.get(2);
            fEyeOld = floats.get(3);
            LOG.info("[radaraddon/eye] using float-index fallback #2/#3 -> {} / {}",
                    fEye.getName(), fEyeOld.getName());
        }

        if (fEye != null) fEye.setAccessible(true);
        if (fEyeOld != null) fEyeOld.setAccessible(true);
        fieldsOk = fEye != null && fEyeOld != null;
        LOG.info("[radaraddon/eye] fieldsOk={} eye={} old={}",
                fieldsOk,
                fEye != null ? fEye.getName() : "null",
                fEyeOld != null ? fEyeOld.getName() : "null");
    }

    @Nullable
    private static Field findFloatField(String... names) {
        for (String n : names) {
            try {
                Field f = Camera.class.getDeclaredField(n);
                if (f.getType() == float.class) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static void logFail(String msg) {
        long now = System.currentTimeMillis();
        if (now - lastFailLogMs < 1000L) return;
        lastFailLogMs = now;
        LOG.warn("[radaraddon/eye] {}", msg);
    }

    private static void logTelemetry(String phase, Minecraft mc, float eye, float old, @Nullable String extra) {
        Entity cam = mc.getCameraEntity();
        String camName = cam != null ? cam.getClass().getSimpleName() : "null";
        float entEye = cam != null ? cam.getEyeHeight() : -1f;
        Pose pose = mc.player != null ? mc.player.getPose() : null;
        boolean shift = mc.player != null && mc.player.isShiftKeyDown();
        boolean crouch = mc.player != null && mc.player.isCrouching();
        boolean inputShift = mc.player != null && mc.player.input != null && mc.player.input.shiftKeyDown;
        LOG.debug("[radaraddon/eye] {} src={} #{} camEye={}/{} camEnt={} entEye={} pose={} shift={} crouch={} inShift={} san={} ok={}{}",
                phase, lastSource, captureSeq,
                fmt(eye), fmt(old), camName, fmt(entEye),
                pose, shift, crouch, inputShift, sanitizeFrames, fieldsOk,
                extra != null ? " " + extra : "");
    }

    private static String fmt(float v) {
        return String.format("%.3f", v);
    }
}
