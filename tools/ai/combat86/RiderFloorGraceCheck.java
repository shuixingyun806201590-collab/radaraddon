package com.yourname.radaraddon.world;

/** Deterministic seat history regression independent of the game clock. */
public final class RiderFloorGraceCheck {
    static int checks;
    static void expect(boolean valid) {
        if (!valid) throw new AssertionError("case " + checks);
        checks++;
    }

    public static void main(String[] args) {
        RiderTrack t = new RiderTrack();
        t.dimension = 44;
        for (int mount : new int[]{0, 1, 42, Integer.MAX_VALUE}) {
            t.forget();
            t.sampleSeat(mount, false);
            expect(!t.floorGrace(mount, 44, 100, 30));
            t.sampleSeat(mount, true);
            t.ownTick = 100;
            expect(t.movingSeat == mount);
            // The previous tick can span seconds. The measured current tick matters.
            for (long tick = 101; tick <= 140; tick++) {
                t.sampleSeat(mount, false);
                expect(t.movingSeat == -1);
                expect(t.floorGrace(mount, 44, tick, 30) == (tick <= 130));
                expect(!t.floorGrace(mount, 45, tick, 30));
                expect(!t.floorGrace(mount ^ 1, 44, tick, 30));
            }
            t.sampleSeat(mount, true);
            t.ownTick = 150;
            expect(!t.floorGrace(mount, 44, 149, 30));
            t.sampleSeat(-1, false);
            t.sampleSeat(mount, false);
            expect(!t.floorGrace(mount, 44, 151, 30));
            t.sampleSeat(mount, true);
            t.sampleSeat(mount ^ 1, false);
            expect(!t.floorGrace(mount, 44, 151, 30));
            t.sampleSeat(mount, true);
            t.forget();
            expect(!t.floorGrace(mount, 44, 151, 30));
        }
        System.out.println("PASS " + checks + " rider floor handoff checks");
    }
}
