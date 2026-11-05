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
        invokeStatic("com.yourname.radaraddon.client.RackReleaseVisualClient", "clear");
        invokeStatic("com.yourname.radaraddon.client.display.SensorFeedCache", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.ThreatDesktop", "clearAllSessions");
        invokeStatic("com.yourname.radaraddon.client.display.PeriscopeFeedCapture", "clearAllForDisconnect");
        invokeStatic("com.yourname.radaraddon.client.MissileChaseCamController", "exit");
        invokeStatic("com.yourname.radaraddon.client.LaserPodClientController", "forceExitFromServer");
        invokeStatic("com.yourname.radaraddon.client.hmd.AamWarmupClient", "reset");
        invokeStatic("com.yourname.radaraddon.client.RadarSightRenderer", "forgetAll");
        invokeStatic("com.yourname.radaraddon.client.RadarFeedFxRenderer", "forgetAll");
        // 俯视/RTS 模式：只清本地，不发包（否则重连后每帧 setPos 到旧坐标劫持玩家）
        invokeStatic("com.yourname.radaraddon.client.CarrierTacticalController", "resetForDisconnect");
        invokeStatic("com.yourname.radaraddon.client.screen.RtsCameraController", "resetForDisconnect");
        invokeStatic("com.yourname.radaraddon.client.DesignatorRtsController", "resetForDisconnect");
        invokeStatic("com.yourname.radaraddon.client.NukeSpectacleRenderer", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.AesaBeamRenderer", "forgetAll");
        invokeStatic("com.yourname.radaraddon.client.AirborneRadarAudio", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.RadioNetClient", "clear");
        // BlockPos 键缓存：新存档同坐标会串数据
        invokeStatic("com.yourname.radaraddon.client.display.PpiReplayBuffer", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.PpiTrailStore", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.SonarPpiPainter", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.FcrSaWallPainter", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.AirbornePpiPainter", "clearAll");
        invokeStatic("com.yourname.radaraddon.client.display.DisplayTexturePool", "clearAll");
    }

    private static void invokeStatic(String cn, String method) {
        try {
            Class<?> c = Class.forName(cn, true, ClientDisconnectGuard.class.getClassLoader());
            c.getMethod(method).invoke(null);
        } catch (Throwable ignored) {
        }
    }
}
