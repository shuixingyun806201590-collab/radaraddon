package com.yourname.radaraddon.cannon;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * SCOPE-M1 (card 3.1.2, user 11-18 Q1, reviews H1 / H2 / M5): the server's verdict on a lone (not crew) scope packet - fire,
 * traverse, zero, lase - on top of the old "occupies this scope" check (P3S review B1's class of hole: those packets checked
 * nothing else). In order: occupies it; alive; the crew does not hold this gun; within {@link #RANGE} blocks (world) of the
 * entry anchor (the scope block for a block entry - it may stand anywhere, H1 - else the mount); the rate per player and kind
 * (fire 1 per {@link #FIRE_GAP} ticks = the client's own held-trigger pace, traverse ≤ {@link #STEER_PER_TICK} a tick, zero 1 per
 * {@link #ZERO_GAP}, lase 1 per {@link #LASE_GAP}). Rates and anchors per player: {@link #forget} on release / logout,
 * {@link #clear} on server stop. Pure (java.util only). Top-level.
 */
public final class ScopeAloneRules {
    public static final int FIRE = 0, STEER = 1, ZERO = 2, LASE = 3;
    public static final int OK = 0, NOT_OCCUPIED = 1, DEAD = 2, CREW_HOLDS = 3, TOO_FAR = 4, RATE = 5, NO_ANCHOR = 6;
    /** ModernCannonScopeOps.ENTER_RANGE. */
    public static final double RANGE = 24.0;
    public static final int FIRE_GAP = 4, ZERO_GAP = 2, LASE_GAP = 10, STEER_PER_TICK = 3;

    private final Map<UUID, long[]> last = new HashMap<>();          // per player: last accepted tick per kind
    private final Map<UUID, long[]> steer = new HashMap<>();         // per player: {tick, count}

    /** The verdict for one packet; an accepted one is counted against the rate. {@code distToAnchor} NaN = no anchor known. */
    public int check(UUID player, int kind, long now, boolean occupied, boolean alive, boolean crewHolds, double distToAnchor) {
        if (!occupied) return NOT_OCCUPIED;
        if (!alive) return DEAD;
        if (crewHolds) return CREW_HOLDS;
        if (Double.isNaN(distToAnchor)) return NO_ANCHOR;
        if (!(distToAnchor <= RANGE)) return TOO_FAR;
        if (kind == STEER) {
            long[] c = steer.computeIfAbsent(player, k -> new long[]{Long.MIN_VALUE, 0});
            if (c[0] != now) {
                c[0] = now;
                c[1] = 0;
            }
            if (c[1] >= STEER_PER_TICK) return RATE;
            c[1]++;
            return OK;
        }
        long gap = kind == FIRE ? FIRE_GAP : kind == ZERO ? ZERO_GAP : LASE_GAP;
        long[] t = last.computeIfAbsent(player, k -> new long[]{Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2});
        if (now - t[kind] < gap && now >= t[kind]) return RATE;
        t[kind] = now;
        return OK;
    }

    public void forget(UUID player) {
        last.remove(player);
        steer.remove(player);
    }

    public void clear() {
        last.clear();
        steer.clear();
    }

    public static String name(int kind) {
        return switch (kind) {
            case FIRE -> "fire";
            case STEER -> "steer";
            case ZERO -> "zero";
            default -> "lase";
        };
    }
}
