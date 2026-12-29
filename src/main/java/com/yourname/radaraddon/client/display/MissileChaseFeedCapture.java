package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.DesignatorRtsHudRenderer;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.List;
import java.util.UUID;
import java.lang.reflect.Method;

/**
 * 导弹跟飞：锁定目标 + 低频 GPU 弹尾实景。
 * <p>
 * 抓帧策略（光影安全）：
 * <ul>
 *   <li>只在主缓冲上渲（全窗口尺寸），再 blit 到 320 feed</li>
 *   <li>渲前备份主缓冲像素，渲后原样还原</li>
 *   <li>假镜头眼高=1.62，避免蹲起</li>
 *   <li>后台预览保留低频；中央飞行导引头按实际耗时限频，结束还原主相机与主 RT</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MissileChaseFeedCapture {

    public static final int FEED_W = 320;
    public static final int FEED_H = 320;
    private static final long TRACK_INTERVAL_MS = 200;
    private static final long CAPTURE_INTERVAL_MS = 500;
    private static final float CAPTURE_FOV = 70f;
    private static final double CHASE_BACK = 14.0;
    private static final double CHASE_UP = 3.0;

    private static final ResourceLocation TEX =
            new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/missile_chase_feed");

    @Nullable private static TextureTarget feed;
    @Nullable private static TextureTarget mainBackup;
    @Nullable private static PeriscopeCameraEntity camEntity;
    private static boolean textureRegistered;
    private static boolean hasFrame;
    private static boolean capturing;
    private static boolean applyFov;
    private static boolean wallWatching;
    private static long lastTrackMs;
    private static long lastCaptureMs;
    /** Wall-clock cost of the last nested world render, ms. */
    private static long lastCaptureCostMs;
    private static long retryAfterMs, lastFailureLogMs;
    @Nullable private static Method cameraRotation;
    private static long wantUntilMs;
    @Nullable private static UUID wantId;
    private static long frameId;
    private static String status = "IDLE";
    private static double trackDist = -1;
    private static double trackAlt = Double.NaN;
    private static String trackName = "";
    private static boolean submergedHold;
    private static boolean selectedSeeker;
    /** The selected weapon is still seated on (or creeping off) its rail; the preview says so instead of filming the rack. */
    private static boolean railHold;
    private static int selectedEntityId=-1;
    private static net.minecraft.client.renderer.PostChain grayscale;
    private static RenderTarget grayscaleOwner;
    private static int grayscaleWidth,grayscaleHeight;

    private MissileChaseFeedCapture() {}

    public static boolean isCapturing() { return capturing; }
    public static boolean isSelectedSeeker() { return selectedSeeker; }
    public static boolean selectedFrame(UUID id) { return id!=null&&id.equals(wantId)&&selectedSeeker&&!lastFrameWasPose&&hasFrame(); }
    public static void requestSelected(com.yourname.radaraddon.client.MitlFlightSlot slot) {
        if(slot==null)return;
        if(!slot.uuid.equals(wantId)||!selectedSeeker){hasFrame=false;lastCaptureMs=0;status="等待导引头画面";}
        wantId=slot.uuid;selectedEntityId=slot.entityId;selectedSeeker=true;
        wantUntilMs=System.currentTimeMillis()+450;
    }
    public static boolean hasFrame() { return hasFrame && colorTextureId() > 0; }
    public static int colorTextureId() { return feed != null ? feed.getColorTextureId() : 0; }
    public static ResourceLocation textureLocation() { return TEX; }
    public static String status() { return status; }
    public static boolean railHold() { return railHold; }
    public static long frameId() { return frameId; }
    public static double trackDist() { return trackDist; }
    public static double trackAlt() { return trackAlt; }
    public static String trackName() { return trackName; }
    public static boolean hasTrack() {
        return wantId != null && !"NO MSL".equals(status) && !"IDLE".equals(status);
    }

    /** 弹体或跟飞镜头在水中：此时不刷新 GPU 实景 */
    public static boolean isSubmergedTrack() {
        return submergedHold;
    }

    /** A wall/desk MSL window being painted; uses the display position the painter is drawing, if any. */
    public static void requestWall() {
        requestWall(SensorDisplayPainters.displayOverride);
    }

    /**
     * Each capture renders the whole world again. A display only earns that while the player stands at it:
     * a screen seen from across the deck kept re-rendering every half second and halved the frame rate.
     */
    public static void requestWall(@Nullable net.minecraft.core.BlockPos display) {
        if (display != null && !playerAtDisplay(display)) return;
        if (poseWanted && System.currentTimeMillis() <= poseUntilMs) return;
        if(selectedSeeker&&System.currentTimeMillis()<=wantUntilMs)return;
        selectedSeeker=false;
        wallWatching = true;
        wantUntilMs = System.currentTimeMillis() + 900;
    }

    private static final double WALL_READ_RANGE = 12.0;

    private static boolean playerAtDisplay(net.minecraft.core.BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        Vec3 at = Vec3.atCenterOf(pos);
        Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(mc.level, pos);
        if (ship != null) {
            Vec3 world = com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, at, true);
            if (world == null) return false;
            at = world;
        }
        return mc.player.getEyePosition().distanceToSqr(at) <= WALL_READ_RANGE * WALL_READ_RANGE;
    }

    @Nullable
    public static Entity findMissile(Minecraft mc) {
        return pickRandomMissile(mc);
    }

    @Nullable
    private static Entity pickRandomMissile(Minecraft mc) {
        if (mc.level == null || mc.player == null) return null;
        AABB box = mc.player.getBoundingBox().inflate(384);
        List<Entity> list = mc.level.getEntities(mc.player, box, MissileChaseFeedCapture::isChaseable);
        if (list.isEmpty()) return null;
        if (list.size() == 1) return list.get(0);
        return list.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(list.size()));
    }

    private static boolean isChaseable(Entity e) {
        return MissileChaseCamController.isChaseable(e);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (applyFov) event.setFOV(fovNow);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (DesignatorRtsHudRenderer.rtsModeActive || MissileChaseCamController.isActive()) return;

        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (poseWanted && !poseFresh(mc, now)) clearPose();
        if (!wallWatching && !selectedSeeker) {
            if (now > wantUntilMs) clearTrack();
            return;
        }
        wallWatching = false;
        if (now > wantUntilMs) {
            clearTrack();
            return;
        }
        if (now - lastTrackMs < TRACK_INTERVAL_MS) return;
        if (mc.level == null || mc.player == null) return;
        lastTrackMs = now;

        Entity missile = resolveMissile(mc);
        if (missile == null) {
            onLostTarget(mc);
            return;
        }
        wantId = missile.getUUID();
        trackName = missile.getName().getString();
        status = trackName;
        Vec3 p = missile.position();
        trackDist = mc.player.position().distanceTo(p);
        trackAlt = p.y;
    }

    private static void onLostTarget(Minecraft mc) {
        if(selectedSeeker){status="远距画面未接收";hasFrame=false;lastCaptureMs=System.currentTimeMillis();return;}
        wantId = null;
        status = "NO MSL";
        trackDist = -1;
        trackAlt = Double.NaN;
        trackName = "";
        hasFrame = false;
        submergedHold = false;
        railHold = false;
        // 丢目标瞬间最容易残留小 viewport → 画面被拉扯缩小
        FeedCaptureGlState.forceFullRestore(mc);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (capturing || PeriscopeFeedCapture.isCapturing() || DesignatorFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing() || WingmanEoFeedCapture.isCapturing()) return;
        if (DesignatorRtsHudRenderer.rtsModeActive || MissileChaseCamController.isActive()) return;
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) return;
        long now = System.currentTimeMillis();
        if (now < retryAfterMs) return;
        // A weapon in flight being watched comes first; otherwise a rack seeker picture if one is wanted.
        if (!(selectedSeeker && now <= wantUntilMs)) {
            Minecraft pm = Minecraft.getInstance();
            if (pm.level != null && pm.player != null && pm.gameRenderer != null && tickPose(pm, event.renderTickTime, now)) return;
        }
        if (!hasTrack() && !selectedSeeker) return;

        if (now > wantUntilMs) return;
        // Back off by the measured cost: about a tenth of the frame time at most goes to this view.
        long interval = Math.max(selectedSeeker ? 200 : CAPTURE_INTERVAL_MS, lastCaptureCostMs * 10L);
        if (now - lastCaptureMs < interval) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null) return;
        Entity missile = resolveMissile(mc);
        if (missile == null) {
            onLostTarget(mc);
            return;
        }

        railHold = selectedSeeker && com.yourname.radaraddon.client.eo.EoSeekerEye.onRail(
                missile.getDeltaMovement().length(), missile.tickCount);
        if (railHold) return;
        // 水下抓帧会触发光影水下管线，还原后玩家视角易抽搐 → 入水后冻结上一帧
        if (isWorldWater(mc, missile.position()) || isWorldWater(mc, chaseCamTip(missile, event.renderTickTime))) {
            submergedHold = true;
            lastCaptureMs = now;
            return;
        }
        submergedHold = false;

        if (!com.yourname.radaraddon.client.eo.EoSubviewBudget.claim("missile",2)) return;
        lastCaptureMs = now;
        long t0 = System.nanoTime();
        try { capture(mc, missile, event.renderTickTime); } finally {
            com.yourname.radaraddon.client.eo.EoSubviewBudget.finish();
            lastCaptureCostMs = Math.min(1000L, (System.nanoTime() - t0) / 1_000_000L);
        }
    }

    private static Vec3 lastAxis = new Vec3(0, 0, 1);

    /**
     * Body axis for the warhead view: where the weapon is going. Not getViewVector: projectiles store yaw with the
     * opposite handedness to cameras, so a rotation-based axis pointed the view backwards/sideways.
     */
    private static Vec3 bodyAxis(Entity missile, float partial) {
        Vec3 vel = missile.getDeltaMovement();
        if (vel.lengthSqr() > 1e-4) lastAxis = vel.normalize();
        return lastAxis;
    }

    /** Eye just ahead of the nose, so the picture is the seeker's, not the inside of the missile. */
    private static Vec3 noseEye(Entity missile, float partial) {
        int segments = missile instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om ? om.segmentCount() : 0;
        double reach = com.yourname.radaraddon.client.eo.EoSeekerEye.reach(missile.getBbWidth(), missile.getBbHeight(), segments);
        return missile.getPosition(partial).add(0, missile.getBbHeight() * 0.45, 0).add(bodyAxis(missile, partial).scale(reach));
    }

    private static Vec3 chaseCamTip(Entity missile, float partial) {
        Vec3 pos = missile.getPosition(partial);
        Vec3 vel = missile.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1e-6 ? vel.normalize() : new Vec3(0, 0, 1);
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(0, 0, 1);
        if(selectedSeeker)return noseEye(missile, partial);
        double back = Math.max(CHASE_BACK, Math.max(missile.getBbWidth(), missile.getBbHeight()) * 6.0);
        return pos.subtract(dir.scale(back)).add(0, CHASE_UP, 0);
    }

    private static boolean isWorldWater(Minecraft mc, Vec3 tip) {
        if (mc.level == null || tip == null) return false;
        try {
            var fluid = net.minecraft.tags.FluidTags.WATER;
            if (mc.level.getFluidState(net.minecraft.core.BlockPos.containing(tip)).is(fluid)) return true;
            if (mc.level.getFluidState(net.minecraft.core.BlockPos.containing(tip.x, tip.y + 0.25, tip.z)).is(fluid)) {
                return true;
            }
            // 刚入水时镜头可能仍在水面附近
            return mc.level.getFluidState(net.minecraft.core.BlockPos.containing(tip.x, tip.y - 0.5, tip.z)).is(fluid);
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    private static Entity resolveMissile(Minecraft mc) {
        if (wantId != null) {
            if(selectedSeeker){
                Entity e=mc.level.getEntity(selectedEntityId);
                if(e!=null&&wantId.equals(e.getUUID())&&e.isAlive())return e;
                return null; // A preview never silently jumps to another missile.
            }
            var found = mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(400),
                    e -> wantId.equals(e.getUUID()));
            if (!found.isEmpty()) return found.get(0);
            return null;
        }
        return pickRandomMissile(mc);
    }

    private static void capture(Minecraft mc, Entity missile, float partial) {
        Vec3 pos = missile.getPosition(partial);
        Vec3 vel = missile.getDeltaMovement();
        Vec3 dir = selectedSeeker ? bodyAxis(missile, partial) : vel.lengthSqr() > 1e-6 ? vel.normalize() : new Vec3(0, 0, 1);
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(0, 0, 1);
        double back = Math.max(CHASE_BACK, Math.max(missile.getBbWidth(), missile.getBbHeight()) * 6.0);
        Vec3 camPos = selectedSeeker?chaseCamTip(missile,partial):pos.subtract(dir.scale(back)).add(0, CHASE_UP, 0);
        captureAt(mc, camPos, dir, partial, missile, selectedSeeker, CAPTURE_FOV);
    }

    // ---- Fixed-pose capture: a weapon's seeker still on its rack (RackSeekerTile). ----
    private static boolean poseWanted;
    private static boolean focusedPose;
    private static boolean thermalPose;
    public static boolean capturingThermalPose() { return capturing && thermalPose; }
    private static Object poseWorld;
    private static long poseUntilMs;
    private static Vec3 poseEye, poseDir;
    private static float poseFov = 12f;
    private static boolean lastFrameWasPose;
    private static float fovNow = CAPTURE_FOV;

    /** Ask for a seeker picture from a fixed eye and direction; must be repeated every frame it is wanted. */
    public static void requestPose(Vec3 eye, Vec3 dir, float fovDeg) {
        requestPose(eye, dir, fovDeg, false);
    }

    /** The focused mode is only for the central flight window; existing corner/wall users keep their old cadence. */
    public static void requestPose(Vec3 eye, Vec3 dir, float fovDeg, boolean focused) {
        Minecraft mc = Minecraft.getInstance();
        if (eye == null || dir == null || !Double.isFinite(eye.lengthSqr()) || !Double.isFinite(dir.lengthSqr())
                || dir.lengthSqr() < 1e-8 || !(fovDeg > 0f && fovDeg < 179f)
                || mc.level == null || mc.player == null
                || focused && (!mc.isWindowActive() || mc.screen != null)) {
            clearPose();
            return;
        }
        if (!poseWanted || poseWorld != mc.level) { hasFrame = false; lastCaptureMs = 0; retryAfterMs = 0; }
        poseWanted = true; focusedPose = focused; poseWorld = mc.level;
        poseEye = eye; poseDir = dir.normalize(); poseFov = fovDeg;
        poseUntilMs = System.currentTimeMillis() + 300;
    }
    public static boolean poseFrame() {
        return poseFresh(Minecraft.getInstance(), System.currentTimeMillis()) && lastFrameWasPose && hasFrame();
    }

    /** Called when the selected rack changes or the view closes; never show the previous rack's cached picture. */
    public static void clearPose() {
        if (lastFrameWasPose) hasFrame = false;
        poseWanted = focusedPose = lastFrameWasPose = false;
        poseWorld = null; poseEye = poseDir = null; poseUntilMs = 0;
    }

    private static boolean poseFresh(Minecraft mc, long now) {
        return poseWanted && poseWorld == mc.level && mc.level != null && mc.player != null && now <= poseUntilMs
                && (!focusedPose || mc.isWindowActive() && mc.screen == null);
    }

    /** Runs the pose capture if one is wanted; true when this frame belonged to the pose view. */
    private static boolean tickPose(Minecraft mc, float partial, long now) {
        if (!poseWanted) return false;
        if (!poseFresh(mc, now)) { clearPose(); return false; }
        long interval = Math.max(focusedPose ? 50L : 200L, lastCaptureCostMs * (focusedPose ? 4L : 10L));
        if (now - lastCaptureMs < interval) return true;
        if (!com.yourname.radaraddon.client.eo.EoSubviewBudget.claim("rack-seeker", 2, focusedPose)) return true;
        lastCaptureMs = now;
        long t0 = System.nanoTime();
        thermalPose = focusedPose && com.yourname.radaraddon.client.eo.RackSeekerTile.localThermal();
        try { if (captureAt(mc, poseEye, poseDir, partial, null, true, poseFov)) lastFrameWasPose = true; } finally {
            thermalPose = false;
            com.yourname.radaraddon.client.eo.EoSubviewBudget.finish();
            lastCaptureCostMs = Math.min(1000L, (System.nanoTime() - t0) / 1_000_000L);
        }
        return true;
    }

    private static boolean captureAt(Minecraft mc, Vec3 camPos, Vec3 dir, float partial, @Nullable Entity hide,
                                  boolean seekerLook, float fov) {
        String probeFeed = seekerLook ? "missile_seeker" : "missile_chase";
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) {
            NestedLevelProbe.skipped(probeFeed);
            return false;
        }
        long probeStart = NestedLevelProbe.begin();
        boolean probeDelivered = false;
        lastFrameWasPose = false;
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float pitch = (float) (Mth.atan2(-dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180.0 / Math.PI));

        FeedCaptureSnapshot gl = FeedCaptureGlState.push(mc);
        capturing = true;
        applyFov = true;
        fovNow = fov;
        Entity prevCam = mc.getCameraEntity();
        Camera camera = mc.gameRenderer.getMainCamera();
        Entity prevCameraEntity = camera.getEntity();
        boolean prevDetached = camera.isDetached(), prevMirrored = mc.options.getCameraType().isMirrored();
        Vec3 prevPosition = camera.getPosition();
        float prevYaw = camera.getYRot(), prevPitch = camera.getXRot();
        var prevRotation = new org.joml.Quaternionf(camera.rotation());
        var prevLook = new org.joml.Vector3f(camera.getLookVector());
        var prevUp = new org.joml.Vector3f(camera.getUpVector());
        var prevLeft = new org.joml.Vector3f(camera.getLeftVector());
        boolean prevHide = mc.options.hideGui;
        RenderTarget main = mc.getMainRenderTarget();
        boolean saved = false;
        boolean eyeCaptureBegun = false;

        try {
            ensureFeed(mc);
            ensureCam(mc);
            ensureTexture(mc);
            if (main == null || feed == null) return false;

            // 备份玩家已画好的主画面
            saved = backupMain(mc, main);
            if (!saved) return false;

            eyeCaptureBegun = true;
            FeedCaptureEyeFix.beginCapture(mc, "msl");
            camEntity.snapTo(camPos, yaw, pitch);
            mc.cameraEntity = camEntity;
            mc.options.hideGui = true;
            FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
            forcePose(mc, camPos, yaw, pitch);

            // 必须用主缓冲全尺寸（光影认 main）；禁止 bind feed 再 renderLevel
            int vw = Math.max(main.viewWidth, gl.winW);
            int vh = Math.max(main.viewHeight, gl.winH);
            main.bindWrite(true);
            RenderSystem.viewport(0, 0, vw, vh);
            RenderSystem.clearColor(0.08f, 0.12f, 0.2f, 1f);
            RenderSystem.clear(16640, Minecraft.ON_OSX);
            forcePose(mc, camPos, yaw, pitch);
            com.yourname.radaraddon.client.SeekerViewHide.beginCapture(hide);
            try {
                mc.gameRenderer.renderLevel(partial, System.nanoTime(), new PoseStack());
            } finally {
                com.yourname.radaraddon.client.SeekerViewHide.endCapture();
            }

            RenderTarget after = mc.getMainRenderTarget() != null ? mc.getMainRenderTarget() : main;
            if(seekerLook && !thermalPose){
                if(grayscale==null||grayscaleOwner!=after){
                    if(grayscale!=null)grayscale.close();
                    grayscale=new net.minecraft.client.renderer.PostChain(mc.getTextureManager(),mc.getResourceManager(),after,
                            new ResourceLocation("radaraddon","shaders/post/seeker_preview.json"));grayscaleOwner=after;grayscaleWidth=grayscaleHeight=0;
                }
                if(grayscaleWidth!=after.width||grayscaleHeight!=after.height){grayscaleWidth=after.width;grayscaleHeight=after.height;grayscale.resize(after.width,after.height);}
                grayscale.process(partial);
                after.bindWrite(true);
            }
            blitToFeed(after);
            hasFrame = true;
            frameId++;
            probeDelivered = true;
        } catch (Exception ex) {
            hasFrame = false;
            retryAfterMs = System.currentTimeMillis() + 1000;
            reportFailure("capture", ex);
        } finally {
            try {
                mc.cameraEntity = prevCam != null ? prevCam : mc.player;
                mc.options.hideGui = prevHide;
                try {
                    if (eyeCaptureBegun) FeedCaptureEyeFix.restoreAfterCapture(mc, prevCam);
                } finally {
                    // The eye fix restores Minecraft.cameraEntity, not Camera's own entity/world pose.
                    if (eyeCaptureBegun) {
                        try {
                            if (prevCameraEntity != null)
                                camera.setup(mc.level, prevCameraEntity, prevDetached, prevMirrored, partial);
                        } finally {
                            try {
                                CameraPositions.set(camera, prevPosition);
                                rotationMethod().invoke(camera, prevYaw, prevPitch);
                            } finally {
                                camera.rotation().set(prevRotation);
                                camera.getLookVector().set(prevLook);
                                camera.getUpVector().set(prevUp);
                                camera.getLeftVector().set(prevLeft);
                            }
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ex) {
                hasFrame = probeDelivered = false;
                retryAfterMs = System.currentTimeMillis() + 1000;
                reportFailure("camera restore", ex);
            } finally {
                try {
                    if (saved) restoreMain(mc, main);
                } catch (RuntimeException ex) {
                    hasFrame = probeDelivered = false;
                    retryAfterMs = System.currentTimeMillis() + 1000;
                    reportFailure("framebuffer restore", ex);
                } finally {
                    applyFov = false;
                    capturing = false;
                    try {
                        FeedCaptureGlState.forceFullRestore(mc);
                    } finally {
                        NestedLevelProbe.end(probeFeed, probeStart, probeDelivered);
                    }
                }
            }
        }
        return probeDelivered;
    }

    private static void ensureFeed(Minecraft mc) {
        if (feed == null || feed.width != FEED_W || feed.height != FEED_H) {
            if (feed != null) feed.destroyBuffers();
            feed = new TextureTarget(FEED_W, FEED_H, true, Minecraft.ON_OSX);
            FeedCaptureGlState.afterAuxTargetTouch(mc);
            hasFrame = false;
        }
    }

    private static void ensureTexture(Minecraft mc) {
        if (textureRegistered || mc.getTextureManager() == null) return;
        mc.getTextureManager().register(TEX, new AbstractTexture() {
            @Override public void load(ResourceManager m) {}
            @Override public int getId() {
                int id = colorTextureId();
                return id > 0 ? id : super.getId();
            }
            @Override public void bind() {
                int id = getId();
                if (id > 0) RenderSystem.bindTexture(id);
                else super.bind();
            }
        });
        textureRegistered = true;
    }

    private static void ensureCam(Minecraft mc) {
        if (camEntity == null || camEntity.level() != mc.level) {
            camEntity = new PeriscopeCameraEntity(mc.level);
        }
    }

    private static void blitToFeed(RenderTarget src) {
        if (feed == null || src == null) return;
        int fullW = src.width;
        int fullH = src.height;
        float aspect = FEED_W / (float) FEED_H;
        int vw = fullW;
        int vh = fullH;
        if (fullW / (float) fullH > aspect) vw = Math.round(fullH * aspect);
        else vh = Math.round(fullW / aspect);
        int x0 = (fullW - vw) / 2;
        int y0 = (fullH - vh) / 2;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, feed.frameBufferId);
        GL30.glBlitFramebuffer(x0, y0, x0 + vw, y0 + vh, 0, 0, FEED_W, FEED_H,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
    }

    private static boolean backupMain(Minecraft mc, RenderTarget main) {
        if (mainBackup == null || mainBackup.width != main.width || mainBackup.height != main.height) {
            if (mainBackup != null) mainBackup.destroyBuffers();
            mainBackup = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            FeedCaptureGlState.afterAuxTargetTouch(mc);
        }
        blitRaw(main, mainBackup);
        return true;
    }

    private static void restoreMain(Minecraft mc, RenderTarget main) {
        if (main == null || mainBackup == null) return;
        blitRaw(mainBackup, main);
        main.bindWrite(true);
        RenderSystem.viewport(0, 0,
                Math.max(main.viewWidth, mc.getWindow().getWidth()),
                Math.max(main.viewHeight, mc.getWindow().getHeight()));
    }

    private static void blitRaw(RenderTarget src, RenderTarget dst) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, src.width, src.height, 0, 0, dst.width, dst.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
    }

    private static void forcePose(Minecraft mc, Vec3 tip, float yaw, float pitch) throws ReflectiveOperationException {
        camEntity.snapTo(tip, yaw, pitch);
        mc.cameraEntity = camEntity;
        Camera camera = mc.gameRenderer.getMainCamera();
        CameraPositions.set(camera, tip);
        rotationMethod().invoke(camera, yaw, pitch);
        FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
    }

    private static Method rotationMethod() {
        if (cameraRotation == null) cameraRotation = net.minecraftforge.fml.util.ObfuscationReflectionHelper.findMethod(
                Camera.class, "m_90572_", float.class, float.class);
        return cameraRotation;
    }

    private static void reportFailure(String stage, Exception ex) {
        long now = System.currentTimeMillis();
        if (now - lastFailureLogMs < 5000) return;
        lastFailureLogMs = now;
        RadarAddonMod.LOGGER.warn("[MSL feed] {} failed; picture unavailable", stage, ex);
    }

    private static void clearTrack() {
        boolean wasTracking = wantId != null || !"IDLE".equals(status);
        selectedSeeker=false;selectedEntityId=-1;
        wantId = null;
        status = "IDLE";
        trackDist = -1;
        trackAlt = Double.NaN;
        trackName = "";
        // Runs every client tick while no missile is watched; a rack seeker picture lives between its captures
        // (200 ms or more apart), so wiping it here made the corner tile blink to the placeholder.
        if (!(poseWanted && lastFrameWasPose)) hasFrame = false;
        submergedHold = false;
        // Once, when a track ends: called every idle client tick it rebound the framebuffers 20 times a second for nothing
        // (hitch 10-25: 6 % of this mod's client samples, glBindFramebuffer).
        if (wasTracking) FeedCaptureGlState.forceFullRestore(Minecraft.getInstance());
    }
}
