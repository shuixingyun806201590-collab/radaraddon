package com.yourname.radaraddon.client.bombsight;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.WorldOpticPass;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Norden bombsight field glass grade. The reticle and instruments are drawn afterwards. */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenSightEffects {
    private static final WorldOpticPass PASS = new WorldOpticPass("norden_field");

    private NordenSightEffects() {}

    public static void destroy() { PASS.reset(); }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && !ShaderPipelineCompat.packInUse()) {
            render(event.getPartialTick());
        }
    }

    public static void render(float partialTick) {
        PASS.render(NordenSightClient.isActive(), partialTick);
    }
}
