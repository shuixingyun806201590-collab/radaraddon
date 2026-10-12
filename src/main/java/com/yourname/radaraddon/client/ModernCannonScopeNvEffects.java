package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 现代炮镜微光夜视：自有 PostChain，不碰 FLIR / FAR_MESH。
 */
@OnlyIn(Dist.CLIENT)
public final class ModernCannonScopeNvEffects {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final ResourceLocation NV_POST =
            new ResourceLocation(RadarAddonMod.MOD_ID, "shaders/post/nv.json");

    private static PostChain nvChain;
    private static int chainW = -1;
    private static int chainH = -1;
    private static boolean chainFailed;

    private ModernCannonScopeNvEffects() {}

    public static boolean isNvActive() {
        return CannonScopeClientController.isActive
                && CannonScopeClientController.isModern()
                && CannonScopeClientController.modernViewMode() == CannonScopeClientController.VIEW_NV;
    }

    public static void onNvChanged(boolean enabled) {
        if (!enabled) destroyChain();
    }

    private static void destroyChain() {
        if (nvChain != null) {
            try {
                nvChain.close();
            } catch (Exception ignored) {
            }
        }
        nvChain = null;
        chainW = -1;
        chainH = -1;
    }

    private static void ensureChain() {
        if (nvChain != null || chainFailed) return;
        try {
            nvChain = new PostChain(
                    mc.getTextureManager(),
                    mc.getResourceManager(),
                    mc.getMainRenderTarget(),
                    NV_POST);
            chainW = mc.getWindow().getWidth();
            chainH = mc.getWindow().getHeight();
            nvChain.resize(chainW, chainH);
        } catch (Exception e) {
            chainFailed = true;
            nvChain = null;
            RadarAddonMod.LOGGER.warn("[ModernScope NV] PostChain failed: {}", e.toString());
        }
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (!isNvActive()) {
            if (nvChain != null) destroyChain();
            return;
        }
        if (ShaderPipelineCompat.packInUse()) {
            if (nvChain != null) destroyChain();
            return;
        }
        ensureChain();
        if (nvChain == null) return;
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w != chainW || h != chainH) {
            chainW = w;
            chainH = h;
            try {
                nvChain.resize(w, h);
            } catch (Exception ignored) {
            }
        }
        try {
            nvChain.process(event.getPartialTick());
        } catch (Exception e) {
            destroyChain();
            chainFailed = true;
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!isNvActive()) return;
        event.setRed(0.02f);
        event.setGreen(0.12f);
        event.setBlue(0.03f);
    }
}
