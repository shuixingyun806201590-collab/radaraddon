package com.yourname.radaraddon.limb;

import java.util.Random;

/** Standalone regression for the production decision model. Requires no game or vehicle blueprint. */
public final class StalkerBrainTest {
    private final StalkerBrain brain = new StalkerBrain();
    private final StalkerSense sense = new StalkerSense();
    private static int checks;

    private static void check(boolean pass, String name) {
        checks++;
        if (!pass) throw new AssertionError(name);
    }

    private StalkerBrainTest() {
        sense.reach = 10;
        sense.range = 6;
        sense.player = sense.visible = true;
        sense.targetId = 52;
    }

    private void step() {
        brain.tick(sense);
        sense.now++;
    }

    private void detect() {
        int stopped = 0, noticed = -1;
        for (int i = 0; i < 13; i++) {
            step();
            check(brain.alert == (i == 0), "single detection pulse");
            if (brain.state != StalkerBrain.STARE) break;
            check(brain.speed == 0 && !brain.charge && !brain.grab, "pause before engaging");
            if (brain.look && noticed < 0) noticed = i;
            stopped++;
        }
        check(stopped >= 8 && stopped <= 12, "0.4 to 0.6 s stare");
        check(noticed >= 4 && noticed <= 10 && noticed < stopped, "delayed look");
    }

    private void attack() {
        detect();
        check(brain.charge && brain.feint == sense.player, "warn before action");
        for (int i = 1; i < 4; i++) {
            step();
            check(!brain.grab && !brain.charge && brain.feint == sense.player, "four tick warning");
        }
        step();
        check(brain.grab && !brain.feint && !brain.charge, "one request");
    }

    private void hunt() {
        attack();
        boolean first = brain.fling;
        sense.busy = true;
        for (int t = 0; t < 200; t++) {
            step();
            check(brain.state == StalkerBrain.ENGAGE && !brain.grab && !brain.charge && first == brain.fling,
                    "busy grab preserves throw choice");
        }
        sense.busy = false;
        double side = brain.side;
        sense.missed = true;
        for (int t = 0; t < StalkerBrain.RETRY; t++) {
            step();
            sense.missed = false;
            check(brain.state == StalkerBrain.FLANK && brain.side == -side && !brain.grab && !brain.charge,
                    "miss changes side once and delays the retry");
            check(brain.retreat == (t < 5), "back away before retry");
        }
        step();
        check(brain.charge, "warn again");
        for (int t = 0; t < 4; t++) step();
        check(brain.grab && brain.fling != first, "second action changes finishing move");
    }

    private static void bypass() {
        for (int i = 0; i < 4; i++) {
            StalkerBrainTest test = new StalkerBrainTest();
            test.sense.heavy = i == 0;
            test.sense.frontFire = i == 1;
            test.sense.covered = i == 2;
            test.sense.player = i != 3;
            test.detect();
            for (int t = 0; t < 80; t++) {
                test.step();
                check(test.brain.state == StalkerBrain.FLANK && test.brain.speed > 0 && !test.brain.grab
                        && !test.brain.charge && test.brain.high >= 0.5, "tank / suppression / cover / group");
            }
        }
    }

    private static void weather() {
        StalkerBrainTest clear = new StalkerBrainTest();
        clear.sense.range = 8;
        clear.detect();
        check(clear.brain.charge, "dry ambush distance");
        for (int i = 0; i < 2; i++) {
            StalkerBrainTest fog = new StalkerBrainTest();
            if (i == 0) fog.sense.rain = fog.sense.storm = 1;
            else fog.sense.nukeHaze = 1;
            fog.sense.range = 8;
            fog.detect();
            check(!fog.brain.charge && fog.brain.high > clear.brain.high && fog.brain.state == StalkerBrain.FLANK,
                    "storm / fallout prefers high ground and waits longer");
            fog.sense.range = 6;
            fog.step();
            check(fog.brain.charge, "fresh lunge inside reduced radius");
        }
    }

