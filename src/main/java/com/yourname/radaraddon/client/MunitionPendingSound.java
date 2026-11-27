package com.yourname.radaraddon.client;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
final class MunitionPendingSound {
    final SimpleSoundInstance sound;
    final long due;
    long started;
    boolean played;
    MunitionPendingSound(SimpleSoundInstance sound,long due){this.sound=sound;this.due=due;}
}
