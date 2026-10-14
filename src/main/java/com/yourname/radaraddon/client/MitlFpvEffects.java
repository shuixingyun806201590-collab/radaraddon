package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * MITL 弹头 FPV：灰度 + 桶形 + 扫描线（自有 PostChain，不碰 FLIR / FAR_MESH）。
 */
@OnlyIn(Dist.CLIENT)
public final class MitlFpvEffects {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final ResourceLocation FPV_POST =
            new ResourceLocation(RadarAddonMod.MOD_ID, "shaders/post/fpv.json");

    private static PostChain chain;
    private static int chainW = -1;
    private static int chainH = -1;
    private static boolean failed;
    private static boolean logged;

    private MitlFpvEffects() {}

    public static void onSessionChanged(boolean enabled) {
        if (!enabled) destroy();
    }

    private static void destroy() {
        if (chain != null) {
            try {
                chain.close();
            } catch (Exception ignored) {
            }
        }
        chain = null;
        chainW = -1;
        chainH = -1;
    }

    private static void ensure() {
        if (chain != null || failed) return;
        try {
            chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(),
                    mc.getMainRenderTarget(), FPV_POST);
            chainW = mc.getWindow().getWidth();
            chainH = mc.getWindow().getHeight();
            chain.resize(chainW, chainH);
        } catch (Exception e) {
            failed = true;
            chain = null;
            if (!logged) {
                logged = true;
                RadarAddonMod.LOGGER.warn("[MITL FPV] PostChain failed: {}", e.toString());
            }
        }
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (MissileChaseCamController.isThermalSeeker()) return;
        boolean want = MissileChaseCamController.isMitlSteer() || MissileChaseCamController.isNoSignal();
        if (!want) {
            if (chain != null) destroy();
            return;
        }
        ensure();
        if (chain == null) return;
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w != chainW || h != chainH) {
            chainW = w;
            chainH = h;
            try {
                chain.resize(w, h);
            } catch (Exception ignored) {
            }
        }
        try {
            chain.process(event.getPartialTick());
        } catch (Exception e) {
            destroy();
            failed = true;
        } finally {
            restore();
        }
    }

    private static void restore() {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        mc.getMainRenderTarget().bindWrite(false);
    }
}
