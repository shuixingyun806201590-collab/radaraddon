package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.TrackingRadarScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** Tracking radar's low-rate optical feed. The texture is populated before the HUD. */
public final class FcrBarrelFeedCapture {
    private static final boolean HARD_PIPE = ModList.get().isLoaded("oculus") || ModList.get().isLoaded("iris");
    public static final int FEED_W = HARD_PIPE ? 256 : 320;
    public static final int FEED_H = HARD_PIPE ? 144 : 180;
    private static final long CAPTURE_INTERVAL_MS = HARD_PIPE ? 900 : 350;
    private static final ResourceLocation TEX = new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/fcr_barrel_feed");
    private static final FixedFeedBuffer FEED = new FixedFeedBuffer(TEX, FEED_W, FEED_H);

    private static ClientLevel world;
    private static BlockPos wantMount;
    private static Vec3 wantTip;
    private static float wantYaw, wantPitch;
    private static long wantUntilMs, lastCaptureMs, generation;

    private FcrBarrelFeedCapture() {}

    public static boolean isCapturing() { return FixedFeedCapture.isCapturing(true); }
    public static boolean hasFrame() { return FEED.valid() && isWantActive(); }
    public static int colorTextureId() { return FEED.colorId(); }
    public static void request(@Nullable BlockPos mount, @Nullable FcrBarrelPose pose) {
        if (mount == null || pose == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (world != level || !mount.equals(wantMount)) {
            world = level;
            generation++;
            lastCaptureMs = 0;
            FEED.invalidate();
        }
        wantMount = mount.immutable();
        wantTip = pose.tip();
        wantYaw = pose.yawDeg();
        wantPitch = pose.pitchDeg();
        wantUntilMs = System.currentTimeMillis() + Math.max(700, CAPTURE_INTERVAL_MS + 200);
    }

    public static void clear() {
        wantMount = null;
        wantTip = null;
        world = null;
        wantUntilMs = 0;
        generation++;
        FEED.invalidate();
    }

    public static boolean isWantActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen instanceof TrackingRadarScreen && world == mc.level && wantMount != null && wantTip != null
                && System.currentTimeMillis() <= wantUntilMs;
    }

    static FixedFeedPose due(long now) {
        if (!isWantActive() || now-lastCaptureMs < CAPTURE_INTERVAL_MS) return null;
        return new FixedFeedPose(true, generation, wantTip, wantYaw, wantPitch, 52f);
    }

    static boolean wants(FixedFeedPose request) { return request.generation() == generation && isWantActive(); }

    static void receive(RenderTarget main) {
        FEED.copy(main);
        lastCaptureMs = System.currentTimeMillis();
    }

    static void reset() { clear(); FEED.releaseTarget(); }

    /** 画炮管画面 + 简易光学十字 */
    public static void draw(GuiGraphics g, int x, int y, int w, int h, boolean canCapture) {
        Minecraft mc = Minecraft.getInstance();
        if (canCapture && hasFrame()) {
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

}
