package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.MiluHoldSnapPacket;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端米露挂起状态。顶层类，禁止做成 Screen / Overlay 内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MiluHoldClient {

    private static byte state = MiluHoldSnapPacket.IDLE;
    private static long hotAtGameTime;

    private MiluHoldClient() {}

    public static void apply(MiluHoldSnapPacket pkt) {
        byte next = pkt == null ? MiluHoldSnapPacket.IDLE : pkt.state;
        if (next == MiluHoldSnapPacket.HOT && state != MiluHoldSnapPacket.HOT) {
            Minecraft mc = Minecraft.getInstance();
            hotAtGameTime = mc.level == null ? 0L : mc.level.getGameTime();
        }
        if (next != MiluHoldSnapPacket.HOT) {
            hotAtGameTime = 0L;
        }
        state = next;
    }

    public static byte state() {
        return state;
    }

    public static boolean holding() {
        return state == MiluHoldSnapPacket.HOLD;
    }

    public static boolean hot() {
        return state == MiluHoldSnapPacket.HOT;
    }

    public static int inboundSecondsLeft() {
        if (!hot()) return 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return MiluStrikeOps.INBOUND_SECONDS;
        long leftTicks = (long) (20 * MiluStrikeOps.INBOUND_SECONDS) - (mc.level.getGameTime() - hotAtGameTime);
        if (leftTicks <= 0L) return 0;
        return (int) ((leftTicks + 19L) / 20L);
    }

    public static String hudLine() {
        if (holding()) {
            return "场外支援待命 · 地图右键「开始打击」或激光左键";
        }
        if (hot()) {
            int s = inboundSecondsLeft();
            return s > 0 ? ("场外来袭 · " + s + " 秒") : "场外来袭中";
        }
        return null;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = MiluHoldSnapPacket.IDLE;
        hotAtGameTime = 0L;
    }
}
