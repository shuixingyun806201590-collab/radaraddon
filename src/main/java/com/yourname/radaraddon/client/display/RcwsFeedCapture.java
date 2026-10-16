package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CannonScopeClientController;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.PeekCamClient;
import com.yourname.radaraddon.client.RcwsFeedTexture;
import com.yourname.radaraddon.client.screen.RcwsStationScreen;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 遥控武器站枪口画面：偷本帧世界镜头，不在 GUI 里嵌套 renderLevel。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RcwsFeedCapture {

    public static final int FEED_W = 320;
    public static final int FEED_H = 180;
    private static final long ERROR_COOLDOWN_MS = 5000;
    private static final ResourceLocation TEX = new ResourceLocation(RadarAddonMod.MOD_ID, "rcws_feed");

    private static RenderTarget feed;
    private static PeriscopeCameraEntity camEntity;
    private static boolean textureRegistered;
    private static boolean hasFrame;
    private static boolean capturing;
    private static boolean applyFov;
    private static Entity savedCam;
    private static boolean savedHide;
    private static Vec3 wantTip;
    private static float wantYaw;
    private static float wantPitch;
    private static float wantZoom = 1.5F;
    private static float shownZoom = 1.5F;
    private static boolean wantThermal;
    private static long pauseUntilMs;

    private RcwsFeedCapture() {}

    public static void request(Vec3 tip, float yaw, float pitch, float zoom, boolean thermal) {
        if (tip == null) return;
        wantTip = tip;
        wantYaw = yaw;
        wantPitch = pitch;
        wantZoom = zoom;
        wantThermal = thermal;
    }

    public static void clear() {
        wantTip = null;
        wantThermal = false;
        hasFrame = false;
        if (capturing) finishHijack(Minecraft.getInstance(), false);
    }

    /** 正在把这一帧世界画进取景，且操作员开了热成像。 */
    public static boolean thermalActive() {
        return capturing && wantThermal;
    }

    public static boolean hasFrame() {
        return hasFrame && colorTextureId() > 0;
    }

    public static int colorTextureId() {
        return feed != null ? feed.getColorTextureId() : 0;
    }

    public static boolean isCapturing() {
        return capturing;
    }

    /** Camera.setup 之后钉回枪口。坐垫/椅子会先把镜头放在玩家头上。 */
    public static Vec3 captureTip() {
        return capturing ? wantTip : null;
    }

    public static float captureYaw() {
        return wantYaw;
    }

    public static float capturePitch() {
        return wantPitch;
    }

    public static void holdDummyCamera() {
        if (!capturing || wantTip == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;
        ensureCam(mc);
        if (camEntity == null) return;
        camEntity.snapTo(wantTip, wantYaw, wantPitch);
        mc.setCameraEntity(camEntity);
        if (mc.player != null && mc.player.isPassenger()) {
            mc.setCameraEntity(camEntity);
        }
    }

    public static void pinAfterCameraSetup(net.minecraft.client.Camera camera) {
        if (!capturing || wantTip == null || camera == null) return;
        holdDummyCamera();
        applyWorldPose(camera);
    }

    public static void applyVsPosition(net.minecraft.client.Camera camera) {
        applyWorldPose(camera);
    }

    private static void applyWorldPose(net.minecraft.client.Camera camera) {
        if (camera == null || wantTip == null) return;
        try {
            var vs = camera.getClass().getMethod("setPositionVS", Vec3.class);
            vs.invoke(camera, wantTip);
        } catch (Throwable ignored) {
        }
        invokeCamera(camera, new String[]{"setPosition", "m_90584_", "m_90581_"},
                new Class<?>[]{double.class, double.class, double.class},
                wantTip.x, wantTip.y, wantTip.z);
        invokeCamera(camera, new String[]{"setPosition", "m_90581_"},
                new Class<?>[]{Vec3.class}, wantTip);
        invokeCamera(camera, new String[]{"setRotation", "m_90572_"},
                new Class<?>[]{float.class, float.class}, wantYaw, wantPitch);
    }

    private static void invokeCamera(net.minecraft.client.Camera camera, String[] names,
            Class<?>[] types, Object... args) {
        for (String name : names) {
            try {
                var m = net.minecraft.client.Camera.class.getDeclaredMethod(name, types);
                m.setAccessible(true);
                m.invoke(camera, args);
                return;
            } catch (Throwable ignored) {
            }
        }
    }

    public static void draw(GuiGraphics g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) {
            g.fill(x, y, x + w, y + h, 0xFF040A06);
            g.drawCenteredString(mc.font, "正在取景", x + w / 2, y + h / 2 - 4, 0xFF668866);
            return;
        }
        if (hasFrame() && textureRegistered) {
            GuiShaderSafeMesh.blit(g, TEX, x, y, w, h, 0f, 1f, 1f, 0f);
            GuiShaderSafeMesh.restoreAfterGuiMesh();
            return;
        }
        g.fill(x, y, x + w, y + h, 0xFF040A06);
        g.drawCenteredString(mc.font, "正在取景", x + w / 2, y + h / 2 - 4, 0xFF668866);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!applyFov) return;
        shownZoom += (wantZoom - shownZoom) * 0.35F;
        event.setFOV(70.0 / Math.max(1.5, shownZoom));
    }

    public static float shownZoom() {
        return shownZoom;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!capturing || wantTip == null) return;
        event.setYaw(wantYaw);
        event.setPitch(wantPitch);
        pinAfterCameraSetup(event.getCamera());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.END) {
            if (capturing) finishHijack(mc, false);
            return;
        }
        if (event.phase != TickEvent.Phase.START) return;
        if (capturing) finishHijack(mc, false);
        if (!(mc.screen instanceof RcwsStationScreen)) return;
        if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        if (PeriscopeFeedCapture.isCapturing()
                || DesignatorFeedCapture.isCapturing()
                || MissileChaseFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing()
                || PeekCamClient.isCapturing()) return;
        if (MissileChaseCamController.isActive() || CannonScopeClientController.isActive) return;
        if (mc.player == null || mc.gameRenderer == null || wantTip == null) return;
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) return;
        if (System.currentTimeMillis() < pauseUntilMs) return;
        beginHijack(mc);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (!capturing) return;
        if (wantThermal) {
            // The feed is copied here, before GameRenderer's end-of-level thermal composite would run, and the
            // FLIR listener at this same stage may come after this one: build the heat mask and composite now.
            com.yourname.radaraddon.client.LaserPodFlirEffects.onWorldStage(event);
            com.yourname.radaraddon.client.LaserPodFlirEffects.composite(event.getPartialTick());
        }
        finishHijack(Minecraft.getInstance(), true);
    }

    private static void beginHijack(Minecraft mc) {
        try {
            ensureFeed(mc);
            ensureCam(mc);
            ensureTexture(mc);
            if (feed == null || camEntity == null || wantTip == null) return;
            savedCam = mc.getCameraEntity();
            savedHide = mc.options.hideGui;
            capturing = true;
            applyFov = true;
            FeedCaptureEyeFix.beginCapture(mc, "rcws_feed");
            camEntity.snapTo(wantTip, wantYaw, wantPitch);
            mc.setCameraEntity(camEntity);
            mc.options.hideGui = true;
            FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
            forcePose(mc);
        } catch (Throwable t) {
            System.err.println("[radaraddon] rcws feed: " + t.getMessage());
            pauseUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS;
            finishHijack(mc, false);
        }
    }

    private static void finishHijack(Minecraft mc, boolean blit) {
        if (!capturing && savedCam == null) {
            applyFov = false;
            return;
        }
        try {
            if (blit) {
                RenderTarget main = mc.getMainRenderTarget();
                if (main != null) {
                    ensureFeed(mc);
                    blitToFeed(main);
                    hasFrame = true;
                }
            }
        } catch (Throwable t) {
            System.err.println("[radaraddon] rcws blit: " + t.getMessage());
            pauseUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS;
        }
        try {
            mc.setCameraEntity(savedCam != null ? savedCam : mc.player);
            mc.options.hideGui = savedHide;
            FeedCaptureEyeFix.restoreAfterCapture(mc, savedCam);
        } catch (Throwable ignored) {
        }
        savedCam = null;
        applyFov = false;
        capturing = false;
        try {
            RenderTarget main = mc.getMainRenderTarget();
            if (main != null) {
                main.bindWrite(true);
                RenderSystem.viewport(0, 0, main.width, main.height);
            }
        } catch (Throwable ignored) {
        }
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
        mc.getTextureManager().register(TEX, new RcwsFeedTexture());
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

    private static void forcePose(Minecraft mc) {
        if (wantTip == null || camEntity == null || mc.gameRenderer == null) return;
        pinAfterCameraSetup(mc.gameRenderer.getMainCamera());
        FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
    }
}
