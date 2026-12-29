package com.yourname.radaraddon.client.fx;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Low thump for a player inside the backface radius: vanilla explosion pitched down, faded in and out. */
@OnlyIn(Dist.CLIENT)
public final class BackfaceRumbleSound extends AbstractTickableSoundInstance {
    private static final int RISE = 2, HOLD = 4, FALL = 16;
    private final float peak;
    private int age;

    BackfaceRumbleSound(Vec3 at, float peak) {
        super(com.yourname.radaraddon.client.HitSfxClientConfig.independentAudio()
                ? net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation("radaraddon", "backface_rumble"))
                : SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.peak = peak;
        this.looping = false;
        this.delay = 0;
        this.relative = false;
        this.attenuation = Attenuation.LINEAR;
        this.pitch = 0.45f;
        this.volume = peak * 0.3f;
        this.x = at.x; this.y = at.y; this.z = at.z;
    }

    @Override
    public void tick() {
        age++;
        float gain = age <= RISE ? (float) age / RISE
                : age <= RISE + HOLD ? 1f
                : Math.max(0f, 1f - (float) (age - RISE - HOLD) / FALL);
        volume = Math.max(0.001f, peak * gain);
        if (age > RISE + HOLD + FALL) stop();
    }
}
