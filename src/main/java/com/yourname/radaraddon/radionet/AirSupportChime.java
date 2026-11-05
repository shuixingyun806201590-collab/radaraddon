package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** 队友机留空提示音：只给召唤者本人放一声电台来报音（与 {@code RadioNetOps.ring} 同一音效）。服务器线程。顶层类。 */
public final class AirSupportChime {
    private AirSupportChime() {}

    public static void play(ServerPlayer player) {
        if (player == null) return;
        SoundEvent sfx = MianbaosModernwarfareModSounds.RADIO.get();
        if (sfx != null) player.playNotifySound(sfx, SoundSource.NEUTRAL, 0.7f, 1.3f);
    }
}
