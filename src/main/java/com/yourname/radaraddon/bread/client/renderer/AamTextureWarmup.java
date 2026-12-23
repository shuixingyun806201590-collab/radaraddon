package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Decode the two small body textures ahead of first use, without a model, FBO or world reference. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class AamTextureWarmup {
    private AamTextureWarmup() {}
    private static int ticks;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (ticks >= 30 || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (++ticks == 15 || ticks == 30) {
            mc.getTextureManager().preload(ticks == 15 ? Closemissile1tansheRenderer.texture
                    : Farmissile1tansheRenderer.texture, Util.backgroundExecutor());
        }
    }
}
