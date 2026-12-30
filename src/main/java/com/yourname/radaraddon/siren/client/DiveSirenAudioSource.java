package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.siren.DiveSirenConfig;
import com.yourname.radaraddon.siren.DiveSirenState;
import com.yourname.radaraddon.siren.DiveSirenVelocity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Predict position between snapshots. Only the rotor drives pitch. */
final class DiveSirenAudioSource {
    static final int NEAR = 0, FAR = 1, CABIN = 2;
    static final int QUIET_TICKS = 12;
    private static final float SILENT = .0001f;
    private final DiveSirenVelocity velocity = new DiveSirenVelocity();
    private final DiveSirenAudioLoop[] loops = new DiveSirenAudioLoop[3];
    private final int[] quiet = new int[3];
    private final float[] previousGain = new float[3];
    final float[] gain = new float[3];
    DiveSirenState packet;
    Vec3 previous, pos;
    float pitch;
    private float spool, previousPitch;
    private int age, endAge = -1;
    private boolean first = true;

    DiveSirenAudioSource(DiveSirenState packet) {
        this.packet = packet;
        previous = pos = packet.pos();
        spool = Math.min(1, packet.spool());
        pitch = .58f + .52f * spool;
    }

    void update(DiveSirenState next) {
        packet = next;
        age = 0;
        endAge = -1;
    }

    // A transient missing ship can generate an end packet followed by a valid snapshot.
    void end() { if (!ending()) endAge = 0; }
    boolean ending() { return endAge >= 0; }

    boolean advance(Vec3 ear, long own) {
        if (++age > DiveSirenAudio.TIMEOUT) end();
        previous = pos;
        if (age <= DiveSirenAudio.TIMEOUT) {
            var v = velocity.step(packet.vel());
            var target = packet.pos().add(v.scale(age / 20.0));
            var next = pos.add(v.scale(.05));
            if (next.distanceToSqr(target) > 32 * 32) previous = pos = target;
            else pos = next.lerp(target, .45);
        }
        double d = ear.distanceTo(pos);
        if (!(d <= DiveSirenAudio.RANGE)) end();
        boolean fade = ending() && ++endAge > 3;
        boolean cabin = own > 0 && own == packet.shipId();
        previousPitch = pitch;
        spool += Mth.clamp(.5f * (Math.min(1, packet.spool()) - spool), -.045f, .065f);
        pitch = .58f + .52f * spool;

        // Crossfade the recordings in power and let the rotor coast through the quiet tail.
        double tail = smooth(DiveSirenConfig.REST_SPOOL, .08, spool);
        double level = fade ? 0 : Math.min(1, .82 * spool * packet.volumeScale()) * tail;
        double exterior = cabin || !(d < 900) ? 0 :
                level * (1 - .35 * smooth(30, 240, d)) * (1 - smooth(200, 900, d));
        double far = exterior == 0 ? 0 : smooth(120, 240, d);
        blend(NEAR, exterior * Math.sqrt(1 - far));
        blend(FAR, exterior * Math.sqrt(far));
        blend(CABIN, cabin ? .38 * level : 0);
        first = false;
        return !fade || retain(NEAR) || retain(FAR) || retain(CABIN);
    }

    private void blend(int i, double target) {
        previousGain[i] = gain[i];
        gain[i] = first ? (float)target : Mth.lerp(.55f, gain[i], (float)target);
        if (target == 0 && gain[i] < SILENT) gain[i] = 0;
        quiet[i] = gain[i] <= SILENT ? Math.min(QUIET_TICKS, quiet[i] + 1) : 0;
    }

    float volumeAt(int i, float t) { return Mth.lerp(t, previousGain[i], gain[i]); }
    float pitchAt(float t) { return Mth.lerp(t, previousPitch, pitch); }
    boolean retain(int i) { return quiet[i] < QUIET_TICKS; }

    private static double smooth(double start, double end, double distance) {
        double u = Math.min(1, Math.max(0, (distance - start) / (end - start)));
        return u * u * (3 - 2 * u);
    }

    void play() {
        for (int i = 0; i < loops.length; i++) {
            if (!retain(i)) {
                if (loops[i] != null) loops[i].release();
                loops[i] = null;
            } else if (gain[i] > SILENT && (loops[i] == null || !loops[i].alive())) {
                if (loops[i] != null) loops[i].release();
                loops[i] = new DiveSirenAudioLoop(this, i);
                loops[i].begin();
            }
        }
    }

    void stop() {
        for (var loop : loops) if (loop != null) loop.release();
    }
}
