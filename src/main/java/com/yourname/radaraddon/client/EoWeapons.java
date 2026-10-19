package com.yourname.radaraddon.client;

import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.network.LaserPodSelectRackPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * 光电进镜武器站：64 槽选择 + 弹种开火许可（客户端 HUD / 滚轮）。
 */
public final class EoWeapons {

    private EoWeapons() {}

    public static int cycleRack(int selected, int size, double scrollDelta) {
        if (size <= 0) return 0;
        int dir = scrollDelta > 0 ? -1 : 1;
        return (selected + dir + size) % size;
    }

    public static void sendSelect(BlockPos podPos, int slot, int size) {
        if (podPos == null || size <= 0) return;
        int s = Mth.clamp(slot, 0, Math.min(size, LaserPodRackScan.FCR_MAX_SLOTS) - 1);
        RadarAddonNetwork.sendToServer(new LaserPodSelectRackPacket(podPos, s));
    }

    /** HUD ready lamp follows the server's verdict (EoStatePacket.fireReady), never a client-side lasing/lock guess. */
    public static boolean canFireSelected(List<LaserPodRackEntry> slots, int selected) {
        if (slots == null || selected < 0 || selected >= slots.size() || !slots.get(selected).loaded()) return false;
        var state = com.yourname.radaraddon.client.eo.EoClientSession.state();
        return state != null && state.fireReady;
    }

    public static double tofSpeedSelected(List<LaserPodRackEntry> slots, int selected) {
        if (slots == null || selected < 0 || selected >= slots.size()) return 80.0;
        return EoOptics.tofSpeed(slots.get(selected).kind());
    }
}
