package com.yourname.radaraddon.client;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 挂架投弹客户端慢低头；与 {@link BombDropSafe} 拆开以免专用服 DistCleaner 加载 ClientLevel。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BombDropSafeClient {

    private BombDropSafeClient() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        BombDropSafe.tickSoftTip(mc.level);
    }
}
