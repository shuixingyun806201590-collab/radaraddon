package com.yourname.radaraddon.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Greyscale and scan lines in the live MITL camera. The no-signal HUD is drawn later. */
@OnlyIn(Dist.CLIENT)
public final class MitlFpvEffects {
    private static final WorldOpticPass PASS = new WorldOpticPass("fpv");

    private MitlFpvEffects() {}

    public static void onSessionChanged(boolean enabled) {
        if (!enabled) PASS.reset();
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && !ShaderPipelineCompat.packInUse()) {
            render(event.getPartialTick());
        }
    }

    public static void render(float partialTick) {
        boolean active = !MissileChaseCamController.isThermalSeeker()
                && (MissileChaseCamController.isMitlSteer() || MissileChaseCamController.isNoSignal());
        PASS.render(active, partialTick);
    }
}
