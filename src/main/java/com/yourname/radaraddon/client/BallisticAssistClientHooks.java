package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.BallisticAssistHudPacket;

/** 弹道 HUD 包客户端入口；由 packet 反射调用，避免专用服加载 Gui 类。 */
public final class BallisticAssistClientHooks {

    private BallisticAssistClientHooks() {}

    public static void apply(BallisticAssistHudPacket pkt) {
        BallisticAssistHud.apply(pkt);
    }
}
