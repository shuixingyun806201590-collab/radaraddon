package com.yourname.radaraddon.ai.ground.ifv;

/** Runs the production gate directly. No Minecraft, Forge, weapon or target-policy replacement. */
public final class FireGateChecks {
    private static int checks;

    private static void expect(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static GroundIfvFireGate acquired(long first, String key) {
        GroundIfvFireGate gate = new GroundIfvFireGate();
        for (int elapsed = 0; elapsed < 10; elapsed++) {
            expect(!gate.observe(first + elapsed, key, true, true), "must confirm for 0.5 s: " + elapsed);
            expect(!gate.mayFire(first + elapsed, key, true, true, true, true), "early fire: " + elapsed);
        }
        expect(gate.observe(first + 10, key, true, true), "stable target not acquired");
        expect(gate.mayFire(first + 10, key, true, true, true, true), "confirmed target cannot fire");
        return gate;
    }

    public static void main(String[] ignored) {
        GroundIfvFireGate gate = acquired(100, "player:A");
        gate.fired(110);
        expect(!gate.mayFire(110, "player:A", true, true, true, true), "duplicate shot in same tick");
        expect(!gate.observe(110, "player:A", true, true), "duplicate observation resets shot latch");
        expect(!gate.mayFire(111, "player:A", true, true, true, true), "stale observation authorizes next tick");
        expect(gate.observe(111, "player:A", true, true), "fresh next tick cannot track");
        expect(gate.mayFire(111, "player:A", true, true, true, true), "fresh next tick cannot fire");

        String[] invalidReasons = {"creative", "spectator", "dead", "offline", "other dimension", "out of range", "new ally", "owner missing"};
        for (String reason : invalidReasons) {
            gate = acquired(200, "entity:A");
            expect(!gate.mayFire(210, "entity:A", false, true, true, true), reason + " bypasses final target gate");
            expect(!gate.observe(211, "entity:A", false, true), reason + " remains acquired");
            for (int tick = 212; tick < 222; tick++) {
                expect(!gate.observe(tick, "entity:A", true, true), reason + " resumes without reacquisition");
            }
            expect(gate.observe(222, "entity:A", true, true), reason + " cannot reacquire");
        }

        gate = acquired(300, "ship:A");
        expect(!gate.mayFire(310, "ship:A", true, false, true, true), "blocked sight bypasses final gate");
        expect(!gate.observe(311, "ship:A", true, false), "blocked sight retains confirmation");
        for (int tick = 312; tick < 322; tick++) expect(!gate.observe(tick, "ship:A", true, true), "sight returns without acquisition");
        expect(gate.observe(322, "ship:A", true, true), "sight cannot reacquire");

        gate = acquired(400, "entity:A");
        expect(!gate.observe(411, "entity:B", true, true), "target switch inherits acquisition");
        expect(!gate.mayFire(411, "entity:A", true, true, true, true), "old target accepted after switch");
        for (int tick = 412; tick < 421; tick++) expect(!gate.observe(tick, "entity:B", true, true), "new target too early");
        expect(gate.observe(421, "entity:B", true, true), "new target never acquired");

        gate = acquired(500, "A");
        expect(!gate.observe(513, "A", true, true), "skipped core ticks retain acquisition");
        for (int tick = 514; tick < 523; tick++) expect(!gate.observe(tick, "A", true, true), "gap recovery too early");
        expect(gate.observe(523, "A", true, true), "gap recovery stuck");
        expect(!gate.observe(100, "A", true, true), "world-time rewind retains acquisition");
        for (int tick = 101; tick < 110; tick++) expect(!gate.observe(tick, "A", true, true), "rewind recovery too early");
        expect(gate.observe(110, "A", true, true), "rewind recovery stuck");

        gate = new GroundIfvFireGate();
        for (int i = 0; i < 100; i++) {
            expect(!gate.observe(600, "A", true, true), "duplicate ticks speed up acquisition");
            expect(!gate.mayFire(600, "A", true, true, true, true), "duplicate ticks permit fire");
        }

        gate = acquired(700, "A");
        for (int mask = 0; mask < 16; mask++) {
            boolean valid = (mask & 1) != 0, visible = (mask & 2) != 0;
            boolean lane = (mask & 4) != 0, ready = (mask & 8) != 0;
            expect(gate.mayFire(710, "A", valid, visible, lane, ready) == (mask == 15), "volatile firing gates: " + mask);
        }
        expect(!gate.mayFire(710, null, true, true, true, true), "null target accepted");
        expect(!gate.mayFire(710, "B", true, true, true, true), "different target accepted");
        expect(!gate.mayFire(709, "A", true, true, true, true), "older tick accepted");
        expect(!gate.mayFire(711, "A", true, true, true, true), "newer unobserved tick accepted");
        gate.clear();
        expect(!gate.mayFire(710, "A", true, true, true, true), "clear retains authorization");
        expect(!gate.observe(710, "", true, true), "empty target acquired");
        expect(!gate.observe(710, null, true, true), "null target acquired");

        System.out.println("{\"suite\":\"production-fire-gate\",\"checks\":" + checks + ",\"status\":\"PASS\"}");
    }
}
