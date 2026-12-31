package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.audio.BattleAcoustics;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.audio.RadarPcmMixer;
import com.yourname.radaraddon.cannon.BlastProfile;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.client.HitSfxClient;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
import com.yourname.radaraddon.tank.TankAmmoKind;
import com.yourname.radaraddon.tank.TankEffects;
import com.yourname.radaraddon.tank.TankStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public final class TankAudio {
    private static final RandomSource RNG = RandomSource.create();
    private static TankStatePacket previous;
    private static Motor tracks, engine, servo;
    private TankAudio() {}

    private static ResourceLocation id(String name) { return new ResourceLocation("radaraddon","tank."+name); }

    private static void play(String name, Vec3 at, double gain, double pitch, long delay) {
        play(id(name),at,gain,pitch,delay);
    }

    private static void play(ResourceLocation name, Vec3 at, double gain, double pitch, long delay) {
        if (gain < .002) return;
        boolean inside = at == null;
        if (inside) at = Vec3.ZERO;
        var sound = new SimpleSoundInstance(name,SoundSource.BLOCKS,(float)gain,(float)pitch,RNG,
                false,0,SoundInstance.Attenuation.NONE,at.x,at.y,at.z,inside);
        if (!RadarAudioClient.playFrames(sound,delay,false)) Minecraft.getInstance().getSoundManager().play(sound);
    }

    static void receive(TankEffects e, double distance) {
        boolean inside = previous != null && previous.muzzle().distanceToSqr(e.position()) < 100;
        Vec3 at = inside ? null : e.position();
        long delay = inside ? 0 : RadarPcmMixer.delayFrames(distance);
        double gain = inside ? .88 : 1 / (1 + distance / 420);
        double pitch = (e.caliber()==105 ? 1.02 : e.caliber()==120 ? .94 : .88) + RNG.nextFloat()*.035;
        if (HitSfxRules.armor(e.domain()) && HitSfxClientConfig.enabled()) {
            var outcome = e.event().equals("bounce") ? HitSfxKind.RICOCHET
                    : e.opened() ? HitSfxKind.PENETRATE : HitSfxKind.NONPEN;
            HitSfxClient.armor(e.domain(), outcome, HitSfxCaliber.LARGE, e.position(), 1);
            // The blast is distinct from the contact. Retire only the old kinetic sample.
            if (outcome == HitSfxKind.RICOCHET || e.kind() == TankAmmoKind.APFSDS) return;
        }
        switch (e.event()) {
            case "fire" -> {
                String layer = inside ? "inside" : distance < 40 ? "near" : distance < 900 ? "mid" : "far";
                play(layer + e.caliber(),at,gain,pitch,delay);
                play(distance < 80 ? "tail" : "far_tail",at,gain*(inside?.18:.48),pitch,delay+1800);
                if (distance < 35 || inside) play("shell",at,.29*gain,e.caliber()==105?.82:.67,delay+18700);
            }
            case "bounce" -> play("bounce",at,gain*.8,pitch,delay);
            case "impact" -> {
                if (e.kind()==TankAmmoKind.APFSDS) play("pierce",at,gain,pitch,delay);
                else if (e.kind()!=null && e.kind().explosionSfx() && HitSfxClientConfig.enabled()) {
                    var fx=BlastProfile.of(e.caliber());
                    double volume = fx.volume(distance)
                            * HitSfxClientConfig.volume() * (inside ? .72 : 1);
                    if (volume<=.002) return;
                    // The low body remains audible on the vanilla fallback. The PCM mixer adds
                    // the room response, ground reflections and displaced debris on its own buses.
                    play(new ResourceLocation("radaraddon",fx.event),at,volume,pitch,delay);
                    BattleAcoustics.heavyTail(e.position(),distance,volume,delay);
                }
            }
            case "load","lock","ram" -> play(e.event(),at,inside?.56:.48/(1+distance/9),pitch,delay);
        }
    }

    public static void tick(TankStatePacket s, boolean scoped) {
        if (s==null || s.token()==0) { reset(); return; }
        if (previous!=null && previous.token()!=s.token()) reset();
        float speed = Math.min(1f,Math.abs(s.speed())/11);
        float turn = Math.min(1f,Math.abs(s.turretDps())/38);
        float cab = scoped ? .72f : 1;
        engine = run(engine,"engine",cab*(.09f+.16f*Math.abs(s.throttle())),.83f+.35f*speed);
        tracks = run(tracks,"tracks",cab*.3f*speed,.64f+speed*.72f);
        servo = run(servo,"servo",.32f*turn,.61f+turn*.8f);
        if (previous!=null) {
            if (previous.gear()!=s.gear()) play("gear",null,.24,1,0);
            if (Math.abs(previous.speed())>1 && Math.abs(s.speed())<.4) play("brake",null,.2,1,0);
            if (s.laseSeq()!=previous.laseSeq()) play(s.range()>0?"lase":"miss",null,.23,s.range()>0?1.2:.8,0);
        }
        previous = s;
    }

    private static Motor run(Motor m,String name,float gain,float pitch) {
        if (gain<.005f) { if (m!=null) m.close(); return null; }
        if (m==null || m.isStopped()) {
            m = new Motor(name,gain,pitch);
            if (!RadarAudioClient.play(m,0,false)) Minecraft.getInstance().getSoundManager().play(m);
        } else m.adjust(gain,pitch);
        return m;
    }
    public static void reset() {
        if (servo!=null) servo.close();
        if (engine!=null) engine.close();
        if (tracks!=null) tracks.close();
        servo = tracks = engine = null;
        previous = null;
    }

    private static final class Motor extends AbstractTickableSoundInstance {
        Motor(String name,float gain,float rate) {
            super(SoundEvent.createVariableRangeEvent(id(name)),SoundSource.BLOCKS,RNG);
            relative=true;
            looping=true;
            attenuation=Attenuation.NONE;
            volume=gain;
            pitch=rate;
        }
        void adjust(float gain,float rate) { volume+=(gain-volume)*.32f; pitch+=(rate-pitch)*.32f; }
        void close() { stop(); RadarAudioClient.stop(this); }
        @Override public void tick() {}
    }
}
