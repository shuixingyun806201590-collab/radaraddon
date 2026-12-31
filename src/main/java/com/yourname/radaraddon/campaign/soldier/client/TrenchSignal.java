package com.yourname.radaraddon.campaign.soldier.client;

import java.util.Random;
import net.minecraft.world.phys.Vec3;

/** One deterministic command across a firing line. No listener position enters the plan. */
final class TrenchSignal {
    static final int BELL_DELAY = 4;
    final Vec3[] whistles;
    final int[] delays;
    final float[] pitches;
    final Vec3 bell;

    TrenchSignal(Vec3 front, Vec3 rear, int seed) {
        var random = new Random(seed);
        int count = 2 + random.nextInt(3);
        whistles = new Vec3[count];
        delays = new int[count];
        pitches = new float[count];
        Vec3 across = new Vec3(rear.z - front.z, 0, front.x - rear.x).normalize();
        if (random.nextBoolean()) across = across.scale(-1);
        whistles[0] = front;
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                int offset = (i == 3 ? 23 : 10) + random.nextInt(6);
                whistles[i] = front.add(across.scale(i == 2 ? -offset : offset));
                delays[i] = delays[i - 1] + 8 + random.nextInt(13);
            }
            pitches[i] = .975f + random.nextFloat() * .05f;
        }
        bell = rear.add(across.scale(-9));
    }

    String describe() {
        var out = new StringBuilder();
        for (int i = 0; i < whistles.length; i++) out.append(delays[i]).append('@').append(whistles[i]).append(' ');
        return out.append("bell=").append(BELL_DELAY).append('@').append(bell).toString();
    }
}
