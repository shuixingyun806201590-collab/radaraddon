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
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.DesignatorRtsHudRenderer;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.screen.CoordinateDesignatorScreen;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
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
 * 垂发卫星俯视：目标上空 Y+200 向下看，低频 GPU 实景。
 * <p>
 * 抓帧策略与导弹跟飞相同（光影安全）：主缓冲全尺寸渲染 → blit 到 320 feed → 还原主画面。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DesignatorFeedCapture {

    public static final int FEED_W = 320;
    public static final int FEED_H = 320;
    public static final double CAM_ALT = 200.0;
    private static final long CAPTURE_INTERVAL_MS = 500;
    private static final float CAPTURE_FOV = 75f;

    private static final ResourceLocation TEX =
            new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/designator_rts_feed");
    private static final ImmediateMeshGuard BLIT = new ImmediateMeshGuard("desig-blit", 256);

    @Nullable private static TextureTarget feed;
    @Nullable private static TextureTarget mainBackup;
    @Nullable private static PeriscopeCameraEntity camEntity;
    private static boolean textureRegistered;
    private static boolean hasFrame;
    private static boolean capturing;
    private static boolean applyFov;
    private static long lastCaptureMs;
    private static long wantUntilMs;
    @Nullable private static Vec3 wantFocus;
    private static long frameId;

    private DesignatorFeedCapture() {}

    public static boolean isCapturing() { return capturing; }
    public static boolean hasFrame() { return hasFrame && colorTextureId() > 0; }
    public static long frameId() { return frameId; }
    public static int colorTextureId() { return feed != null ? feed.getColorTextureId() : 0; }
    public static ResourceLocation textureLocation() { return TEX; }

    @Nullable
    public static Vec3 wantFocus() { return wantFocus; }

    public static void request(@Nullable Vec3 focus) {
        if (focus == null || focus.lengthSqr() <= 0) return;
        wantFocus = focus;
        wantUntilMs = System.currentTimeMillis() + 900;
    }

    public static void requestWall(@Nullable Vec3 focus) {
        request(focus);
    }

    public static void clear() {
        wantFocus = null;
        wantUntilMs = 0;
        hasFrame = false;
    }

    public static boolean isWantActive() {
        return wantFocus != null && System.currentTimeMillis() <= wantUntilMs;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (applyFov) event.setFOV(CAPTURE_FOV);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (capturing || PeriscopeFeedCapture.isCapturing() || MissileChaseFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing() || WingmanEoFeedCapture.isCapturing()) return;
        if (MissileChaseCamController.isActive()) return;
        // 全屏卫星 RTS 已是实景镜头，不必再离屏抓（墙屏/GUI 仍可抓）
        if (DesignatorRtsHudRenderer.rtsModeActive
                && !(Minecraft.getInstance().screen instanceof CoordinateDesignatorScreen)) {
            return;
        }
        if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) return;
        if (!isWantActive()) return;

        long now = System.currentTimeMillis();
        if (now - lastCaptureMs < CAPTURE_INTERVAL_MS) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null) return;
        Vec3 focus = wantFocus;
        if (focus == null) return;

        if (!com.yourname.radaraddon.client.eo.EoSubviewBudget.claim("designator",0)) return;
        lastCaptureMs = now;
        try { capture(mc, focus, event.renderTickTime); } finally { com.yourname.radaraddon.client.eo.EoSubviewBudget.finish(); }
    }

    private static void capture(Minecraft mc, Vec3 focus, float partial) {
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) return;
        // 镜头尖端：目标上空；实体原点会再下移 LENS_EYE
        Vec3 camTip = new Vec3(focus.x, focus.y + CAM_ALT, focus.z);
        // 与 DesignatorRtsController.camYaw=-180 一致：俯视北上
        float yaw = -180f;
        float pitch = 90f; // 竖直向下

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

            FeedCaptureEyeFix.beginCapture(mc, "vls");
            camEntity.snapTo(camTip, yaw, pitch);
            mc.setCameraEntity(camEntity);
            mc.options.hideGui = true;
            FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
            forcePose(mc, camTip, yaw, pitch);

            int vw = Math.max(main.viewWidth, gl.winW);
            int vh = Math.max(main.viewHeight, gl.winH);
            main.bindWrite(true);
            RenderSystem.viewport(0, 0, vw, vh);
            RenderSystem.clearColor(0.05f, 0.08f, 0.12f, 1f);
            RenderSystem.clear(16640, Minecraft.ON_OSX);
            forcePose(mc, camTip, yaw, pitch);
            mc.gameRenderer.renderLevel(partial, System.nanoTime(), new PoseStack());

            RenderTarget after = mc.getMainRenderTarget() != null ? mc.getMainRenderTarget() : main;
            blitToFeed(after);
            hasFrame = true;
            frameId++;
        } catch (Throwable t) {
            System.err.println("[radaraddon] vls sat feed: " + t.getMessage());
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

    /** GUI 地图区：有帧则画实景，否则坐标板 */
    public static void draw(GuiGraphics g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) {
            int bg = 0xFF041018;
            g.fill(x, y, x + w, y + h, bg);
            Vec3 f = wantFocus;
            if (f == null || !isWantActive()) {
                g.drawString(mc.font, "SAT OFF", x + 6, y + h / 2 - 4, 0xFF668899, false);
                return;
            }
            g.drawString(mc.font, "MAP LOCK", x + 6, y + 6, 0xFF66CCFF, false);
            g.drawString(mc.font, String.format("X %.0f", f.x), x + 6, y + 18, 0xFF88CCAA, false);
            g.drawString(mc.font, String.format("Z %.0f", f.z), x + 6, y + 28, 0xFF88CCAA, false);
            return;
        }
        if (hasFrame() && textureRegistered) {
            blitFeedFlipped(g, x, y, w, h);
            return;
        }
        int bg = 0xFF041018;
        g.fill(x, y, x + w, y + h, bg);
        Vec3 f = wantFocus;
        if (f == null || !isWantActive()) {
            g.drawString(mc.font, "SAT OFF", x + 6, y + h / 2 - 4, 0xFF668899, false);
            return;
        }
        String msg = OptClientSettings.quality() == OptClientSettings.Quality.OFF
                ? "GPU OFF" : "ACQUIRING…";
        g.drawString(mc.font, msg, x + 6, y + 6, 0xFF66CCFF, false);
        g.drawString(mc.font, String.format("X %.0f", f.x), x + 6, y + 18, 0xFF88CCAA, false);
        g.drawString(mc.font, String.format("Z %.0f", f.z), x + 6, y + 28, 0xFF88CCAA, false);
        g.drawString(mc.font, String.format("Y+%.0f", CAM_ALT), x + 6, y + 38, 0xFFFFEE88, false);
        int cx = x + w / 2;
        int cy = y + h / 2;
        g.fill(cx - 8, cy, cx + 9, cy + 1, 0xAAFFFFFF);
        g.fill(cx, cy - 6, cx + 1, cy + 7, 0xAAFFFFFF);
    }

    private static void blitFeedFlipped(GuiGraphics g, int x, int y, int w, int h) {
        com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(g, TEX, x, y, w, h, 0f, 1f, 1f, 0f);
        com.yourname.radaraddon.client.GuiShaderSafeMesh.restoreAfterGuiMesh();
    }

    @SubscribeEvent
    public static void onMovementInput(net.minecraftforge.client.event.MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player) return;
        if (mc.screen instanceof CoordinateDesignatorScreen) {
            event.getInput().shiftKeyDown = false;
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
