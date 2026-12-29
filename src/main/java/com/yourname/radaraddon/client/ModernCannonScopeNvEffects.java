package com.yourname.radaraddon.client;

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

    private static final WorldOpticPass PASS = new WorldOpticPass("nv");

    private ModernCannonScopeNvEffects() {}

    /** Thermal channels use the existing modern-sight surface mask, never the low-light green pass. */
    static int tankThermalChannel() {
        if (!com.yourname.radaraddon.tank.client.TankSeatClient.scoped() || CameraOwnership.feedCapturing()) return 0;
        return com.yourname.radaraddon.tank.client.TankSeatClient.channel();
    }

    public static boolean isNvActive() {
        return CannonScopeClientController.isActive
                && CannonScopeClientController.isModern()
                && CannonScopeClientController.modernViewMode() == CannonScopeClientController.VIEW_NV;
    }

    public static void onNvChanged(boolean enabled) {
        if (!enabled) PASS.reset();
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && !ShaderPipelineCompat.packInUse()) {
            render(event.getPartialTick());
        }
    }

    public static void render(float partialTick) {
        PASS.render(isNvActive(), partialTick);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!isNvActive()) return;
        event.setRed(0.02f);
        event.setGreen(0.12f);
        event.setBlue(0.03f);
    }
}
