package com.yourname.radaraddon.client;

import com.yourname.radaraddon.audio.FrameSound;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;

/** A short ignition/shutdown sample follows the same render transform as the running engine. */
final class FlightEngineSound extends AbstractTickableSoundInstance implements FrameSound {
    private final FlightEngineSounds source;
    private final Vector3d world=new Vector3d();
    boolean started;
    private float envelope=-1;

    FlightEngineSound(FlightEngineSounds source, SoundEvent event, boolean loop) {
        super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.source=source;
        looping=loop;
        attenuation=Attenuation.LINEAR;
    }

    void begin() {
        started=true;
        sampleFrame(1);
        if (isStopped()) return;
        tick();
        if (!RadarAudioClient.play(this,0,false)) Minecraft.getInstance().getSoundManager().play(this);
    }

    @Override public boolean canStartSilent() { return true; }
    @Override public void sampleFrame(float partial) {
        var level=Minecraft.getInstance().level;
        var ship=level==null ? null : VsPhysics.clientShip(level,source.state.ship());
        if (ship==null || !VsPhysics.renderPointToWorld(ship,source.state.anchor(),world)) { stop(); return; }
        x=world.x; y=world.y; z=world.z;
    }

    @Override public void tick() {
        if (!HitSfxClientConfig.independentAudio()) sampleFrame(1);
        float rpm=source.spin;
        if (looping) {
            pitch=.52f+rpm*(.36f+.29f*source.power);
            float target=RotorSoundMix.bed(rpm,source.power,source.state.on());
            envelope=envelope<0 ? target : envelope+.35f*(target-envelope);
            volume=source.gain*RotorSoundMix.ENGINE_LOOP*envelope;
        } else {
            volume=source.gain*(source.state.on() ? .32f : .27f);
            pitch=1;
        }
    }

    void retire() { stop(); }
}
