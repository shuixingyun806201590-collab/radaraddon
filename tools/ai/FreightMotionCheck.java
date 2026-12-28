package com.yourname.radaraddon.logistics.lift;

/** Pure-Java regression. Compile only FreightKind, FreightMotion and this file; no Forge or world required. */
public final class FreightMotionCheck {
    private static int assertions;

    private static void check(boolean ok, String failure) {
        assertions++;
        if (!ok) throw new AssertionError(failure);
    }

    private static void finite(FreightMotion m) {
        check(Double.isFinite(m.x + m.y + m.z + m.vx + m.vy + m.vz + m.yaw + m.pitch + m.roll),
                "non-finite position / attitude");
    }

    private static void road(double spacing, double speed) {
        FreightMotion m = new FreightMotion();
        m.launch(0, 62, 0, spacing, 0);
        double x = 0, z = 0;
        for (int i = 0; i < 250; i++) {
            double dx = i % 30 >= 15 ? spacing : 0, dz = dx == 0 ? spacing : 0;
            double goalX = x + dx, goalZ = z + dz;
            int ticks = 0;
            do {
                double ox = m.x, oz = m.z;
                boolean blocked = i % 7 == 0 && ticks < 10;
                m.step(FreightKind.TRUCK, goalX, 62 + i % 3, goalZ, i == 249, blocked ? 0 : speed, 0, 0, 0);
                finite(m);
                if (blocked) check(ox == m.x && oz == m.z && !m.reached && m.vx == 0 && m.vz == 0, "road pause");
                check(dx == 0 ? m.x == x : m.z == z, "cut a corner");
                check(++ticks <= 200, "truck stuck");
            } while (!m.reached);
            x = goalX;
            z = goalZ;
            check(Math.abs(x - m.x) + Math.abs(z - m.z) < .00001, "missed sample");
        }
        for (int i = 0; i < 10; i++) m.suspension(65, 64, 64, 63, 7, 3);
        check(m.pitch > 0 && m.roll > 0, "wheel slope");
    }

    private static void helicopter(double dx, double speed, double shipVx, double shipVz) {
        FreightMotion m = new FreightMotion();
        m.launch(0, 63, 0, dx, 160);
        int hover = 0, bank = 0, braking = 0, stable = 0;
        double maxStep = 0;
        for (int i = 0; i < 30000; i++) {
            double px = dx + shipVx * i, pz = 160 + shipVz * i;
            double deck = 74 + .25 * Math.sin(.02 * i);
            double oldY = m.y;
            m.step(FreightKind.HELICOPTER, px, deck, pz, true, speed, shipVx, .005 * Math.cos(.02 * i), shipVz);
            finite(m);
            if (i < 39) check(m.spin > 0 && m.spin < 1 && m.y == 63 && m.x == 0 && m.z == 0, "spool");
            if (m.stage == FreightMotion.RISE && Math.abs(m.y - 72) < .15) hover++;
            if (m.pitch < -7.5) bank++;
            if (m.pitch > 2) braking++;
            if (m.stage == FreightMotion.LAND && Math.hypot(m.vx - shipVx, m.vz - shipVz) < .08) stable++;
            maxStep = Math.max(maxStep, Math.abs(m.y - oldY));
            if (m.reached) {
                check(Math.hypot(m.x - px, m.z - pz) < .02 && Math.abs(m.y - deck) < .02, "ship landing");
                break;
            }
        }
        check(m.reached, "helicopter missed deck " + dx + " " + speed + " " + shipVx + " " + shipVz);
        check(hover >= 29 && bank > 0 && braking > 0 && stable > 10 && maxStep < .50,
                "heli phases " + hover + " " + bank + " " + braking + " " + stable + " " + maxStep);
    }

    private static void plane(double distance, double speed, double height) {
        FreightMotion m = new FreightMotion();
        m.launch(0, 63, 0, distance, 0);
        double highest = 0, rotate = 0, maxSink = 0, touchdown = 0;
        int braking = 0, glide = 0, flare = 0;
        for (int i = 0; i < 40000; i++) {
            double oldY = m.y, oldSpeed = Math.hypot(m.vx, m.vz);
            int stage = m.stage;
            m.step(FreightKind.PLANE, distance, height, 0, true, speed, 0, 0, 0);
            finite(m);
            if (m.stage == FreightMotion.START) {
                check(m.y == 63 && Math.hypot(m.vx, m.vz) >= oldSpeed, "runway acceleration");
            }
            if (m.stage == FreightMotion.RISE) rotate = Math.max(rotate, m.pitch);
            if (m.stage == FreightMotion.LAND) {
                if (m.y - height < 4 && m.pitch > 0) flare++;
                if (m.pitch < -2) glide++;
            }
            if (m.stage == FreightMotion.BRAKE) {
                if (stage != m.stage) touchdown = oldY - m.y;
                braking++;
                check(m.y == height, "touchdown");
            }
            highest = Math.max(highest, m.y);
            maxSink = Math.max(maxSink, oldY - m.y);
            if (m.reached) break;
        }
        String caseId = "d=" + distance + " v=" + speed + " y=" + height;
        check(m.reached && Math.abs(m.x - distance) + Math.abs(m.z) + Math.abs(m.y - height) < .001, "flight " + caseId);
        check(maxSink < .55 && touchdown < .25, "descent " + caseId + " " + maxSink + " " + touchdown);
        if (distance > 1200 || m.circuit != 0) check(highest >= 88 && rotate >= 10 && rotate <= 14 && braking > 1 && glide > 0 && flare > 0,
                "fixed wing phases " + caseId + " " + highest + " " + rotate + " " + braking + " " + glide + " " + flare);
    }

