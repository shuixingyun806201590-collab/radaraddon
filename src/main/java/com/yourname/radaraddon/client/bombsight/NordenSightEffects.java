package com.yourname.radaraddon.client.bombsight;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * NB-1 bombsight picture grade (user 11-02 picked look A, "战地实物"): own PostChain {@code shaders/post/norden_field.json} on the
 * world image while the sight is open (warm cast, lower saturation, fine grain). Same pattern as ModernCannonScopeNvEffects: own
 * chain, AFTER_LEVEL, skipped under a shader pack, torn down when the sight closes. Top-level class (EventBus subscriber).
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenSightEffects {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final ResourceLocation POST = new ResourceLocation(RadarAddonMod.MOD_ID, "shaders/post/norden_field.json");
    private static PostChain chain;
    private static int chainW = -1, chainH = -1;
    private static boolean failed;

    private NordenSightEffects() {}

    static void destroy() {
        if (chain != null) {
            try {
                chain.close();
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.debug("[NordenSight] post chain close", e);
            }
        }
        chain = null;
        chainW = chainH = -1;
    }

    private static void ensure() {
        if (chain != null || failed) return;
        try {
            chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), POST);
            chainW = mc.getWindow().getWidth();
            chainH = mc.getWindow().getHeight();
            chain.resize(chainW, chainH);
        } catch (Exception e) {
            failed = true;
            chain = null;
            RadarAddonMod.LOGGER.warn("[NordenSight] post chain failed, sight shows the plain world: {}", e.toString());
        }
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (!NordenSightClient.isActive() || ShaderPipelineCompat.packInUse()) {
            if (chain != null) destroy();
            return;
        }
        ensure();
        if (chain == null) return;
        int w = mc.getWindow().getWidth(), h = mc.getWindow().getHeight();
        if (w != chainW || h != chainH) {
            chainW = w;
            chainH = h;
            chain.resize(w, h);
        }
        try {
            chain.process(event.getPartialTick());
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[NordenSight] post chain process failed: {}", e.toString());
            destroy();
            failed = true;
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }
}
