package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import static com.yourname.radaraddon.cannon.AircraftCannonRules.*;

/** A fixed ring preserves the order of mixed and partially replenished belts. */
public final class CannonMagazine {
    private final byte[] belt = new byte[CAPACITY];
    private int head, count;

    public CannonMagazine() { restore(CAPACITY, null); }
    public int rounds() { return count; }
    public CannonAmmo next() { return count == 0 ? null : CannonAmmo.decode(belt[head]); }

    public void restore(int stored, byte[] sequence) {
        head = 0;
        count = remaining(stored);
        for (int i = 0; i < count; ++i) {
            belt[i] = sequence != null && sequence.length >= count ? CannonAmmo.decode(sequence[i]).code
                    : ((count - i) % 2 == 0 ? CannonAmmo.HEI.code : CannonAmmo.API.code);
        }
    }

    public byte[] snapshot() {
        byte[] result = new byte[count];
        int first = Math.min(count, CAPACITY - head);
        System.arraycopy(belt, head, result, 0, first);
        System.arraycopy(belt, 0, result, first, count - first);
        return result;
    }

    public int refill(CannonAmmo type, int offered) {
        int transferred = Math.min(remaining(offered), CAPACITY - count);
        int start = (head + count) % CAPACITY;
        int first = Math.min(transferred, CAPACITY - start);
        Arrays.fill(belt, start, start + first, type.code);
        Arrays.fill(belt, 0, transferred - first, type.code);
        count += transferred;
        return transferred;
    }

    public CannonAmmo consume() {
        CannonAmmo next = next();
        if (next != null) {
            head = (head + 1) % CAPACITY;
            count--;
        }
        return next;
    }
}
