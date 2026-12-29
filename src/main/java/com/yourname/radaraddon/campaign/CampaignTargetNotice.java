package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Use the existing signed kind byte. -1 remains the non-campaign AI fallback. */
public final class CampaignTargetNotice {
    private CampaignTargetNotice() {}
    private static final String[] NAMES = {"指挥雷达掩体", "油料储罐区", "弹药掩体库", "供电与配电站", "维修营区", "公路补给点", "大型支援运输机"};
    static final int SUPPORT = 6;
    public static String label(int kind) {
        int target = -2 - kind;
        return target >= 0 && target < NAMES.length ? NAMES[target] : null;
    }
    public static byte kind(int target) { return (byte)(-2 - target); }
    public static void send(ServerLevel level, UUID owner, int target) {
        if (owner == null || target < 0 || target >= NAMES.length) return;
        var p = level.getServer().getPlayerList().getPlayer(owner);
        if (p != null) CampaignNetwork.sendKill(p, new CampaignKillPacket(kind(target),
                (byte)(target == SUPPORT ? 2 : 4), false, 0, 0));
    }
}
