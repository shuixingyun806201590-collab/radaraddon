#!/usr/bin/env python3
"""Compile and exercise the actual camera backfill state machine without game APIs.

This verifies production Java state transitions, not Forge event ordering,
shader integration, Minecraft behavior, or the appearance of a live world.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
RELATIVE = 'src/main/java/com/yourname/radaraddon/dhground/client/DhGroundNearBackfill.java'
PACKAGE = 'com/yourname/radaraddon/dhground/client'

PROBE = '''package com.yourname.radaraddon.dhground.client;
public final class NearBackfillProbe {
    private static final long SECOND = 1_000_000_000L;
    private static final Object WORLD = new Object(), CAMERA = new Object();
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void state(DhGroundNearBackfill s, boolean active, double speed, String label) {
        check(s.active() == active, label + ": active");
        check(Double.isFinite(s.speed()) && Math.abs(s.speed() - speed) < 1e-7, label + ": speed " + s.speed());
    }
    private static void update(DhGroundNearBackfill s, double x, double y, double z, long t, boolean server) {
        s.update(WORLD, CAMERA, x, y, z, t, server);
    }
    private static DhGroundNearBackfill fast() {
        DhGroundNearBackfill s = new DhGroundNearBackfill();
        update(s, 0, 0, 0, 0, false);
        update(s, 12, 0, 0, SECOND, false);
        state(s, true, 12, "exact enter threshold");
        return s;
    }
    public static void main(String[] args) {
        DhGroundNearBackfill s = new DhGroundNearBackfill();
        state(s, false, 0, "initial state");
        update(s, 0, 0, 0, 0, false);
        state(s, false, 0, "first position is only a baseline");
        update(s, 11.999, 0, 0, SECOND, false);
        state(s, false, 11.999, "below enter threshold");
        s.reset();
        update(s, 0, 0, 0, 0, false);
        update(s, 0, 16, 0, SECOND / 2, false);
        state(s, true, 32, "pure vertical climb enables backfill");
        update(s, 0, 0, 0, SECOND, false);
        state(s, true, 32, "pure vertical dive enables backfill");
        s.reset();
        update(s, 0, 0, 0, 0, false);
        update(s, 8, 4, 8, SECOND, false);
        state(s, true, 12, "three dimensional Euclidean speed");

        s = fast();
        update(s, 12, 0, 0, 2 * SECOND, false);
        update(s, 12, 0, 0, 3 * SECOND, false);
        update(s, 12, 0, 0, 4 * SECOND, false);
        update(s, 12, 0, 0, 5 * SECOND - 1, false);
        state(s, true, 0, "slow for less than three seconds stays active");
        update(s, 12, 0, 0, 5 * SECOND, false);
        state(s, false, 0, "three continuous slow seconds exits");
        update(s, 23, 0, 0, 6 * SECOND, false);
        state(s, false, 11, "exit band alone cannot reenter");
        update(s, 35, 0, 0, 7 * SECOND, false);
        state(s, true, 12, "can reenter after exit");

        s = fast();
        update(s, 12, 0, 0, 2 * SECOND, false);
        update(s, 12, 0, 0, 3 * SECOND, false);
        update(s, 22, 0, 0, 4 * SECOND, false);
        state(s, true, 10, "exact exit threshold interrupts slow timer");
        update(s, 22, 0, 0, 5 * SECOND, false);
        update(s, 22, 0, 0, 6 * SECOND, false);
        update(s, 22, 0, 0, 7 * SECOND, false);
        state(s, true, 0, "new slow period has its own full hold");
        update(s, 22, 0, 0, 8 * SECOND, false);
        state(s, false, 0, "second slow period exits");

        s.reset();
        update(s, 0, 0, 0, 0, true);
        state(s, true, 0, "server signal works on first sample");
        update(s, 999, 999, 999, 0, false);
        state(s, false, 0, "duplicate timestamp may refresh only server signal");
        update(s, 12, 0, 0, SECOND, false);
        state(s, true, 12, "duplicate timestamp does not move local baseline");
        update(s, 9999, 9999, 9999, SECOND, false);
        state(s, true, 12, "duplicate timestamp preserves last measured speed");
        update(s, 12, 0, 0, 2 * SECOND, true);
        update(s, 12, 0, 0, 3 * SECOND, true);
        update(s, 12, 0, 0, 4 * SECOND, true);
        update(s, 12, 0, 0, 5 * SECOND, true);
        state(s, true, 0, "server remains active after local speed expires");
        update(s, 12, 0, 0, 6 * SECOND, false);
        state(s, false, 0, "server release uses current local state");

        s = fast();
        Object otherWorld = new Object(), otherCamera = new Object();
        s.update(otherWorld, CAMERA, 1000, 0, 0, 2 * SECOND, false);
        state(s, false, 0, "world identity change clears speed");
        s.update(otherWorld, CAMERA, 1012, 0, 0, 3 * SECOND, false);
        state(s, true, 12, "new world gets a fresh velocity");
        s.update(otherWorld, otherCamera, 100000, 100000, 0, 4 * SECOND, false);
        state(s, false, 0, "camera entity identity change clears speed");
        s.update(otherWorld, otherCamera, 100000, 100012, 0, 5 * SECOND, false);
        state(s, true, 12, "new camera recovers vertical motion");
        String equalWorldA = new String("world"), equalWorldB = new String("world");
        s.update(equalWorldA, CAMERA, 0, 0, 0, 6 * SECOND, false);
        s.update(equalWorldA, CAMERA, 12, 0, 0, 7 * SECOND, false);
        s.update(equalWorldB, CAMERA, 24, 0, 0, 8 * SECOND, false);
        state(s, false, 0, "world matching uses identity, not equals");

        s = fast();
        update(s, 12, 4096.001, 0, 2 * SECOND, false);
        state(s, false, 0, "vertical teleport is not flight");
        update(s, 24, 4096.001, 0, 3 * SECOND, false);
        state(s, true, 12, "movement recovers after teleport baseline");
        s.reset();
        update(s, 0, 0, 0, 0, false);
        update(s, 4096, 0, 0, 2 * SECOND, false);
        state(s, true, 2048, "exact maximum gap and distance are allowed");
        update(s, 8192, 0, 0, 4 * SECOND + 1, false);
        state(s, false, 0, "gap beyond two seconds rebuilds baseline");
        update(s, 8204, 0, 0, 5 * SECOND + 1, false);
        state(s, true, 12, "movement recovers after a long pause");
        update(s, 9000, 0, 0, SECOND, false);
        state(s, false, 0, "backward time rebuilds baseline");
        update(s, 9012, 0, 0, 2 * SECOND, false);
        state(s, true, 12, "movement recovers after time correction");

        for (double invalid : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            for (int axis = 0; axis < 3; axis++) {
                s = fast();
                update(s, axis == 0 ? invalid : 12, axis == 1 ? invalid : 0,
                        axis == 2 ? invalid : 0, 2 * SECOND, false);
                state(s, false, 0, "invalid coordinate clears local state on axis " + axis);
                update(s, 100, 0, 0, 3 * SECOND, false);
                state(s, false, 0, "valid sample after invalid coordinate is a baseline");
                update(s, 100, 12, 0, 4 * SECOND, false);
                state(s, true, 12, "valid motion recovers after invalid coordinate");
            }
        }
        update(s, Double.MAX_VALUE, Double.MAX_VALUE, 0, 5 * SECOND, false);
        update(s, -Double.MAX_VALUE, -Double.MAX_VALUE, 0, 6 * SECOND, false);
        state(s, false, 0, "overflowing displacement cannot publish infinite speed");
        update(s, Double.NaN, 0, 0, 7 * SECOND, true);
        state(s, true, 0, "invalid local sample cannot cancel explicit server activity");
        s.update(null, CAMERA, 0, 0, 0, 8 * SECOND, false);
        state(s, false, 0, "absent world drops local baseline");
        s.update(WORLD, null, 0, 0, 0, 9 * SECOND, true);
        state(s, true, 0, "absent camera leaves server decision independent");
        s.reset();
        state(s, false, 0, "reset clears server and local activity");

        update(s, 0, 0, 0, -2 * SECOND, false);
        update(s, 12, 0, 0, -SECOND, false);
        state(s, true, 12, "negative absolute nano time is valid when monotonic");
        s.reset();
        update(s, 0, 0, 0, Long.MAX_VALUE - SECOND / 2, false);
        update(s, 12, 0, 0, Long.MIN_VALUE + SECOND / 2 - 1, false);
        state(s, true, 12, "nano time subtraction tolerates clock wrap");
        System.out.println(checks + " production near-backfill checks passed");
    }
}
'''


def main():
    source = ROOT / RELATIVE
    with tempfile.TemporaryDirectory(prefix='farmesh-near-backfill-') as td:
        work = Path(td)
        package = work / PACKAGE
        package.mkdir(parents=True)
        production = package / source.name
        production.write_text(source.read_text())
        probe = package / 'NearBackfillProbe.java'
        probe.write_text(PROBE)
        classes = work / 'classes'
        # The host has Java compiler modules but no javac launcher. This is a
        # Java 17 source/bytecode check, not a complete Forge build.
        subprocess.run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main',
                        '-source', '17', '-target', '17', '-Xlint:-options',
                        '-d', str(classes), str(production), str(probe)], check=True)
        subprocess.run(['java', '-cp', str(classes),
                        'com.yourname.radaraddon.dhground.client.NearBackfillProbe'], check=True)


if __name__ == '__main__':
    main()
