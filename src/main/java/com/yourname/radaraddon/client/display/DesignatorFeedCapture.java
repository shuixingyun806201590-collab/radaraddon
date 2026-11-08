package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.screen.CoordinateDesignatorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/** A north-up satellite image for target panels and wall displays. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DesignatorFeedCapture {
    public static final int FEED_W = 320, FEED_H = 320;
    public static final double CAM_ALT = 200;
    private static final long CAPTURE_INTERVAL_MS = 500;
    private static final ResourceLocation TEX = new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/designator_rts_feed");
    private static final FixedFeedBuffer FEED = new FixedFeedBuffer(TEX, FEED_W, FEED_H);
    private static Vec3 wantFocus;
    private static ClientLevel world;
    private static boolean wall;
    private static long wantUntilMs, lastCaptureMs, frameId, generation;
    private static int frameAltitude;

    private DesignatorFeedCapture() {}
    public static boolean isCapturing() { return FixedFeedCapture.isCapturing(false); }
    public static boolean hasFrame() { return FEED.valid() && isWantActive() && frameAltitude == cameraAltitude(); }
    public static long frameId() { return frameId; }
    public static int colorTextureId() { return FEED.colorId(); }
    public static ResourceLocation textureLocation() { return TEX; }
    @Nullable public static Vec3 wantFocus() { return wantFocus; }

    public static int cameraAltitude() {
        return FixedFeedPose.designatorAltitude(ShaderPipelineCompat.packInUse(),
                Minecraft.getInstance().options.getEffectiveRenderDistance());
    }

    public static void request(@Nullable Vec3 focus) { request(focus, false); }
    public static void requestWall(@Nullable Vec3 focus) { request(focus, true); }

    private static void request(@Nullable Vec3 focus, boolean forWall) {
        Minecraft mc = Minecraft.getInstance();
        if (focus == null || focus.lengthSqr() <= 0 || mc.level == null || isCapturing()) return;
        // Walls behind an open targeting panel cannot steal its camera.
        if (forWall ? mc.screen != null : !(mc.screen instanceof CoordinateDesignatorScreen)) return;
        if (world != mc.level || forWall != wall || wantFocus == null || wantFocus.distanceToSqr(focus) > 64*64) {
            generation++;
            FEED.invalidate();
            lastCaptureMs = 0;
        }
        world = mc.level;
        wall = forWall;
        wantFocus = focus;
        wantUntilMs = System.currentTimeMillis() + 900;
    }

    public static void clear() {
        wantFocus = null;
        world = null;
        wantUntilMs = 0;
        generation++;
        FEED.invalidate();
    }

    public static boolean isWantActive() {
        Minecraft mc = Minecraft.getInstance();
        return wantFocus != null && world == mc.level && System.currentTimeMillis() <= wantUntilMs
                && (wall ? mc.screen == null : mc.screen instanceof CoordinateDesignatorScreen);
    }

    static FixedFeedPose due(long now) {
        if (!isWantActive() || now-lastCaptureMs < CAPTURE_INTERVAL_MS) return null;
        return FixedFeedPose.satellite(generation, wantFocus, ShaderPipelineCompat.packInUse(),
                Minecraft.getInstance().options.getEffectiveRenderDistance());
    }

    static boolean wants(FixedFeedPose request) { return request.generation() == generation && isWantActive(); }

    static void receive(RenderTarget main) {
        FEED.copy(main);
        frameAltitude = cameraAltitude();
        lastCaptureMs = System.currentTimeMillis();
        frameId++;
    }

    static void reset() { clear(); FEED.releaseTarget(); }

    /** GUI 地图区：有帧则画实景，否则坐标板 */
    public static void draw(GuiGraphics g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (hasFrame()) {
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
        g.drawString(mc.font, "Y+" + cameraAltitude(), x + 6, y + 38, 0xFFFFEE88, false);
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

}
