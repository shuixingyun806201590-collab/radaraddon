package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Mod-bus registration of the on-board ECS HUD overlay. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class Ecs2HudEvents {
    private Ecs2HudEvents() {}

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("ecs2_hud", (gui, g, partial, w, h) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
            Ecs2HudPaint.render(g, mc.font, w, h, Ecs2ClientState.freshHud(), mc.player.getYRot(),
                    Ecs2Keys.CONFIRM_ALL.getTranslatedKeyMessage().getString(), System.currentTimeMillis());
        });
    }
}
