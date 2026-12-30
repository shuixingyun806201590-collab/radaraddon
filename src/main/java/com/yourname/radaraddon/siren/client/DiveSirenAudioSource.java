package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.siren.DiveSirenConfig;
import com.yourname.radaraddon.siren.DiveSirenState;
import net.minecraft.world.phys.Vec3;

/** Extrapolate metre/second snapshots between packets. Only prediction error needs smoothing. */
final class DiveSirenAudioSource {
    static final int NEAR = 0, FAR = 1, CABIN = 2;
    private final DiveSirenAudioLoop[] loops = new DiveSirenAudioLoop[3];
    final float[] gain = new float[3];
    DiveSirenState packet;
    int age;
    Vec3 previous, pos;
    float pitch;
    private float spool;

    DiveSirenAudioSource(DiveSirenState packet) {
        this.packet = packet;
        previous = pos = packet.pos();
        spool = packet.spool();
    }

    boolean advance(Vec3 ear, Vec3 listenerVelocity, long own) {
        if (++age > DiveSirenAudio.TIMEOUT) return false;
        previous = pos;
        var target = packet.pos().add(packet.vel().scale(age / 20.0));
        var next = pos.add(packet.vel().scale(.05));
        if (next.distanceToSqr(target) > 32 * 32) previous = pos = target;
        else pos = next.lerp(target, .45);
        var delta = ear.subtract(pos);
        double d = delta.length();
        if (!(d <= DiveSirenAudio.RANGE)) return false;
        boolean cabin = own > 0 && own == packet.shipId();
        double approach = packet.vel().subtract(listenerVelocity).dot(delta) / Math.max(1, d);
        double doppler = cabin || !Double.isFinite(approach) ? 1 :
                Math.max(.62, Math.min(1.48, 260 / Math.max(1, 260 - approach)));
        spool += .5f * (Math.min(1, packet.spool()) - spool);
        pitch = (float)((.58 + .52 * spool) * doppler);

        // Equal-power transition between different recordings, with a shared distance envelope.
        // Ease the last few percent into silence before the server retires the source.
        // Keep pitch independent of gain so the rotor can coast without a final pitch bend.
        double tail = smooth(DiveSirenConfig.REST_SPOOL, .08, spool);
        double level = Math.min(1, .82 * spool * packet.volumeScale()) * tail;
        double exterior = cabin ? 0 : level * (1 - .35 * smooth(30, 240, d)) * (1 - smooth(200, 900, d));
        double far = smooth(120, 240, d);
        gain[NEAR] = (float)(exterior * Math.sqrt(1 - far));
        gain[FAR] = (float)(exterior * Math.sqrt(far));
        gain[CABIN] = cabin ? (float)(.38 * level) : 0;
        return true;
    }

    private static double smooth(double start, double end, double distance) {
        double u = Math.min(1, Math.max(0, (distance - start) / (end - start)));
        return u * u * (3 - 2 * u);
    }

    void play() {
        for (int i = 0; i < loops.length; i++) {
            if (gain[i] <= 0) {
                if (loops[i] != null) loops[i].release();
                loops[i] = null;
            } else if (loops[i] == null || loops[i].isStopped()) {
                loops[i] = new DiveSirenAudioLoop(this, i);
                loops[i].begin();
            }
        }
    }

    void stop() {
        for (var loop : loops) if (loop != null) loop.release();
    }
}
