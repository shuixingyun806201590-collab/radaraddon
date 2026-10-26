package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.ecs2.Ecs2FramePacket;
import com.yourname.radaraddon.ecs2.Ecs2Hud;
import com.yourname.radaraddon.ecs2.Ecs2HudPacket;
import com.yourname.radaraddon.ecs2.EcsHudCue;
import com.yourname.radaraddon.ecs2.EcsHudCues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

/** Reflection target of {@code Ecs2Network.CLIENT_HOOKS} (dedicated server never loads it). */
public final class Ecs2ClientHooks {
    private static long lastTerminalMs;

    private Ecs2ClientHooks() {}

    public static void onFrame(Ecs2FramePacket p) {
        Ecs2ClientState.frame(p.console, p.frame);
    }

    /** Graded tones reuse existing sounds: RWR missile warning, RWR lock (terminal, every 2 s), radio key, APS ready chime. */
    public static void onHud(Ecs2HudPacket p) {
        Ecs2Hud prev = p.console.equals(Ecs2ClientState.hudConsole()) ? Ecs2ClientState.freshHud() : null;
        Ecs2ClientState.hud(p.console, p.hud);
        long now = System.currentTimeMillis();
        boolean repeat = now - lastTerminalMs > 2000;
        for (EcsHudCue cue : EcsHudCues.between(prev, p.hud, repeat)) {
            SoundEvent s = switch (cue) {
                case INBOUND -> com.yourname.radaraddon.init.ModSounds.RWR_WARN.get();
                case TERMINAL -> com.yourname.radaraddon.init.ModSounds.RWR_LOCK.get();
                case CONFIRM_PROMPT -> com.yourname.radaraddon.init.ModSounds.RADIO_KEY.get();
                case HIT -> com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.APS_ON.get();
            };
            if (cue == EcsHudCue.TERMINAL) lastTerminalMs = now;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, cue == EcsHudCue.HIT ? 1.2f : 1.0f, 0.8f));
        }
    }
}
