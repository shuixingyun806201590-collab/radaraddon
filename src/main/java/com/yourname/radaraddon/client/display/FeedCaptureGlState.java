package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 抓帧 GL 还原 + 主缓冲尺寸自愈。
 * <p>
 * 离屏 {@code renderLevel}（尤其光影）可能把主 RT / viewport 弄歪，
 * 表现为黑屏、缩窗、丢目标后画面被拉扯缩小。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class FeedCaptureGlState {

    private static final Logger LOG = LoggerFactory.getLogger("radaraddon/gl");
    private static long lastRepairLogMs;

    private FeedCaptureGlState() {}

    public static FeedCaptureSnapshot push(Minecraft mc) {
        int winW = 1;
        int winH = 1;
        try {
            winW = Math.max(1, mc.getWindow().getWidth());
            winH = Math.max(1, mc.getWindow().getHeight());
        } catch (Throwable ignored) {}
        int mainW = winW, mainH = winH, viewW = winW, viewH = winH;
        RenderTarget main = mc.getMainRenderTarget();
        if (main != null) {
            mainW = Math.max(1, main.width);
            mainH = Math.max(1, main.height);
            viewW = Math.max(1, main.viewWidth);
            viewH = Math.max(1, main.viewHeight);
        }
        return new FeedCaptureSnapshot(winW, winH, mainW, mainH, viewW, viewH);
    }

    public static void afterAuxTargetTouch(Minecraft mc) {
        forceFullRestore(mc);
    }

    /**
     * 抓帧结束把主 RT 钉回去。光影下禁止绑 FBO 0、禁止按窗口 resize（会拆掉 BSL deferred）。
     */
    public static void forceFullRestore(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) return;
        if (ShaderPipelineCompat.packInUse()) {
            ShaderPipelineCompat.restoreAfterOffscreen(mc);
            return;
        }
        int winW;
        int winH;
        try {
            winW = Math.max(1, mc.getWindow().getWidth());
            winH = Math.max(1, mc.getWindow().getHeight());
        } catch (Throwable t) {
            return;
        }
        if (winW < 64 || winH < 64) return;

        RenderTarget main = mc.getMainRenderTarget();
        if (main != null) {
            boolean sizeBad = Math.abs(main.width - winW) > 1 || Math.abs(main.height - winH) > 1;
            boolean viewBad = Math.abs(main.viewWidth - winW) > 1 || Math.abs(main.viewHeight - winH) > 1;
            if (sizeBad) {
                try {
                    long now = System.currentTimeMillis();
                    if (now - lastRepairLogMs > 800L) {
                        lastRepairLogMs = now;
                        LOG.warn("[radaraddon/gl] force resize main {}x{} -> {}x{}",
                                main.width, main.height, winW, winH);
                    }
                    main.resize(winW, winH, Minecraft.ON_OSX);
                } catch (Throwable t) {
                    LOG.warn("[radaraddon/gl] force resize failed: {}", t.toString());
                }
            } else if (viewBad) {
                main.viewWidth = winW;
                main.viewHeight = winH;
            }
            try {
                main.bindWrite(true);
            } catch (Throwable ignored) {}
        }

        try {
            RenderSystem.viewport(0, 0, winW, winH);
        } catch (Throwable ignored) {}

        if (main != null) {
            try {
                main.bindWrite(true);
            } catch (Throwable ignored) {}
        }
        ShaderPipelineCompat.restoreGl(true);
    }

    public static boolean repairMainIfShrunk(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) return false;
        if (ShaderPipelineCompat.packInUse()) return false;
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null) return false;
        int winW = Math.max(1, mc.getWindow().getWidth());
        int winH = Math.max(1, mc.getWindow().getHeight());
        boolean bad = Math.abs(main.width - winW) > 1 || Math.abs(main.height - winH) > 1
                || Math.abs(main.viewWidth - winW) > 1 || Math.abs(main.viewHeight - winH) > 1;
        if (!bad) {
            try {
                RenderSystem.viewport(0, 0, winW, winH);
                main.bindWrite(true);
            } catch (Throwable ignored) {}
            return false;
        }
        forceFullRestore(mc);
        return true;
    }

    public static void restore(Minecraft mc, @Nullable FeedCaptureSnapshot snap) {
        forceFullRestore(mc);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ShaderPipelineCompat.packInUse()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (MissileChaseFeedCapture.isCapturing()
                || DesignatorFeedCapture.isCapturing()
                || PeriscopeFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.PeekCamClient.isCapturing()) {
            return;
        }
        // Size check only: the viewport is pinned every frame at render-tick start and vanilla binds the main target before each frame,
        // so rebinding it here 20 times a second when nothing was wrong bought nothing (hitch 10-25: 5 % of this mod's client samples).
        if (mainShrunk(mc)) forceFullRestore(mc);
    }

    /** The main target no longer matches the window (a capture left it shrunk). */
    static boolean mainShrunk(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) return false;
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null) return false;
        int winW = Math.max(1, mc.getWindow().getWidth()), winH = Math.max(1, mc.getWindow().getHeight());
        return Math.abs(main.width - winW) > 1 || Math.abs(main.height - winH) > 1
                || Math.abs(main.viewWidth - winW) > 1 || Math.abs(main.viewHeight - winH) > 1;
    }

    /** 每帧绘制前再钉一次，吃掉丢目标瞬间的缩窗 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTickStart(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (ShaderPipelineCompat.packInUse()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (MissileChaseFeedCapture.isCapturing()
                || DesignatorFeedCapture.isCapturing()
                || PeriscopeFeedCapture.isCapturing()
                || FcrBarrelFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.PeekCamClient.isCapturing()) {
            return;
        }
        try {
            int winW = mc.getWindow().getWidth();
            int winH = mc.getWindow().getHeight();
            if (winW < 64 || winH < 64) return;
            RenderTarget main = mc.getMainRenderTarget();
            if (main != null && (Math.abs(main.viewWidth - winW) > 1 || Math.abs(main.viewHeight - winH) > 1
                    || Math.abs(main.width - winW) > 1 || Math.abs(main.height - winH) > 1)) {
                forceFullRestore(mc);
            } else {
                RenderSystem.viewport(0, 0, winW, winH);
            }
        } catch (Throwable ignored) {}
    }
}
