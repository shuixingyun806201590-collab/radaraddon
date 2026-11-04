package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.radar.AirTargetRule;
import net.minecraft.core.BlockPos;

/**
 * AIR-GND-1（用户 11-04 裁决）：把驾驶员 HUD 当前选中挂架的类别（空空弹 / 其他 / 未选）告诉服务端座舱雷达。
 * 选中空空弹时服务端只认空中目标；换成反舰/对地武器就恢复改前画面与锁定。变化即发，另每 2 秒重发一次（服务端只存内存）。
 * 顶层类，勿写内部类型。
 */
public final class HudWeaponClassSync {
    public static final long RESEND_MS = 2000L;
    private static BlockPos lastPos;
    private static int lastClass = -1;
    private static long lastSentMs;

    private HudWeaponClassSync() {}

    /** HudRadarScope.render 每帧调用。 */
    public static void tick(BlockPos radarPos) {
        if (radarPos == null) return;
        AirbornePylonSnap p = HudRadarScope.selectedPylon(radarPos);
        int cls = AirTargetRule.weaponClass(p != null, p != null && p.aamFamily());
        long now = System.currentTimeMillis();
        if (cls == lastClass && radarPos.equals(lastPos) && now - lastSentMs < RESEND_MS) return;
        lastClass = cls;
        lastPos = radarPos.immutable();
        lastSentMs = now;
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "WPN", cls, 0f, true));
    }
}