    private static void disabled() {
        for (int t = 0; t < 4; t++) {
            StalkerBrainTest test = new StalkerBrainTest();
            test.detect();
            for (int i = 0; i < 3; i++) test.step();
            test.sense.health = t == 0 ? 0.349 : 1;
            test.sense.lostLegs = t == 1 ? 1 : t == 2 ? 4 : 0;
            test.sense.tailLost = t == 3;
            double min = 4, max = 0;
            for (int i = 0; i < 30; i++) {
                test.step();
                StalkerBrain b = test.brain;
                check(b.state == StalkerBrain.CRIPPLED && b.guard == (t != 3) && b.retreat && b.climb == 0
                        && !b.grab && !b.charge && !b.feint, "wound interrupts on launch tick");
                min = Math.min(min, b.speed);
                max = Math.max(max, b.speed);
            }
            if (t == 1) check(max < 1.6 && max - min > 0.6, "one lost leg limps");
            if (t == 2) check(max == 0, "no movement with no legs");
            test.sense.lostLegs = 0;
            test.sense.tailLost = false;
            test.sense.health = 0.35;
            test.step();
            check(test.brain.state == StalkerBrain.STARE && !test.brain.grab, "repair restarts detection");
        }
    }

    private void interruption() {
        detect();
        sense.visible = false;
        for (int t = 0; t < 13; t++) {
            step();
            check(!brain.charge && !brain.grab && !brain.look, "line of sight required");
        }
        check(brain.state == StalkerBrain.STALK && brain.speed < 2, "return to patrol");
        sense.visible = true;
        detect();
        sense.now += 8;
        step();
        check(!brain.grab && brain.charge, "tick gap invalidates pending attack");
        sense.team++;
        step();
        check(brain.alert && !brain.charge && !brain.grab, "allegiance change");
        sense.targetId++;
        step();
        check(brain.alert && brain.state == StalkerBrain.STARE, "new subject");
    }

    private void random() {
        Random r = new Random(907);
        for (int i = 0; i < 40_000; i++) {
            sense.frontFire = r.nextInt(30) == 0;
            sense.covered = r.nextInt(30) == 0;
            sense.busy = r.nextInt(40) == 0;
            sense.visible = r.nextInt(40) != 0;
            sense.missed = r.nextInt(80) == 0;
            sense.rain = r.nextDouble();
            sense.nukeHaze = r.nextInt(20) == 0 ? Double.NaN : r.nextDouble();
            sense.range = r.nextInt(80) == 0 ? Double.NaN : r.nextDouble() * 9;
            step();
            check(Double.isFinite(brain.speed) && brain.speed >= 0 && brain.high >= 0 && brain.high <= 1
                    && Math.abs(brain.side) == 1, "finite intent");
            if (brain.grab) check(!sense.busy && !sense.missed && sense.visible && !sense.frontFire
                    && !sense.covered && Double.isFinite(sense.range), "validated lunge");
        }
    }

    public static void main(String[] args) {
        var priority = new StalkerBrainTest();
        priority.sense.player = false;
        priority.sense.priority = true;
        priority.sense.reach = 53;
        priority.sense.range = 17;
        for (int t=0;t<9;t++) priority.step();
        check(priority.brain.grab,"post-impact mark or shaken infantry in group");
        priority.sense.covered=true;
        for (int t=0;t<40;t++) {
            priority.step();
            check(!priority.brain.grab,"priority cannot bypass cover");
        }
        new StalkerBrainTest().hunt();
        StalkerBrainTest infantry = new StalkerBrainTest();
        infantry.sense.player = false;
        infantry.sense.isolated = true;
        infantry.hunt();
        bypass();
        weather();
        disabled();
        new StalkerBrainTest().interruption();
        new StalkerBrainTest().random();
        System.out.println("StalkerBrainTest OK " + checks);
    }
}
