package com.yourname.radaraddon.cannon.lance.client;

import java.util.function.DoubleFunction;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** 跟随位置的声音（开火起音/循环挂炮口，命中循环挂命中点），条件不满足即停。顶层类。 */
final class LanceLoopSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
    private final DoubleFunction<Vec3> where;

    LanceLoopSound(SoundEvent event, float volume, float pitch, DoubleFunction<Vec3> where) {
        this(event, volume, pitch, where, true);
    }

    /** looping=false：一次性但跟随位置、停火即截断（fire_start 4.29 s 不该拖过停火）。 */
    LanceLoopSound(SoundEvent event, float volume, float pitch, DoubleFunction<Vec3> where, boolean looping) {
        super(event, SoundSource.BLOCKS, RandomSource.create());
        this.where = where;
        this.looping = looping;
        this.delay = 0;
        this.volume = volume;
        this.pitch = pitch;
        this.relative = false;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        move(where.apply(0));
    }

    private void move(Vec3 p) {
        if (p == null) return;
        this.x = p.x;
        this.y = p.y;
        this.z = p.z;
    }

    void finish() {
        stop();
    }

    @Override public void sampleFrame(float partial) { move(where.apply(partial)); }

    @Override
    public void tick() {
        Vec3 p = where.apply(0);
        if (p == null) {
            stop();
            return;
        }
        move(p);
    }
}
