package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.client.PeriscopeFeedPoseCache;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 墙屏潜望实景 — 每潜望镜独立 GPU feed，互不抢帧。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class PeriscopeFeedCapture {

    private static final boolean HAS_SHADER = ModList.get().isLoaded("iris")
            || ModList.get().isLoaded("oculus");
    private static final boolean HARD_PIPE = HAS_SHADER;

    public static int FEED_W = HARD_PIPE ? 640 : 720;
    public static int FEED_H = HARD_PIPE ? 360 : 405;

    private static final long MIRROR_INTERVAL_MS = 100;
    private static final long BASE_INTERVAL_MS = HARD_PIPE ? 700 : 500;
    private static final long IDLE_INTERVAL_MS = HARD_PIPE ? 1600 : 1200;
    private static final long MAX_INTERVAL_MS = 2800;
    private static final long SLOW_MS = HARD_PIPE ? 70 : 45;
    private static final long FAIL_MS = HARD_PIPE ? 140 : 90;
    private static final long ERROR_COOLDOWN_MS = 8000;
    private static final int MAX_SLOTS = 4;

    private static final LinkedHashMap<Long, Slot> SLOTS = new LinkedHashMap<>(8, 0.75f, true);

    private static boolean capturing;
    private static boolean midWorldRender;
    private static boolean pendingLiveMirror;
    @Nullable private static BlockPos pendingLivePeri;
    private static boolean pendingWetCapture;
    @Nullable private static BlockPos pendingWetPeri;
    private static float pendingWetPartial;
    private static boolean applyCaptureRoll;
    private static float captureRollDeg;
    @Nullable private static Slot captureCtx;
    @Nullable private static PeriscopeCameraEntity camEntity;
    /** 水下抓帧前备份主画面，抓完还原，避免闪潜望/黑屏 */
    @Nullable private static TextureTarget mainBackup;

    private PeriscopeFeedCapture() {}

    public static boolean isCapturing() {
        return capturing;
    }

    public static boolean isCaptureTipInWater() {
        return captureCtx != null && captureCtx.tipInWater;
    }

    public static boolean isCaptureTipInWater(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s != null && s.tipInWater;
    }

    public static void request(@Nullable BlockPos periPos) {
        if (periPos == null) return;
        Slot s = slot(periPos);
        s.wantUntilMs = System.currentTimeMillis() + 900;
    }

    public static boolean hasFrame() {
        for (Slot s : SLOTS.values()) {
            if (s.hasFrame && colorId(s) > 0) return true;
        }
        return false;
    }

    public static boolean hasGpuFeed() {
        return hasFrame();
    }

    public static boolean hasGpuFeed(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s != null && s.hasFrame && colorId(s) > 0;
    }

    public static boolean isFboDisabled() {
        return false;
    }

    public static boolean hasShaderMod() {
        return HAS_SHADER;
    }

    public static boolean isMirroringPeri() {
        for (Slot s : SLOTS.values()) {
            if (s.mirroring && s.hasFrame) return true;
        }
        return false;
    }

    public static boolean isMirroringPeri(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s != null && s.mirroring && s.hasFrame;
    }

    public static long frameId() {
        long max = 0;
        for (Slot s : SLOTS.values()) max = Math.max(max, s.frameId);
        return max;
    }

    public static long frameId(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s == null ? 0 : s.frameId;
    }

    public static int colorTextureId() {
        Slot s = newestWanted();
        return s == null ? 0 : colorId(s);
    }

    public static int colorTextureId(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s == null ? 0 : colorId(s);
    }

    @Nullable
    public static ResourceLocation textureLocationOrNull() {
        Slot s = newestWanted();
        return s == null ? null : textureLoc(s);
    }

    @Nullable
    public static ResourceLocation textureLocationOrNull(@Nullable BlockPos peri) {
        Slot s = get(peri);
        return s == null ? null : textureLoc(s);
    }

    public static String statusLabel() {
        return statusLabel(newestWanted(), null);
    }

    public static String statusLabel(@Nullable BlockPos peri, @Nullable BlockPos display) {
        return statusLabel(get(peri), display);
    }

    private static String statusLabel(@Nullable Slot s, @Nullable BlockPos display) {
        if (OptClientSettings.frozen(display) && s != null && s.hasFrame) return "OPT HOLD";
        long now = System.currentTimeMillis();
        if (s != null && now < s.pauseUntilMs) return "OPT WAIT";
        if (s != null && s.mirroring && s.hasFrame) return "OP LIVE";
        if (s != null && s.hasFrame) return "REMOTE";
        return "OPT WAIT";
    }

    public static String statusDetail() {
        return statusDetail(newestWanted(), null);
    }

    public static String statusDetail(@Nullable BlockPos peri, @Nullable BlockPos display) {
        return statusDetail(get(peri), display);
    }

    private static String statusDetail(@Nullable Slot s, @Nullable BlockPos display) {
        if (OptClientSettings.frozen(display)) return "frozen";
        long now = System.currentTimeMillis();
        if (s != null && now < s.pauseUntilMs) {
            return "paused " + ((s.pauseUntilMs - now + 999) / 1000) + "s";
        }
        if (s != null && s.hasFrame) {
            if (s.mirroring) return "follow " + FEED_W + "x" + FEED_H;
            if (s.captureIntervalMs >= 1200) return "remote " + s.captureIntervalMs + "ms";
            return "remote " + FEED_W + "x" + FEED_H;
        }
        return "acquiring…";
    }

    @Deprecated
    public static void blitToCanvas(PixelCanvas c, int x0, int y0, int w, int h) {}

    @Nullable
    private static Slot get(@Nullable BlockPos peri) {
        if (peri == null) return null;
        return SLOTS.get(peri.asLong());
    }

    private static Slot slot(BlockPos peri) {
        long k = peri.asLong();
        Slot s = SLOTS.get(k);
        if (s != null) return s;
        evictIfNeeded();
        s = new Slot(peri, BASE_INTERVAL_MS);
        SLOTS.put(k, s);
        return s;
    }

    /** 退档/换服时释放所有潜望 GPU 纹理和 FBO，避免下一世界复用旧画面。 */
    public static void clearAllForDisconnect() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(PeriscopeFeedCapture::clearAllForDisconnect);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        for (Slot s : SLOTS.values()) {
            if (s.textureRegistered && mc.getTextureManager() != null) {
                mc.getTextureManager().release(PeriscopeFeedGpuTexture.locationFor(s.peri));
            }
            if (s.target != null) {
                s.target.destroyBuffers();
                s.target = null;
            }
        }
        SLOTS.clear();
        if (mainBackup != null) {
            mainBackup.destroyBuffers();
            mainBackup = null;
        }
        if (camEntity != null && mc.getCameraEntity() == camEntity && mc.player != null) {
            mc.cameraEntity = mc.player;
        }
        capturing = false;
        midWorldRender = false;
        pendingLiveMirror = false;
        pendingLivePeri = null;
        pendingWetCapture = false;
        pendingWetPeri = null;
        pendingWetPartial = 0f;
        applyCaptureRoll = false;
        captureRollDeg = 0f;
        captureCtx = null;
        camEntity = null;
    }

    @Nullable
    private static Slot newestWanted() {
        long now = System.currentTimeMillis();
        Slot best = null;
        for (Slot s : SLOTS.values()) {
            if (now <= s.wantUntilMs) best = s;
        }
        if (best != null) return best;
        for (Slot s : SLOTS.values()) {
            if (s.hasFrame) return s;
        }
        return null;
    }

    private static int colorId(Slot s) {
        return s.target != null ? s.target.getColorTextureId() : 0;
    }

    @Nullable
    private static ResourceLocation textureLoc(Slot s) {
        if (!s.hasFrame || colorId(s) <= 0) return null;
        ensureTextureRegistered(s);
        return PeriscopeFeedGpuTexture.locationFor(s.peri);
    }

    private static void ensureTextureRegistered(Slot s) {
        if (s.textureRegistered) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getTextureManager() == null) return;
        ResourceLocation loc = PeriscopeFeedGpuTexture.locationFor(s.peri);
        mc.getTextureManager().register(loc, new PeriscopeFeedGpuTexture(s.peri));
        s.textureRegistered = true;
    }

    private static void ensureFeed(Slot s, Minecraft mc) {
        int wantW = OptClientSettings.feedW(HARD_PIPE);
        int wantH = OptClientSettings.feedH(HARD_PIPE);
        int crewTier = com.yourname.radaraddon.crew.client.CrewPanel.feedTier(s.peri);
        if (crewTier >= 0) {
            wantW = Math.min(wantW, crewTier==0 ? 256 : crewTier==1 ? 384 : 576);
            wantH = wantW * 9 / 16;
        }
        FEED_W = wantW;
        FEED_H = wantH;
        if (s.target != null && s.target.width == FEED_W && s.target.height == FEED_H) return;
        if (s.target != null) {
            s.target.destroyBuffers();
            s.target = null;
            s.hasFrame = false;
        }
        s.target = new TextureTarget(FEED_W, FEED_H, true, Minecraft.ON_OSX);
        s.target.setClearColor(0.02f, 0.05f, 0.08f, 1f);
        s.target.setFilterMode(GL11.GL_LINEAR);
        FeedCaptureGlState.afterAuxTargetTouch(mc);
        ensureTextureRegistered(s);
    }

    private static void evictIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        while (SLOTS.size() >= MAX_SLOTS) {
            Iterator<Map.Entry<Long, Slot>> it = SLOTS.entrySet().iterator();
            if (!it.hasNext()) break;
            Slot old = it.next().getValue();
            if (old.textureRegistered && mc.getTextureManager() != null) {
                mc.getTextureManager().release(PeriscopeFeedGpuTexture.locationFor(old.peri));
            }
            if (old.target != null) {
                old.target.destroyBuffers();
                old.target = null;
            }
            it.remove();
        }
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            midWorldRender = true;
        }
    }

    public static void finishWorldFrame() {
        midWorldRender = false;
        if (pendingLiveMirror && pendingLivePeri != null) {
            pendingLiveMirror = false;
            BlockPos peri = pendingLivePeri;
            pendingLivePeri = null;
            try (com.yourname.radaraddon.client.WorldRenderState ignored =
                         new com.yourname.radaraddon.client.WorldRenderState(false)) {
                tryMirrorLiveFrame(slot(peri));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (applyCaptureRoll) event.setRoll(captureRollDeg);

        // VS2 坐垫会按玩家载具重写 Camera.setPosition；抓帧/操作潜望时用 tip 覆盖
        boolean needTip = capturing
                || (PeriscopeClientController.isActive
                && !PeriscopeClientController.isExiting()
                && !PeriscopeClientController.isEntering()
                && Minecraft.getInstance().player != null
                && Minecraft.getInstance().player.isPassenger());
        if (!needTip) return;

        BlockPos peri = capturing && captureCtx != null
                ? captureCtx.peri
                : PeriscopeClientController.activePeriscopePos;
        if (peri == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PeriscopeViewPose pose = com.yourname.radaraddon.crew.client.CrewPanel.feedTier(peri)>=0
                ? com.yourname.radaraddon.crew.client.CrewPanel.view(peri) : PeriscopePoseHelper.resolve(mc.level, peri);
        if (pose == null) return;

        event.setYaw(pose.yaw);
        event.setPitch(pose.pitch);
        trySetPositionVS(event.getCamera(), pose.tip);
        if (capturing) forceCameraEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, net.minecraft.world.phys.Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            // VS2 IVSCamera.setPositionVS — 绕过挂载船镜头 mixin
            Method m = camera.getClass().getMethod("setPositionVS", net.minecraft.world.phys.Vec3.class);
            m.invoke(camera, tip);
            return;
        } catch (Throwable ignored) {}
        try {
            Method m = camera.getClass().getMethod("setPositionVS",
                    double.class, double.class, double.class);
            m.invoke(camera, tip.x, tip.y, tip.z);
            return;
        } catch (Throwable ignored) {}
        try {
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
        } catch (Throwable ignored) {}
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            flushWetCapture(event.renderTickTime);
            return;
        }
        if (event.phase != TickEvent.Phase.START) return;
        // 帧头清粘滞：嵌套 renderLevel 若未收到 AFTER_LEVEL，会永久挡住抓帧
        midWorldRender = false;
        if (capturing) return;
        if (DesignatorFeedCapture.isCapturing()) return;
        if (FcrBarrelFeedCapture.isCapturing()) return;
        if (WingmanEoFeedCapture.isCapturing()) return;

        long now = System.currentTimeMillis();
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null) return;
        if (mc.screen != null) return;

        for (Slot s : SLOTS.values()) {
            if (now > s.wantUntilMs) {
                s.tipInWater = false;
                continue;
            }
            if (now < s.pauseUntilMs) continue;
            tickSlot(mc, s, now, event.renderTickTime);
        }
    }

    private static void tickSlot(Minecraft mc, Slot s, long now, float partial) {
        boolean opLive = (PeriscopeClientController.isActive
                && s.peri.equals(PeriscopeClientController.activePeriscopePos)
                && !PeriscopeClientController.isExiting()
                && !PeriscopeClientController.isEntering())
                || (com.yourname.radaraddon.client.LaserPodClientController.isActive()
                && s.peri.equals(com.yourname.radaraddon.client.LaserPodClientController.getActivePos()));

        boolean watchingHot = now + 200 < s.wantUntilMs;
        long interval = opLive ? MIRROR_INTERVAL_MS
                : (watchingHot ? s.captureIntervalMs : Math.max(s.captureIntervalMs, IDLE_INTERVAL_MS));
        int crewTier = com.yourname.radaraddon.crew.client.CrewPanel.feedTier(s.peri);
        if (crewTier >= 0) interval = Math.max(crewTier==0 ? 460 : crewTier==1 ? 240 : 125, s.captureIntervalMs-BASE_INTERVAL_MS);
        if (now - s.lastCaptureMs < interval) return;

        if (opLive && (mc.player == null || !mc.player.isPassenger()
                || com.yourname.radaraddon.client.LaserPodClientController.isActive())) {
            ensureFeed(s, mc);
            pendingLiveMirror = true;
            pendingLivePeri = s.peri;
            s.mirroring = true;
            s.lastCaptureMs = now;
            s.captureIntervalMs = MIRROR_INTERVAL_MS;
            return;
        }

        // 坐骑时不镜像主画面（VS2 会把主镜头绑到坐垫眼位），改走尖端离线抓帧。
        // 水下 / 坐骑（潜艇舱内）：必须延到 RenderTick END + 主 RT 备份还原。
        // 旧逻辑排除 isPassenger → 水下坐骑走无备份抓帧 → 玩家镜头抽搐。
        boolean playerWet = mc.player.isUnderWater()
                || mc.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
        boolean needMainBackup = playerWet || mc.player.isPassenger();
        if (needMainBackup) {
            pendingWetCapture = true;
            pendingWetPeri = s.peri;
            pendingWetPartial = partial;
            s.lastCaptureMs = now;
            s.mirroring = false;
            // 略降频率，减少主画面打扰
            if (crewTier < 0) s.captureIntervalMs = Math.max(s.captureIntervalMs, BASE_INTERVAL_MS + 250);
            return;
        }

        runOfflineCapture(mc, s, partial, now, false);
    }

    private static void flushWetCapture(float partialTick) {
        if (!pendingWetCapture || pendingWetPeri == null) return;
        if (capturing) return;
        midWorldRender = false;
        pendingWetCapture = false;
        BlockPos peri = pendingWetPeri;
        pendingWetPeri = null;
        Minecraft mc = Minecraft.getInstance();
        Slot s = get(peri);
        if (mc.level == null || mc.player == null || mc.gameRenderer == null
                || OptClientSettings.quality() == OptClientSettings.Quality.OFF) {
            if (s != null) s.lastCaptureMs = 0;
            return;
        }
        if (s == null) s = slot(peri);
        runOfflineCapture(mc, s, partialTick > 0 ? partialTick : pendingWetPartial,
                System.currentTimeMillis(), true);
    }

    private static void runOfflineCapture(Minecraft mc, Slot s, float partialTick, long now, boolean wetSafe) {
        if (!com.yourname.radaraddon.client.eo.EoSubviewBudget.claim("periscope:"+s.peri.asLong(),1)) return;
        try { runBudgetedCapture(mc,s,partialTick,now,wetSafe); }
        finally { com.yourname.radaraddon.client.eo.EoSubviewBudget.finish(); }
    }
    private static void runBudgetedCapture(Minecraft mc, Slot s, float partialTick, long now, boolean wetSafe) {
        float prevFov = PeriscopeClientController.wallCaptureFovMul;
        captureCtx = s;
        try {
            capturing = true;
            s.mirroring = false;
            ensureFeed(s, mc);
            PeriscopeFeedPoseCache cache = PeriscopeClientController.getFeedPoseCache(s.peri);
            if (cache != null && cache.fovMul > 0.05f && cache.fovMul <= 1.05f) {
                PeriscopeClientController.wallCaptureFovMul = cache.fovMul;
            }
            long t0 = System.nanoTime();
            boolean ok = captureOnceGpu(mc, s, partialTick, wetSafe);
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            s.lastCaptureMs = now;
            adaptInterval(s, ms, ok);
            if (ok) {
                s.errorStrikes = 0;
                s.hasFrame = true;
                s.frameId++;
            }
        } catch (Throwable t) {
            s.errorStrikes++;
            s.lastCaptureMs = now;
            s.captureIntervalMs = Math.min(MAX_INTERVAL_MS, s.captureIntervalMs + 400);
            System.err.println("[radaraddon] peri gpu capture: " + t.getClass().getSimpleName()
                    + ": " + t.getMessage());
            if (s.errorStrikes >= 3) {
                s.pauseUntilMs = now + ERROR_COOLDOWN_MS;
                s.errorStrikes = 0;
            }
        } finally {
            applyCaptureRoll = false;
            captureRollDeg = 0f;
            PeriscopeClientController.wallCaptureFovMul = prevFov;
            capturing = false;
            captureCtx = null;
            midWorldRender = false;
            restoreMain(mc);
        }
    }

    private static void tryMirrorLiveFrame(Slot s) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null) return;
        try {
            ensureFeed(s, mc);
            blitFullToFeed(s, main);
            s.hasFrame = true;
            s.frameId++;
            s.errorStrikes = 0;
            s.mirroring = true;
        } catch (Throwable t) {
            System.err.println("[radaraddon] peri gpu mirror: " + t.getClass().getSimpleName()
                    + ": " + t.getMessage());
        } finally {
            restoreMain(mc);
        }
    }

    /**
     * @param wetSafe 玩家在水中：主 RT 抓帧前备份画面，抓完还原（直写 feed 水下易黑）
     */
    private static boolean captureOnceGpu(Minecraft mc, Slot s, float partialTick, boolean wetSafe) {
        String probeFeed = wetSafe ? "periscope_main" : HAS_SHADER ? "periscope_direct" : "periscope_plain";
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) {
            NestedLevelProbe.skipped(probeFeed);
            return false;
        }
        PeriscopeViewPose pose = com.yourname.radaraddon.crew.client.CrewPanel.feedTier(s.peri)>=0
                ? com.yourname.radaraddon.crew.client.CrewPanel.view(s.peri) : PeriscopePoseHelper.resolve(mc.level, s.peri);
        if (pose == null) {
            NestedLevelProbe.skipped(probeFeed);
            return false;
        }

        BlockPos tipBlock = BlockPos.containing(pose.tip);
        BlockPos tipAbove = BlockPos.containing(pose.tip.x, pose.tip.y + 0.12, pose.tip.z);
        if (!mc.level.hasChunkAt(tipBlock) || !mc.level.hasChunkAt(tipAbove)) {
            NestedLevelProbe.skipped(probeFeed);
            return false;
        }
        s.tipInWater = mc.level.getFluidState(tipBlock).is(net.minecraft.tags.FluidTags.WATER)
                || mc.level.getFluidState(tipAbove).is(net.minecraft.tags.FluidTags.WATER);
        if (s.tipInWater != s.lastTipWater) {
            s.lastTipWater = s.tipInWater;
            PeriscopeClientController.pulseWaterTransition();
        }

        ensureCam(mc);
        ensureFeed(s, mc);
        Entity prevCam = mc.getCameraEntity();
        boolean prevHideGui = mc.options.hideGui;
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null || s.target == null) {
            NestedLevelProbe.skipped(probeFeed);
            return false;
        }
        long probeStart = NestedLevelProbe.begin();
        boolean probeDelivered = false;

        int fullW = main.width;
        int fullH = main.height;
        applyCaptureRoll = false;
        captureRollDeg = 0f;

        FeedCaptureEyeFix.beginCapture(mc, "peri");
        camEntity.snapTo(pose.tip, pose.yaw, pose.pitch);
        mc.cameraEntity = camEntity;
        mc.options.hideGui = true;
        forceCameraEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
        // 坐骑/椅子第一人称常把镜头卡在头模里；抓帧时强制隐藏本地玩家并钉死 Camera 位姿
        boolean prevInvisible = false;
        boolean hidPlayer = false;
        if (mc.player != null) {
            prevInvisible = mc.player.isInvisible();
            mc.player.setInvisible(true);
            hidPlayer = true;
        }
        forceCameraPose(mc, pose.tip, pose.yaw, pose.pitch);

        boolean savedMain = false;
        try {
            if (wetSafe) {
                // 水下：主缓冲抓（光影兼容）+ 备份还原玩家画面
                savedMain = backupMain(main);
                main.bindWrite(true);
                RenderSystem.viewport(0, 0, fullW, fullH);
                RenderSystem.clearColor(0.35f, 0.55f, 0.75f, 1f);
                RenderSystem.clear(16640, Minecraft.ON_OSX);
                forceCameraPose(mc, pose.tip, pose.yaw, pose.pitch);
                mc.gameRenderer.renderLevel(partialTick, System.nanoTime(), new PoseStack());
                blitFullToFeed(s, mc.getMainRenderTarget() != null ? mc.getMainRenderTarget() : main);
                probeDelivered = true;
            } else if (HAS_SHADER) {
                // 尽量直写 feed，避免污染玩家已画好的主画面
                s.target.bindWrite(true);
                RenderSystem.viewport(0, 0, FEED_W, FEED_H);
                RenderSystem.clearColor(0.35f, 0.55f, 0.75f, 1f);
                RenderSystem.clear(16640, Minecraft.ON_OSX);
                forceCameraPose(mc, pose.tip, pose.yaw, pose.pitch);
                mc.gameRenderer.renderLevel(partialTick, System.nanoTime(), new PoseStack());
                RenderTarget after = mc.getMainRenderTarget();
                if (after != null && after.frameBufferId != s.target.frameBufferId) {
                    blitFullToFeed(s, after);
                    probeDelivered = true;
                }
            } else {
                main.bindWrite(true);
                RenderSystem.viewport(0, 0, fullW, fullH);
                RenderSystem.clearColor(0.35f, 0.55f, 0.75f, 1f);
                RenderSystem.clear(16640, Minecraft.ON_OSX);
                forceCameraPose(mc, pose.tip, pose.yaw, pose.pitch);
                mc.gameRenderer.renderLevel(partialTick, System.nanoTime(), new PoseStack());
                blitFullToFeed(s, main);
                probeDelivered = true;
            }
            return true;
        } finally {
            applyCaptureRoll = false;
            if (hidPlayer && mc.player != null) {
                mc.player.setInvisible(prevInvisible);
            }
            Entity camBack = prevCam != null ? prevCam : mc.player;
            FeedCaptureEyeFix.restoreAfterCapture(mc, camBack);
            mc.options.hideGui = prevHideGui;
            if (savedMain) {
                restoreMainBackup(main);
            } else {
                main.bindWrite(true);
                RenderSystem.viewport(0, 0, fullW, fullH);
            }
            FeedCaptureGlState.restore(mc, FeedCaptureGlState.push(mc));
            NestedLevelProbe.end(probeFeed, probeStart, probeDelivered);
        }
    }

    private static boolean backupMain(RenderTarget main) {
        if (main == null) return false;
        try {
            if (mainBackup == null || mainBackup.width != main.width || mainBackup.height != main.height) {
                if (mainBackup != null) {
                    mainBackup.destroyBuffers();
                    mainBackup = null;
                }
                mainBackup = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                FeedCaptureGlState.afterAuxTargetTouch(Minecraft.getInstance());
            }
            blitRaw(main, mainBackup);
            return true;
        } catch (Throwable t) {
            System.err.println("[radaraddon] peri wet backup: " + t.getMessage());
            return false;
        }
    }

    private static void restoreMainBackup(RenderTarget main) {
        if (main == null || mainBackup == null) {
            restoreMain(Minecraft.getInstance());
            return;
        }
        try {
            blitRaw(mainBackup, main);
            main.bindWrite(true);
            RenderSystem.viewport(0, 0, main.width, main.height);
        } catch (Throwable t) {
            restoreMain(Minecraft.getInstance());
        }
    }

    private static void blitRaw(RenderTarget src, RenderTarget dst) {
        if (src == null || dst == null) return;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, src.width, src.height, 0, 0, dst.width, dst.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
    }

    private static void blitFullToFeed(Slot s, RenderTarget src) {
        if (s.target == null || src == null) return;
        int fullW = src.width;
        int fullH = src.height;
        float feedAspect = FEED_W / (float) FEED_H;
        int vw = fullW;
        int vh = fullH;
        if (fullW / (float) fullH > feedAspect) vw = Math.round(fullH * feedAspect);
        else vh = Math.round(fullW / feedAspect);
        int x0 = (fullW - vw) / 2;
        int y0 = (fullH - vh) / 2;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, s.target.frameBufferId);
        GL30.glBlitFramebuffer(x0, y0, x0 + vw, y0 + vh, 0, 0, FEED_W, FEED_H,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
    }

    private static void forceCameraEyeHeight(Minecraft mc, float eye) {
        FeedCaptureEyeFix.forceEyeHeight(mc, eye);
    }

    /** 坐骑时 Camera 可能仍跟玩家；抓帧前钉死位姿到潜望尖端 */
    private static void forceCameraPose(Minecraft mc, net.minecraft.world.phys.Vec3 tip, float yaw, float pitch) {
        try {
            if (camEntity != null) {
                camEntity.snapTo(tip, yaw, pitch);
                if (mc.getCameraEntity() != camEntity) {
                    mc.cameraEntity = camEntity;
                }
            }
            net.minecraft.client.Camera camera = mc.gameRenderer.getMainCamera();
            try {
                var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                        "setPosition", double.class, double.class, double.class);
                setPos.setAccessible(true);
                setPos.invoke(camera, tip.x, tip.y, tip.z);
            } catch (NoSuchMethodException e) {
                var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                        "setPosition", net.minecraft.world.phys.Vec3.class);
                setPos.setAccessible(true);
                setPos.invoke(camera, tip);
            }
            try {
                var setRot = net.minecraft.client.Camera.class.getDeclaredMethod(
                        "setRotation", float.class, float.class);
                setRot.setAccessible(true);
                setRot.invoke(camera, yaw, pitch);
            } catch (Throwable ignored) {}
            forceCameraEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
        } catch (Throwable ignored) {}
    }

    private static void restoreMain(Minecraft mc) {
        try {
            RenderTarget main = mc.getMainRenderTarget();
            if (main != null) {
                main.bindWrite(true);
                RenderSystem.viewport(0, 0, main.width, main.height);
            }
        } catch (Throwable ignored) {}
    }

    private static void adaptInterval(Slot s, long ms, boolean ok) {
        if (!ok) {
            s.captureIntervalMs = Math.min(MAX_INTERVAL_MS, s.captureIntervalMs + 150);
            return;
        }
        if (ms >= FAIL_MS) {
            s.captureIntervalMs = Math.min(MAX_INTERVAL_MS, s.captureIntervalMs + 250);
        } else if (ms >= SLOW_MS) {
            s.captureIntervalMs = Math.min(MAX_INTERVAL_MS, Math.max(BASE_INTERVAL_MS, s.captureIntervalMs + 80));
        } else {
            s.captureIntervalMs = Math.max(BASE_INTERVAL_MS, s.captureIntervalMs - 40);
        }
    }

    private static void ensureCam(Minecraft mc) {
        if (camEntity == null || camEntity.level() != mc.level) {
            camEntity = new PeriscopeCameraEntity(mc.level);
        }
    }
}
