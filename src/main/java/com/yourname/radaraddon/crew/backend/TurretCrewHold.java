package com.yourname.radaraddon.crew.backend;

/**
 * CREW-P3T part B (card 3.2): which turret the crew holds on one ship and every release of it, over {@link Ops} (the real
 * turret in {@link TurretGunBackend}, stand-ins in {@code tools/ai/test_crew_rules.py} - the same code). The rules it keeps:
 * <ul>
 *   <li>review H1: while the crew holds the gun the turret's lease is renewed every tick ({@link #take}), on target or idle;</li>
 *   <li>review M4: the turret changes (the gunner changed seat, the held one stowed / lost its gun) - in the same tick the old
 *       one is let go first, then the new one held: never two turrets with the crew's lease;</li>
 *   <li>review M1 / TK-018 #3: each release path halts the turret exactly once ({@link #stop} and {@link #letGo} in one tick
 *       halt once); a turret whose block entity is gone (cook-off, wreck) is never called; one whose gun is gone gets the
 *       ring's halt only; ship gone / unloaded / server stopping writes nothing ({@link #forget}); taken over by a higher
 *       writer writes nothing either ({@link #lost}: the lease is not the crew's to give back).</li>
 * </ul>
 * Pure Java (generic over the turret type; no annotations, the offline harness compiles it bare). Server thread. Top-level.
 */
public final class TurretCrewHold<R> {
    /** What the hold does to a turret. */
    public interface Ops<R> {
        /** The ring's or the trunnion's block entity is removed: nothing may be called on it. */
        boolean gone(R ring);

        /** The turret's main trunnion still carries a gun. */
        boolean hasGun(R ring);

        /** TurretGunPort.hold(ring, CREW, now): the lease renewed, nothing ordered. */
        void hold(R ring, long now);

        /** ring.halt(CREW): stop the turning and give the lease back. */
        void haltRing(R ring);

        /** gun.halt(CREW) + gun.ceaseFire(CREW): stop elevating, let the trigger go. */
        void haltGun(R ring);
    }

    /** Null: none. */
    private R held;
    /** The held turret was already halted since it was last renewed (one halt per release path). */
    private boolean freed;

    /** The turret the crew holds now; null: none. */
    public R held() {
        return held;
    }

    /**
     * A tick of the crew's hold: {@code wanted} = the turret for the gunner now (nearest to his seat; null: none). A different
     * turret than the held one: the held one is let go first, then {@code wanted} held. True: the turret changed this tick.
     */
    public boolean take(R wanted, long now, Ops<R> ops) {
        boolean changed = wanted != held;
        if (changed) {
            free(ops);
            held = wanted;
            freed = false;
        }
        if (held != null && !ops.gone(held)) {
            ops.hold(held, now);
            freed = false;
        }
        return changed;
    }

    /** The crew stops laying (the sight closed, the gun released with a stop): the turret halts, once. */
    public void stop(Ops<R> ops) {
        free(ops);
    }

    /** A higher writer took the turret (the crew yields): nothing is written, nothing is the crew's to give back. */
    public void lost() {
        if (held != null) freed = true;
    }

    /** The crew no longer holds the gun: the turret halts unless it already did this path, and is forgotten. */
    public void letGo(Ops<R> ops) {
        free(ops);
        held = null;
        freed = false;
    }

    /** Ship gone / back to the pool, chunk unloaded, server stopping: forgotten, nothing written. */
    public void forget() {
        held = null;
        freed = false;
    }

    private void free(Ops<R> ops) {
        if (held == null || freed) return;
        freed = true;
        if (ops.gone(held)) return;
        ops.haltRing(held);
        if (ops.hasGun(held)) ops.haltGun(held);
    }
}