    private static void turn() {
        FreightMotion m = new FreightMotion();
        m.launch(0, 63, 0, 500, 0);
        boolean next = false, banked = false;
        for (int tick = 0; tick < 5000; tick++) {
            m.step(FreightKind.PLANE, next ? 950 : 500, 63, next ? 2100 : 0, next, 1.8, 0, 0, 0);
            if (m.reached && next) break;
            if (m.reached) next = true;
            if (Math.abs(m.roll) > 5) banked = true;
            if (m.y < 88 && !next) check(m.roll == 0, "rolled below 25");
        }
        check(next && banked && m.reached, "coordinated turn");
    }

    private static void closures() {
        long[] samples = new long[8192];
        for (int i = 0; i < samples.length; i++) samples[i] = i;
        FreightRoad gate = new FreightRoad();
        int[] calls = {0};
        long tick = 0;
        for (; tick < 3000; tick++) {
            calls[0] = 0;
            boolean clear = gate.open(samples, 0, false, tick, p -> { calls[0]++; return p != 8191; });
            check(calls[0] <= FreightRoad.BUDGET, "unbounded road scan");
            if (!clear) break;
        }
        check(gate.blocked == 8191, "never checked end");
        check(!gate.open(samples, 0, false, tick + 1, p -> true), "retry flood");
        check(gate.open(samples, 0, false, tick + 20, p -> true), "outbound did not resume");
        check(!gate.open(samples, 177, false, tick + 21, p -> p != 177), "entered newly hostile cell");
        gate.reset();
        check(gate.open(samples, 176, true, tick + 22, p -> p != 177), "broken road behind recall");
        check(!gate.open(samples, 175, true, tick + 23, p -> p != 175), "return crossed blocked sample");
        check(gate.open(samples, 175, true, tick + 43, p -> true), "return did not resume");
        check(!gate.open(new long[0], 0, false, tick + 44, p -> true), "invalid route accepted");
    }

    private static void divert(FreightKind kind, int after) {
        FreightMotion m = new FreightMotion();
        m.launch(0, 64, 0, 2500, 0);
        double speed = kind == FreightKind.HELICOPTER ? 1.35 : 2.9;
        for (int i = 0; i < after && !m.reached; i++) m.step(kind, 2500, 63, 0, true, speed, 0, 0, 0);
        double old = m.x;
        m.recall(kind);
        check(m.x == old && !m.reached, "teleported on recall");
        for (int i = 0; i < 16000 && !m.reached; i++) {
            double x = m.x, z = m.z;
            m.step(kind, 0, 64, 0, true, speed, 0, 0, 0);
            check(Math.hypot(x - m.x, z - m.z) < 3.5, "return teleport");
        }
        check(m.reached && Math.hypot(m.x, m.z) < .1 && Math.abs(m.y - 64) < .1, "failed divert " + kind + " " + after);
    }

    public static void main(String[] args) {
        closures();
        for (int tick : new int[]{5, 85, 200, 640, 920}) {
            divert(FreightKind.PLANE, tick);
            divert(FreightKind.HELICOPTER, tick);
        }
        for (double spacing : new double[]{.1, 1, 4, 12})
            for (double speed : new double[]{.17, .4, 1.1}) road(spacing, speed);
        for (double speed : new double[]{.5, 1, 1.8, 2.5})
            for (double dist : new double[]{320, 2500, 7000}) {
                helicopter(dist, speed, 0, 0);
                helicopter(dist, speed, .11, -.08);
                helicopter(dist, speed, -.2, .16);
            }
        for (double distance : new double[]{250, 570, 1500, 7000})
            for (double speed : new double[]{.7, 1.3, 2.5, 3.5})
                for (double height : new double[]{63, 68}) plane(distance, speed, height);
        for (double distance : new double[]{15, 50, 100, 150, 250, 320, 500, 1000, 1700, 2800})
            for (double height : new double[]{-1, 31, 51, 63, 75, 95, 127}) plane(distance, 2.9, height);
        turn();
        for (FreightKind kind : FreightKind.values()) {
            FreightMotion m = new FreightMotion();
            m.launch(20, kind == FreightKind.TRUCK ? 61 : 162, 0, 100, 0);
            m.vx = 1.2;
            int t = 0;
            while (!m.crash(kind, 61)) {
                finite(m);
                check(++t < 120 && m.y >= 61, "crash");
            }
            check(t > 10 && m.y == 61, "crash final state");
        }
        System.out.println("Freight motion passed " + assertions + " checks");
    }
}
