package com.yourname.radaraddon.client.rcws;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Plays the RCWS tones with the pod's vanilla sounds (EoTgpCues); the edges come from {@link RcwsCueLogic}. */
@OnlyIn(Dist.CLIENT)
public final class RcwsCues {
    private static final RcwsCueLogic LOGIC = new RcwsCueLogic();

    private RcwsCues() {}

    public static void reset() {
        LOGIC.reset();
    }

    public static void userLock() {
        LOGIC.userLock();
    }

    public static void tick(long lockShip, boolean lasing, boolean enabled) {
        for (RcwsCueLogic.Cue cue : LOGIC.tick(lockShip, lasing)) {
            if (!enabled) continue;
            switch (cue) {
                case LOCK -> play(true, 1.55F);
                case LOST -> play(false, 0.55F);
                case LASER_ON -> click(1.35F);
                case LASER_OFF -> click(0.70F);
            }
        }
    }

    private static void play(boolean lock, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.playNotifySound(
                lock ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.get(),
                SoundSource.PLAYERS, 0.35F, pitch);
    }

    private static void click(float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.PLAYERS, 0.28F, pitch);
    }
}
