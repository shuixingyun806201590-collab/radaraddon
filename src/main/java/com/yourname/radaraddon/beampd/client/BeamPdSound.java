package com.yourname.radaraddon.beampd.client;

import java.util.function.Supplier;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** LZ-1 sound that follows the emitter and stops when the supplier returns null (as the light lance's loop). Top-level. */
final class BeamPdSound extends AbstractTickableSoundInstance {
    private final Supplier<Vec3> where;

    BeamPdSound(SoundEvent event, float volume, float pitch, Supplier<Vec3> where, boolean looping) {
        super(event, SoundSource.BLOCKS, RandomSource.create());
        this.where = where;
        this.looping = looping;
        this.delay = 0;
        this.volume = volume;
        this.pitch = pitch;
        this.relative = false;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        move(where.get());
    }

    private void move(Vec3 p) {
        if (p == null) return;
        this.x = p.x;
        this.y = p.y;
        this.z = p.z;
    }

    void finish() { stop(); }

    @Override
    public void tick() {
        Vec3 p = where.get();
        if (p == null) { stop(); return; }
        move(p);
    }
}
