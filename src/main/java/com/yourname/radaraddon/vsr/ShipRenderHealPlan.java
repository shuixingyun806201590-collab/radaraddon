package com.yourname.radaraddon.vsr;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * VSR-1 schedule shared by the client heal and the server chunk resend. Pure Java (no Minecraft types) so the
 * offline test can drive it and both sides can load it. A ship is "new" the first time its id shows up in the
 * ship list; a ship that leaves the list and returns later is new again (its chunks were resent).
 *
 * <p>Steps after first sight: three heals (1 s / 3 s / 10 s), then two verify checks (20 s / 40 s; client only,
 * the server skips them). After the last step the ship stays known and is never scheduled again.
 * {@link #markKnown} records ships that already existed (server start) as done.
 */
public final class ShipRenderHealPlan {
    /** Ticks after first sight; steps below {@link #HEAL_STEPS} always heal, the rest only verify. */
    public static final int[] STEP_TICKS = {20, 60, 200, 400, 800};
    public static final int HEAL_STEPS = 3;
    /** Ships handled per tick; the rest stay due and run on the next tick. */
    public static final int MAX_SHIPS_PER_TICK = 2;
    /** Sections scanned per ship per step (empty ones are skipped cheaply; only non-empty ones are marked). */
    public static final int MAX_SECTIONS_PER_SHIP = 1024;
    /** Server: chunk packets per ship per step, per player. */
    public static final int MAX_CHUNKS_PER_SHIP = 64;
    /** Known-ship table bound; beyond it new ids are ignored until some leave. */
    public static final int MAX_TRACKED = 256;

    /**
     * Section render states reported by {@code EmbeddiumSectionProbe}. PENDING = queued but not building: a plain
     * dirty mark cannot help it (Embeddium does not promote INITIAL_BUILD/REBUILD to a non-important REBUILD),
     * so verify steps only count it; the rebuild-order backport is what moves it.
     */
    public static final int STATE_UNKNOWN = 0, STATE_OK = 1, STATE_MISSING = 2, STATE_EMPTY_MESH = 3, STATE_NOT_READY = 4,
            STATE_PENDING = 5;

    /** id -> {firstSeenTick, nextStep}. nextStep == STEP_TICKS.length means done. */
    private final Map<Long, long[]> ships = new HashMap<>();

    public static boolean isVerify(int step) {
        return step >= HEAL_STEPS;
    }

    /** No render section for a non-empty client section (ready or not in the renderer's chunk tracker). */
    public static boolean isMissing(int state) {
        return state == STATE_MISSING || state == STATE_NOT_READY;
    }

    /** Heal steps mark every non-empty section; verify steps only sections found missing or meshed empty. */
    public static boolean shouldMark(boolean verifyOnly, int state) {
        return !verifyOnly || isMissing(state) || state == STATE_EMPTY_MESH;
    }

    /** Adds ids not seen before, drops ids no longer present. Returns how many ids were new. */
    public int observe(long tick, long[] liveIds, int liveCount) {
        int added = 0;
        java.util.HashSet<Long> live = new java.util.HashSet<>(liveCount * 2 + 1);
        for (int i = 0; i < liveCount; i++) {
            long id = liveIds[i];
            if (id == 0L) continue;
            live.add(id);
            if (!ships.containsKey(id) && ships.size() < MAX_TRACKED) {
                ships.put(id, new long[]{tick, 0});
                added++;
            }
        }
        ships.keySet().removeIf(id -> !live.contains(id));
        return added;
    }

    /**
     * Ships whose next step is due, at most {@link #MAX_SHIPS_PER_TICK}; each returned ship advances one step.
     * Writes ids and step indices into the output arrays and returns the count.
     */
    public int due(long tick, long[] outIds, int[] outSteps) {
        int n = 0;
        int cap = Math.min(MAX_SHIPS_PER_TICK, Math.min(outIds.length, outSteps.length));
        Iterator<Map.Entry<Long, long[]>> it = ships.entrySet().iterator();
        while (it.hasNext() && n < cap) {
            Map.Entry<Long, long[]> e = it.next();
            long[] s = e.getValue();
            int step = (int) s[1];
            if (step >= STEP_TICKS.length) continue;
            if (tick - s[0] < STEP_TICKS[step]) continue;
            outIds[n] = e.getKey();
            outSteps[n] = step;
            s[1] = step + 1;
            n++;
        }
        return n;
    }

    /** Records ids as already handled (no step will run for them); ids already tracked are left as they are. */
    public void markKnown(long[] ids, int count) {
        for (int i = 0; i < count; i++) {
            long id = ids[i];
            if (id != 0L && !ships.containsKey(id) && ships.size() < MAX_TRACKED) {
                ships.put(id, new long[]{0L, STEP_TICKS.length});
            }
        }
    }

    public boolean isKnown(long id) {
        return ships.containsKey(id);
    }

    public int size() {
        return ships.size();
    }

    public void reset() {
        ships.clear();
    }

    /** Squared distance from a point to an axis-aligned box (0 inside). */
    public static double distSqToBox(double px, double py, double pz,
                                     double minX, double minY, double minZ,
                                     double maxX, double maxY, double maxZ) {
        double dx = px < minX ? minX - px : (px > maxX ? px - maxX : 0);
        double dy = py < minY ? minY - py : (py > maxY ? py - maxY : 0);
        double dz = pz < minZ ? minZ - pz : (pz > maxZ ? pz - maxZ : 0);
        return dx * dx + dy * dy + dz * dz;
    }

    /** Manual redraw filter: radius in blocks, measured to the ship's world box. */
    public static boolean withinRadius(double px, double py, double pz,
                                       double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ, double radius) {
        if (!(radius >= 0) || Double.isNaN(minX) || Double.isNaN(maxX)) return false;
        return distSqToBox(px, py, pz, minX, minY, minZ, maxX, maxY, maxZ) <= radius * radius;
    }
}
