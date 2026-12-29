package com.yourname.radaraddon.campaign;

import java.util.HashMap;

/**
 * When a campaign hull may be handed to TAOV (PERF2-S, card docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md; log 10-30: one
 * 9.1 Mt TAOV ship spawn was 1384 ms of a 1400 ms campaign tick, inside TAOV's AISchematic.repairAt -> repairFullChunk, and the
 * server fell 41 ticks behind). The spawn itself cannot be split from here, so only its timing is paced; which hulls spawn, where,
 * and in what order stays the scheduler's:
 * <ul>
 * <li>each blueprint's spawn time is learned (a ship never seen yet counts as SHIP_PRIOR_NS); at or over HEAVY_NS it is heavy;</li>
 * <li>a heavy spawn starts only as the first heavy work of a tick still inside its budget, never after another spawn of the same tick
 * (a tick that is never fresh for STARVE_TICKS lets it go anyway), and nothing spawns after it in that tick;</li>
 * <li>formation mates still come in the same tick, while the tick's spawn time stays under TICK_SPAWN_NS;</li>
 * <li>after a heavy spawn of T ms the server is behind about T / 50 ticks: the campaign's other heavy work waits those ticks out
 * (holdTicks) and the next spawn waits them plus GAP_TICKS (cooldownTicks), so a second big hull no longer lands in the catch-up.</li>
 * </ul>
 * No Minecraft types (offline tests run it as is). Server thread. Top-level class.
 */
final class CampaignSpawnPace {
    static final long TICK_NS = 50_000_000L, HEAVY_NS = 250_000_000L, TICK_SPAWN_NS = 300_000_000L, SHIP_PRIOR_NS = 1_000_000_000L;
    static final int GAP_TICKS = 20, RECOVER_MAX = 200, STARVE_TICKS = 200;
    static final int OK = 0, COOLDOWN = 1, WAIT_TICK = 2;
    private final HashMap<String, Long> cost = new HashMap<>();
    private long tick = Long.MIN_VALUE, spentNs, waitSince = -1, coolUntil = Long.MIN_VALUE;
    private long waitingContact, lastWait;
    private boolean heavyThisTick;
    long heavySpawns, waits, cooldowns;

    /** Expected TAOV time of a spawn of this blueprint (ns). */
    long expected(String blueprint, boolean ship) {
        Long c = cost.get(blueprint);
        return c != null ? c : ship ? SHIP_PRIOR_NS : 0L;
    }

    boolean heavy(String blueprint, boolean ship) {
        return expected(blueprint, ship) >= HEAVY_NS;
    }

    private void at(long clock) {
        if (clock == tick) return;
        tick = clock;
        spentNs = 0;
        heavyThisTick = false;
    }

    /**
     * May this spawn start now: OK, COOLDOWN (the server is still catching up on the last heavy spawn) or WAIT_TICK (not in this tick).
     * {@code mate}: a formation mate of a hull spawned this tick; {@code fresh}: no heavy campaign work yet this tick and budget left.
     */
    int admit(long clock, String blueprint, boolean ship, boolean mate, boolean fresh) {
        return admit(clock, blueprint, ship, mate, fresh, 0);
    }

    int admit(long clock, String blueprint, boolean ship, boolean mate, boolean fresh, long contact) {
        at(clock);
        if (heavyThisTick) {
            waits++;
            return WAIT_TICK;
        }
        if (clock < coolUntil) {
            cooldowns++;
            return COOLDOWN;
        }
        long want = expected(blueprint, ship);
        if (want >= HEAVY_NS) {
            if (spentNs > 0) {
                waits++;
                return WAIT_TICK;
            }
            if (!fresh) {
                // The main scheduler polls every 20 ticks. Never inherit a departed hull's wait.
                if (waitSince < 0 || contact != waitingContact || clock - lastWait > 20) waitSince = clock;
                waitingContact = contact;
                lastWait = clock;
                if (clock - waitSince < STARVE_TICKS) {
                    waits++;
                    return WAIT_TICK;
                }
            }
            return OK;
        }
        if (mate && spentNs + want > TICK_SPAWN_NS) {
            waits++;
            return WAIT_TICK;
        }
        return OK;
    }

    /** A spawn reached TAOV and took {@code ns} (successful or not). Returns the ticks the campaign's other heavy work should wait. */
    int spawned(long clock, String blueprint, long ns) {
        at(clock);
        waitSince = -1; // Admission can still be denied by the budget. Only TAOV work spends the wait.
        spentNs += ns;
        Long old = cost.get(blueprint);
        cost.put(blueprint, old == null ? ns : Math.max(ns, (old + ns) / 2)); // quick to rise, halves back when lighter
        if (ns < HEAVY_NS) return 0;
        heavyThisTick = true;
        heavySpawns++;
        int hold = holdTicks(ns);
        coolUntil = Math.max(coolUntil, clock + cooldownTicks(ns));
        return hold;
    }

    /** Ticks the server is behind after a spawn of ns (Forge runs them back to back). */
    static int holdTicks(long ns) {
        return ns < HEAVY_NS ? 0 : (int) Math.min(RECOVER_MAX, (ns + TICK_NS - 1) / TICK_NS);
    }

    static int cooldownTicks(long ns) {
        return ns < HEAVY_NS ? 0 : holdTicks(ns) + GAP_TICKS;
    }

    long coolUntil() {
        return coolUntil;
    }
}
