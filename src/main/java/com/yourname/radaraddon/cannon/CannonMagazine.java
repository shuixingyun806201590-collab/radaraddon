package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import static com.yourname.radaraddon.cannon.AircraftCannonRules.*;

/** A fixed ring preserves the order of mixed and partially replenished belts. */
public final class CannonMagazine {
    private final AircraftCannonProfile profile;
    private final byte[] belt;
    private int head, count;

    public CannonMagazine(AircraftCannonProfile profile) {
        this.profile = profile;
        belt = new byte[profile.capacity];
        restore(belt.length, null);
    }
    public int rounds() { return count; }
    public CannonAmmo next() { return at(0); }

    public CannonAmmo at(int offset) {
        return offset < 0 || offset >= count ? null : CannonAmmo.decode(belt[(head+offset) % belt.length]);
    }

    boolean matches(int size, byte[] sequence) {
        if (size != count || sequence == null || sequence.length != size) return false;
        for (int i = 0; i < count; ++i)
            if (sequence[i] != belt[(head+i) % belt.length]) return false;
        return true;
    }

    public void restore(int stored, byte[] sequence) {
        head = 0;
        int size = Math.max(0, Math.min(stored, belt.length));
        count = 0;
        for (int i = 0; i < size; ++i) {
            CannonAmmo type = sequence != null && sequence.length >= size ? CannonAmmo.decode(sequence[i])
                    : ((size - i) % 2 == 0 ? CannonAmmo.HEI : CannonAmmo.API);
            if (profile.accepts(type)) belt[count++] = type.code;
        }
    }

    public byte[] snapshot() {
        byte[] result = new byte[count];
        int first = Math.min(count, belt.length - head);
        System.arraycopy(belt, head, result, 0, first);
        System.arraycopy(belt, 0, result, first, count - first);
        return result;
    }

    public int refill(CannonAmmo type, int offered) {
        if (!profile.accepts(type)) return 0;
        int transferred = Math.min(remaining(offered), belt.length - count);
        int start = (head + count) % belt.length;
        int first = Math.min(transferred, belt.length - start);
        Arrays.fill(belt, start, start + first, type.code);
        Arrays.fill(belt, 0, transferred - first, type.code);
        count += transferred;
        return transferred;
    }

    public CannonAmmo consume() {
        CannonAmmo next = next();
        if (next != null) {
            head = (head + 1) % belt.length;
            count--;
        }
        return next;
    }
}
