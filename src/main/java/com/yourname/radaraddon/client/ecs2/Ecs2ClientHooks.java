package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.ecs2.Ecs2FramePacket;
import com.yourname.radaraddon.ecs2.Ecs2HudPacket;

/** Reflection target of {@code Ecs2Network.CLIENT_HOOKS} (dedicated server never loads it). */
public final class Ecs2ClientHooks {
    private Ecs2ClientHooks() {}

    public static void onFrame(Ecs2FramePacket p) {
        Ecs2ClientState.frame(p.console, p.frame);
    }

    public static void onHud(Ecs2HudPacket p) {
        Ecs2ClientState.hud(p.console, p.hud);
    }
}
