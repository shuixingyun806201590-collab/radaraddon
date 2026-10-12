package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 断线/退档时方块 GUI 还开着：下一帧仍会 render，此时再解析新类会 ClassNotFound。
 * EventBus 订阅者禁止硬引用其它 radaraddon 类（ModuleClassLoader CNF，jar 里有也会炸）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientDisconnectGuard {

    private ClientDisconnectGuard() {}

    public static boolean sessionGone() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null || mc.player == null || mc.getConnection() == null;
    }

    /** @return true if the caller should skip rendering */
    public static boolean closeIfSessionGone() {
        if (!sessionGone()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) mc.setScreen(null);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        try {
            Minecraft mc = Minecraft.getInstance();
            Screen s = mc.screen;
            if (s != null && s.getClass().getName().startsWith("com.yourname.radaraddon.")) {
                mc.setScreen(null);
            }
        } catch (Throwable ignored) {
        }
        invokeStatic("com.yourname.radaraddon.client.display.SearchPpiPainter", "forgetAll");
        invokeStatic("com.yourname.radaraddon.client.display.SensorFeedCache", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.ThreatDesktop", "clearAllSessions");
        invokeStatic("com.yourname.radaraddon.client.display.PeriscopeFeedCapture", "clearAllForDisconnect");
        invokeStatic("com.yourname.radaraddon.client.MissileChaseCamController", "exit");
        invokeStatic("com.yourname.radaraddon.client.LaserPodClientController", "forceExitFromServer");
        invokeStatic("com.yourname.radaraddon.client.hmd.AamWarmupClient", "reset");
        invokeStatic("com.yourname.radaraddon.client.RadarSightRenderer", "forgetAll");
        invokeStatic("com.yourname.radaraddon.client.RadarFeedFxRenderer", "forgetAll");
    }

    private static void invokeStatic(String cn, String method) {
        try {
            Class<?> c = Class.forName(cn, true, ClientDisconnectGuard.class.getClassLoader());
            c.getMethod(method).invoke(null);
        } catch (Throwable ignored) {
        }
    }
}
