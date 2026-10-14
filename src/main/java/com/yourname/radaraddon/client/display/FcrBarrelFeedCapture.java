package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CannonScopeClientController;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 火控雷达中缝「炮管视角」：低频离屏抓帧（与卫星/潜望同套路），GUI 内画 PIP。
 * <p>
 * 有光影时：降分辨率、拉长间隔。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class FcrBarrelFeedCapture {

    private static final boolean HARD_PIPE = net.minecraftforge.fml.ModList.get().isLoaded("oculus")
            || net.minecraftforge.fml.ModList.get().isLoaded("iris");

    public static final int FEED_W = HARD_PIPE ? 256 : 320;
    public static final int FEED_H = HARD_PIPE ? 144 : 180;
    private static final long CAPTURE_INTERVAL_MS = HARD_PIPE ? 900 : 350;
    private static final long ERROR_COOLDOWN_MS = 5000;
    private static final float CAPTURE_FOV = 52f;

    private static final ResourceLocation TEX =
            new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/fcr_barrel_feed");
    private static final ImmediateMeshGuard BLIT = new ImmediateMeshGuard("fcr-blit", 256);

    @Nullable private static TextureTarget feed;
    @Nullable private static TextureTarget mainBackup;
    @Nullable private static PeriscopeCameraEntity camEntity;
    private static boolean textureRegistered;
    private static boolean hasFrame;
    private static boolean capturing;
    private static boolean applyFov;
    private static long lastCaptureMs;
    private static long wantUntilMs;
    private static long pauseUntilMs;
    @Nullable private static BlockPos wantMount;
    @Nullable private static Vec3 wantTip;
    private static float wantYaw;
    private static float wantPitch;

    private FcrBarrelFeedCapture() {}

    public static boolean isCapturing() { return capturing; }
    public static boolean hasFrame() { return hasFrame && colorTextureId() > 0; }
    public static int colorTextureId() { return feed != null ? feed.getColorTextureId() : 0; }

    public static void request(@Nullable BlockPos mount, @Nullable FcrBarrelPose pose) {
        if (mount == null || pose == null) return;
        wantMount = mount.immutable();
        wantTip = pose.tip();
        wantYaw = pose.yawDeg();
        wantPitch = pose.pitchDeg();
        wantUntilMs = System.currentTimeMillis() + Math.max(700, CAPTURE_INTERVAL_MS + 200);
    }

    public static void clear() {
        wantMount = null;
        wantTip = null;
        wantUntilMs = 0;
        hasFrame = false;
    }

    public static boolean isWantActive() {
        return wantMount != null && wantTip != null && System.currentTimeMillis() <= wantUntilMs;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (applyFov) event.setFOV(CAPTURE_FOV);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (capturing || PeriscopeFeedCapture.isCapturing()
                || DesignatorFeedCapture.isCapturing()
                || MissileChaseFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing()) return;
        if (MissileChaseCamController.isActive() || CannonScopeClientController.isActive) return;
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) return;
        if (!isWantActive()) return;

        long now = System.currentTimeMillis();
        if (now < pauseUntilMs) return;
        if (now - lastCaptureMs < CAPTURE_INTERVAL_MS) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null) return;
        if (!(mc.screen instanceof com.yourname.radaraddon.client.screen.TrackingRadarScreen)) return;
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) return;
        Vec3 tip = wantTip;
        if (tip == null) return;

        if (!com.yourname.radaraddon.client.eo.EoSubviewBudget.claim("barrel",1)) return;
        lastCaptureMs = now;
        try { capture(mc, tip, wantYaw, wantPitch, event.renderTickTime); }
        finally { com.yourname.radaraddon.client.eo.EoSubviewBudget.finish(); }
    }

    private static void capture(Minecraft mc, Vec3 tip, float yaw, float pitch, float partial) {
        FeedCaptureSnapshot gl = FeedCaptureGlState.push(mc);
        capturing = true;
        applyFov = true;
        Entity prevCam = mc.getCameraEntity();
        boolean prevHide = mc.options.hideGui;
        RenderTarget main = mc.getMainRenderTarget();
        boolean saved = false;

        try {
            ensureFeed(mc);
            ensureCam(mc);
            ensureTexture(mc);
            if (main == null || feed == null || camEntity == null) return;

            saved = backupMain(mc, main);

            FeedCaptureEyeFix.beginCapture(mc, "fcr_barrel");
            camEntity.snapTo(tip, yaw, pitch);
            mc.setCameraEntity(camEntity);
            mc.options.hideGui = true;
            FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
            forcePose(mc, tip, yaw, pitch);

            int vw = Math.max(main.viewWidth, gl.winW);
            int vh = Math.max(main.viewHeight, gl.winH);
            main.bindWrite(true);
            RenderSystem.viewport(0, 0, vw, vh);
            RenderSystem.clearColor(0.02f, 0.06f, 0.04f, 1f);
            RenderSystem.clear(16640, Minecraft.ON_OSX);
            forcePose(mc, tip, yaw, pitch);
            mc.gameRenderer.renderLevel(partial, System.nanoTime(), new PoseStack());

            RenderTarget after = mc.getMainRenderTarget() != null ? mc.getMainRenderTarget() : main;
            blitToFeed(after);
            hasFrame = true;
        } catch (Throwable t) {
            System.err.println("[radaraddon] fcr barrel feed: " + t.getMessage());
            pauseUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS;
            hasFrame = false;
        } finally {
            try {
                mc.setCameraEntity(prevCam != null ? prevCam : mc.player);
                mc.options.hideGui = prevHide;
                FeedCaptureEyeFix.restoreAfterCapture(mc, prevCam);
            } catch (Throwable ignored) {}
            try {
                if (saved) restoreMain(mc, main);
            } catch (Throwable ignored) {}
            applyFov = false;
            capturing = false;
            FeedCaptureGlState.forceFullRestore(mc);
        }
    }

    /** 画炮管画面 + 简易光学十字 */
    public static void draw(GuiGraphics g, int x, int y, int w, int h, boolean canCapture) {
        Minecraft mc = Minecraft.getInstance();
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()
                && !(hasFrame() && textureRegistered)) {
            g.fill(x, y, x + w, y + h, 0xFF040A06);
            g.drawCenteredString(mc.font, "OPTIC GUI", x + w / 2, y + h / 2 - 4, 0xFF668866);
            drawReticle(g, x, y, w, h);
            return;
        }
        if (hasFrame() && textureRegistered) {
            blitFeedFlipped(g, x, y, w, h);
            drawReticle(g, x, y, w, h);
            return;
        }
        g.fill(x, y, x + w, y + h, 0xFF040A06);
        String msg;
        if (!canCapture) {
            msg = "NO OPTIC";
        } else if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) {
            msg = "GPU OFF";
        } else {
            msg = "ACQUIRING…";
        }
        g.drawCenteredString(mc.font, msg, x + w / 2, y + h / 2 - 4, 0xFF668866);
        if (wantTip != null) {
            g.drawString(mc.font, String.format("AZ %.0f", wantYaw), x + 4, y + 4, 0xFF88AA88, false);
            g.drawString(mc.font, String.format("EL %.0f", -wantPitch), x + 4, y + 14, 0xFF88AA88, false);
        }
        drawReticle(g, x, y, w, h);
    }

    private static void drawReticle(GuiGraphics g, int x, int y, int w, int h) {
        int cx = x + w / 2;
        int cy = y + h / 2;
        int col = 0xAA33FF66;
        g.fill(cx - 10, cy, cx + 11, cy + 1, col);
        g.fill(cx, cy - 8, cx + 1, cy + 9, col);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xCC55FF88);
        // 边框
        g.fill(x, y, x + w, y + 1, 0x6622AA44);
        g.fill(x, y + h - 1, x + w, y + h, 0x6622AA44);
        g.fill(x, y, x + 1, y + h, 0x6622AA44);
        g.fill(x + w - 1, y, x + w, y + h, 0x6622AA44);
    }

    private static void blitFeedFlipped(GuiGraphics g, int x, int y, int w, int h) {
        com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(g, TEX, x, y, w, h, 0f, 1f, 1f, 0f);
        com.yourname.radaraddon.client.GuiShaderSafeMesh.restoreAfterGuiMesh();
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
        try {
            if (mainBackup == null || mainBackup.width != main.width || mainBackup.height != main.height) {
                if (mainBackup != null) mainBackup.destroyBuffers();
                mainBackup = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                FeedCaptureGlState.afterAuxTargetTouch(mc);
            }
            blitRaw(main, mainBackup);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void restoreMain(Minecraft mc, RenderTarget main) {
        if (main == null || mainBackup == null) return;
        try {
            blitRaw(mainBackup, main);
            main.bindWrite(true);
            RenderSystem.viewport(0, 0,
                    Math.max(main.viewWidth, mc.getWindow().getWidth()),
                    Math.max(main.viewHeight, mc.getWindow().getHeight()));
        } catch (Throwable ignored) {}
    }

    private static void blitRaw(RenderTarget src, RenderTarget dst) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, src.width, src.height, 0, 0, dst.width, dst.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
    }

    private static void forcePose(Minecraft mc, Vec3 tip, float yaw, float pitch) {
        try {
            camEntity.snapTo(tip, yaw, pitch);
            mc.setCameraEntity(camEntity);
            var camera = mc.gameRenderer.getMainCamera();
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
            var setRot = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setRotation", float.class, float.class);
            setRot.setAccessible(true);
            setRot.invoke(camera, yaw, pitch);
            FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
            try {
                var m = camera.getClass().getMethod("setPositionVS", Vec3.class);
                m.invoke(camera, tip);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }
}
