package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.CannonVisuals;
import net.minecraft.world.phys.Vec3;

/** Fixed client pool of deposited segments. No world, entity or projectile references.
 *  Oldest smoke yields first under sustained volleys. Lifetime runs independently of flight. */
public final class CannonSmokeTrails {
    public static final int CAPACITY = 8192;
    private final CannonSmokeSpan[] spans = new CannonSmokeSpan[CAPACITY];
    private int first, size;

    public CannonSmokeTrails() {
        for (int i = 0; i < CAPACITY; i++) spans[i] = new CannonSmokeSpan();
    }

    public int size() { return size; }

    CannonSmokeSpan get(int i) { return spans[(first + i) % CAPACITY]; }

    public void offer(int id, CannonVisuals fx, Vec3 from, Vec3 to, int rgb) {
        if (fx.smokeLife() <= 0 || from.distanceToSqr(to) < 1e-10) return;
        if (size == CAPACITY) {
            first = (first + 1) % CAPACITY;
            size--;
        }
        CannonSmokeSpan span = get(size++);
        span.id = id;
        span.fx = fx;
        span.from = from;
        span.to = to;
        span.rgb = rgb;
        span.age = 0;
    }

    /** A delayed stop can supersede the predicted end of an already deposited span. */
    void trim(int id, Vec3 contact) {
        for (int i = size - 1; i >= 0; i--) {
            CannonSmokeSpan span = get(i);
            if (span.id != id) continue;
            Vec3 v = span.to.subtract(span.from);
            double t = contact.subtract(span.from).dot(v) / Math.max(1e-12, v.lengthSqr());
            if (t >= 1) break;
            if (t > 0) {
                span.to = span.from.lerp(span.to, t);
                break;
            }
            span.to = span.from;
            span.age = (int) span.fx.smokeLife();
        }
    }

    public void advance() {
        // Lifetimes differ. Compact in emission order, reusing even the expired slots.
        int keep = 0;
        for (int i = 0; i < size; i++) {
            CannonSmokeSpan span = get(i);
            if (++span.age >= span.fx.smokeLife()) {
                span.from = span.to = null;
                continue;
            }
            if (i != keep) {
                spans[(first + i) % CAPACITY] = get(keep);
                spans[(first + keep) % CAPACITY] = span;
            }
            keep++;
        }
        size = keep;
    }

    public void clear() {
        for (int i = 0; i < size; i++) get(i).from = get(i).to = null;
        first = size = 0;
    }
}

final class CannonSmokeSpan {
    int id, rgb, age;
    CannonVisuals fx;
    Vec3 from, to;
}
