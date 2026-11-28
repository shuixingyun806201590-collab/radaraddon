import com.yourname.radaraddon.firecontrol.norden.NordenBallistics;
import com.yourname.radaraddon.firecontrol.norden.NordenImpact;
import com.yourname.radaraddon.firecontrol.norden.NordenReleaseClock;
import com.yourname.radaraddon.firecontrol.norden.NordenSync;
import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.munition.BombDrag;
import com.yourname.radaraddon.munition.BombReleaseKinematics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * NB-1 Norden bombsight offline checks. The reference ("true entity") is written here independently of the solver from the game
 * code as read on integrate-20261014@e8cd7993:
 * <ul>
 * <li>VS aircraft: rigid body integrated in 3 physics sub-steps per game tick (60 Hz); the game tick reads the latest pose,
 * velocity and omega (VS2ReflectionHelper.getPointWorldVelocity = v + omega x r).</li>
 * <li>Release (BombDropSafe.finishDrop + RackVsLaunch.resolveBombDrop): rack drop point 0.15 along the facing, -0.55 under the rack
 * floor (x+0.5, z+0.5), shipyard to world; delta = cap64(point velocity / 20) + down * 0.32 + hang * 0.12; no-physics on.</li>
 * <li>Server tick order: entity loop (tickCount++, AbstractArrow.tick wrapped by BombAero.before/after) -> block entities (the
 * bombsight releases here) -> level END (BreadMissileVsSafety.tickLaunchNoclip: delta.y -= 0.05 while tickCount < 8, no-physics off
 * after).</li>
 * <li>AbstractArrow.tick in air: pos += delta (clipped against the target's top face), delta *= 0.99F, delta.y -= 0.05F unless
 * no-physics; BombAero.after then, if that was the plain air update, sets delta = BombBallistics.step(delta at tick start, new y).</li>
 * </ul>
 * Pass/fail gates are printed with every number. Exit code 1 on any failure.
 */
public class NordenChecks {
    static int checks, fails;
    static final boolean LEGACY = Boolean.getBoolean("norden.legacy");

    static void check(boolean ok, String name) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL " + name); }
    }

    // ---------------------------------------------------------------------------------------------------------------- vectors
    static double[] v(double x, double y, double z) { return new double[]{x, y, z}; }
    static double[] add(double[] a, double[] b) { return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]); }
    static double[] sub(double[] a, double[] b) { return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]); }
    static double[] mul(double[] a, double k) { return v(a[0] * k, a[1] * k, a[2] * k); }
    static double len(double[] a) { return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); }
    static double[] unit(double[] a) { double l = len(a); return mul(a, 1 / l); }
    static double[] cross(double[] a, double[] b) { return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]); }
    static double[] rot(double[][] m, double[] a) {
        return v(m[0][0] * a[0] + m[0][1] * a[1] + m[0][2] * a[2], m[1][0] * a[0] + m[1][1] * a[1] + m[1][2] * a[2],
                m[2][0] * a[0] + m[2][1] * a[1] + m[2][2] * a[2]);
    }

    /** Ship-local to world rotation: local +z is the nose; yaw in MC degrees (forward (-sin y, 0, cos y)), pitch nose-up +, roll. */
    static double[][] attitude(double yawDeg, double pitchDeg, double rollDeg) {
        double a = Math.toRadians(-yawDeg), t = Math.toRadians(-pitchDeg), r = Math.toRadians(rollDeg);
        double[][] ry = {{Math.cos(a), 0, Math.sin(a)}, {0, 1, 0}, {-Math.sin(a), 0, Math.cos(a)}};
        double[][] rx = {{1, 0, 0}, {0, Math.cos(t), -Math.sin(t)}, {0, Math.sin(t), Math.cos(t)}};
        double[][] rz = {{Math.cos(r), -Math.sin(r), 0}, {Math.sin(r), Math.cos(r), 0}, {0, 0, 1}};
        return mm(ry, mm(rx, rz));
    }

    static double[][] mm(double[][] p, double[][] q) {
        double[][] o = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) o[i][j] += p[i][k] * q[k][j];
        return o;
    }

    // ---------------------------------------------------------------------------------------------------------------- aircraft
    /** VS-like aircraft. Units inside: blocks and seconds (VS), the game reads per tick. */
    static final class Aircraft {
        double[] pos, vel; // COM, blocks, blocks/s
        double yaw, pitch, roll, pitchRate, yawRate, rollAmp, rollFreq, accel;
        double time;
        double[][] R;
        double[] omega = v(0, 0, 0);
        final double[] rackLocal = v(1.5, -1.6, 0.8); // rack block corner (shipyard offset from COM, before +0.5 x/z)
        final double[] sightLocal = v(0, -0.6, 4.0);
        double crab; // heading offset from the velocity direction (degrees): sideslip, the only drift this game has

        Aircraft(double alt, double speed, double flightPathDeg, double headingDeg, double crab) {
            this.pos = v(0, alt, 0);
            double g = Math.toRadians(flightPathDeg), h = Math.toRadians(headingDeg);
            this.vel = v(-Math.sin(h) * Math.cos(g) * speed, Math.sin(g) * speed, Math.cos(h) * Math.cos(g) * speed);
            this.yaw = headingDeg + crab;
            this.pitch = flightPathDeg;
            this.crab = crab;
            this.R = attitude(yaw, pitch, 0);
        }

        /** One game tick of VS physics: 3 sub-steps at 60 Hz. */
        void tick() {
            for (int s = 0; s < 3; s++) {
                double dt = 1 / 60.0;
                double[] dir = unit(vel);
                vel = add(vel, mul(dir, accel * dt));
                if (pitchRate != 0) {
                    // rotate the velocity in the vertical plane with the nose
                    double sp = len(vel), hz = Math.hypot(vel[0], vel[2]);
                    double fp = Math.atan2(vel[1], hz) + Math.toRadians(pitchRate) * dt;
                    double hx = vel[0] / hz, hzz = vel[2] / hz;
                    vel = v(hx * Math.cos(fp) * sp, Math.sin(fp) * sp, hzz * Math.cos(fp) * sp);
                    pitch += pitchRate * dt;
                }
                if (yawRate != 0) {
                    double a = Math.toRadians(yawRate) * dt, c = Math.cos(a), sn = Math.sin(a);
                    // MC yaw + is clockwise from above: rotate (x,z) so that yaw increases
                    double nx = vel[0] * c - vel[2] * sn, nz = vel[0] * sn + vel[2] * c;
                    vel = v(nx, vel[1], nz);
                    yaw += yawRate * dt;
                }
                pos = add(pos, mul(vel, dt));
                time += dt;
            }
            roll = rollAmp * Math.sin(time * rollFreq);
            double rollRate = rollAmp * rollFreq * Math.cos(time * rollFreq);
            R = attitude(yaw, pitch, roll);
            double[] fwd = rot(R, v(0, 0, 1));
            double[] upW = v(0, 1, 0);
            omega = add(add(mul(upW, -Math.toRadians(yawRate)), mul(rot(R, v(1, 0, 0)), -Math.toRadians(pitchRate))),
                    mul(fwd, Math.toRadians(rollRate)));
        }

        double[] toWorld(double[] local) { return add(pos, rot(R, local)); }
        double[] pointVel(double[] world) { return add(vel, cross(omega, sub(world, pos))); }

        /** RackVsLaunch.resolveBombDrop on a rack facing local +z with no tune pitch: spawn, hang (world). */
        double[] rackSpawn() {
            double[] yard = add(rackLocal, v(0.5 + 0 * 0.15, -0.55, 0.5 + 1 * 0.15));
            return toWorld(yard);
        }
        double[] hang() { return unit(rot(R, v(0, 0, 1))); }
        double[] down() { return unit(rot(R, v(0, -1, 0))); }
        double[] sight() { return toWorld(sightLocal); }
    }

    // ---------------------------------------------------------------------------------------------------------------- bomb entity
    static final class Bomb {
        double[] pos, delta;
        int tickCount;
        boolean noPhysics = true, landed;
        double k0;
        double[] hit;
        double hitTick;
        int bornTick;
    }

    static final double VANILLA_INERTIA = 0.99F, VANILLA_GRAVITY = 0.05F;

    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-7; }

    /** AbstractArrow.tick in free air wrapped by BombAero.before/after; impact against the plane y = ty. */
    static void entityTick(Bomb b, double ty, int serverTick) {
        if (b.landed) return;
        b.tickCount++;
        double[] s = b.delta.clone(); // BombAero.before: SX
        double[] p = b.pos, mv = b.delta;
        double ny = p[1] + mv[1];
        if (ny <= ty && mv[1] < 0) { // level.clip hit on the top face
            double f = (ty - p[1]) / mv[1];
            b.hit = v(p[0] + mv[0] * f, ty, p[2] + mv[2] * f);
            b.hitTick = (serverTick - b.bornTick) - 1 + f;
            b.landed = true;
            return;
        }
        b.pos = add(p, mv);
        double[] d = mul(mv, VANILLA_INERTIA);
        if (!b.noPhysics) d[1] -= VANILLA_GRAVITY;
        // BombAero.after: plain air update?
        double ex = s[0] * VANILLA_INERTIA, ey = s[1] * VANILLA_INERTIA, ez = s[2] * VANILLA_INERTIA;
        boolean plain = near(d[0], ex) && near(d[2], ez) && (near(d[1], ey - VANILLA_GRAVITY) || near(d[1], ey));
        if (plain) {
            BombBallistics.step(s, b.pos[1], b.k0);
            d = s;
        }
        b.delta = d;
    }

    /** BreadMissileVsSafety.tickLaunchNoclip at level END. */
    static void levelEnd(Bomb b) {
        if (b.landed) return;
        boolean keep = b.tickCount < 8; // EJECT_NOCLIP_TICKS; the rack is clear of the hull in these tests
        if (keep) { b.noPhysics = true; b.delta[1] -= 0.05; } // ARROW_GRAVITY
        else b.noPhysics = false;
    }

    /** BombDropSafe.finishDrop as read: independent of BombReleaseKinematics. */
    static Bomb spawn(Aircraft a, double k0, int serverTick) {
        Bomb b = new Bomb();
        b.k0 = k0;
        b.pos = a.rackSpawn();
        double[] pt = mul(a.pointVel(b.pos), 1 / 20.0);
        if (len(pt) > 64) pt = mul(unit(pt), 64);
        b.delta = add(add(pt, mul(a.down(), 0.32)), mul(a.hang(), 0.12));
        b.bornTick = serverTick;
        return b;
    }

    // ---------------------------------------------------------------------------------------------------------------- the sight
    /** What the bombsight block entity computes from the server's reads this tick. */
    static NordenImpact predict(Aircraft a, double[] spawnOverride, double[] platformOverride, double k0, double ty) {
        double[] sp = spawnOverride != null ? spawnOverride : a.rackSpawn();
        double[] plat = platformOverride != null ? platformOverride : mul(a.pointVel(sp), 1 / 20.0);
        if (LEGACY) {
            // Old code: the existing pure flight law from the spawn with the aircraft velocity only (no rack push, no launch no-clip)
            double[] r = BombBallistics.impact(sp[0], sp[1], sp[2], plat[0], plat[1], plat[2], ty, k0, 2400);
            return r == null ? null : new NordenImpact(r[0], ty, r[1], r[2], 0, 0, 0);
        }
        return NordenBallistics.release(sp, plat, a.down(), a.hang(), k0, ty, NordenBallistics.PHASE_BLOCK_ENTITY);
    }

    static final class Scenario {
        String name; double alt, speed, path, crab, pitchRate, yawRate, rollAmp, accel, ty; BombDrag drag;
        Scenario(String name, double alt, double speed, double path, double crab, BombDrag drag, double ty) {
            this.name = name; this.alt = alt; this.speed = speed; this.path = path; this.crab = crab; this.drag = drag; this.ty = ty;
        }
        Aircraft plane() {
            Aircraft a = new Aircraft(ty + alt, speed, path, 25, crab);
            a.pitchRate = pitchRate; a.yawRate = yawRate; a.rollAmp = rollAmp; a.rollFreq = 2.1; a.accel = accel;
            return a;
        }
        public String toString() {
            return String.format(Locale.ROOT, "%s[h=%.0f v=%.0f path=%.0f crab=%.0f q=%.1f r=%.1f roll=%.1f %s ty=%.0f]", name, alt, speed,
                    path, crab, pitchRate, yawRate, rollAmp, drag, ty);
        }
    }

    static List<Scenario> scenarios() {
        List<Scenario> l = new ArrayList<>();
        double[] alts = {40, 100, 220, 450};
        double[] speeds = {20, 45, 80, 140, 220};
        double[] paths = {0, -10, -30, 15};
        BombDrag[] drags = BombDrag.values();
        double[] tys = {64, 140};
        for (double h : alts) for (double s : speeds) for (double p : paths) for (BombDrag d : drags) for (double ty : tys) {
            if (p > 0 && s < 45) continue; // no slow toss
            Scenario sc = new Scenario("grid", h, s, p, (Math.abs(h * 7 + s) % 3) * 4 - 4, d, ty);
            sc.rollAmp = (s % 2 == 0) ? 1.5 : 0.0;
            l.add(sc);
        }
        Scenario dive = new Scenario("pull", 200, 120, -35, 0, BombDrag.NORMAL, 64); dive.pitchRate = 4; l.add(dive);
        Scenario turn = new Scenario("turn", 150, 90, 0, 3, BombDrag.LOW, 64); turn.yawRate = 3; l.add(turn);
        Scenario acc = new Scenario("accel", 180, 70, -20, 0, BombDrag.HIGH, 64); acc.accel = 6; l.add(acc);
        Scenario fast = new Scenario("cap", 300, 560, -5, 0, BombDrag.LOW, 64); l.add(fast);
        return l;
    }

    static double pct(List<Double> v, double q) {
        List<Double> c = new ArrayList<>(v);
        Collections.sort(c);
        return c.isEmpty() ? 0 : c.get((int) Math.round((c.size() - 1) * q));
    }

    static void stats(String name, List<Double> v, String unit) {
        System.out.printf(Locale.ROOT, "%-34s n=%d median=%.4f p90=%.4f max=%.4f %s%n", name, v.size(), pct(v, .5), pct(v, .9), pct(v, 1), unit);
    }

    // ---------------------------------------------------------------------------------------------------------------- A: prediction
    /** Release at tick 5; the solver's impact vs the reference entity's. */
    static void predictionAccuracy() {
        List<Double> err = new ArrayList<>(), tErr = new ArrayList<>();
        int none = 0;
        for (Scenario sc : scenarios()) {
            Aircraft a = sc.plane();
            Bomb bomb = null;
            NordenImpact pred = null;
            for (int t = 1; t < 3000; t++) {
                a.tick();
                if (bomb != null) entityTick(bomb, sc.ty, t);
                if (t == Math.min(5, releaseTickFor(sc))) { pred = predict(a, null, null, sc.drag.k0, sc.ty); bomb = spawn(a, sc.drag.k0, t); }
                if (bomb != null) levelEnd(bomb);
                if (bomb != null && bomb.landed) break;
            }
            if (pred == null || bomb == null || !bomb.landed) { none++; check(false, "A no impact " + sc); continue; }
            double e = Math.hypot(pred.x - bomb.hit[0], pred.z - bomb.hit[2]);
            err.add(e);
            tErr.add(Math.abs(pred.ticks - bomb.hitTick));
            check(e <= 0.05, String.format(Locale.ROOT, "A impact error %.4f > 0.05 %s", e, sc));
            check(Math.abs(pred.ticks - bomb.hitTick) <= 0.01, "A fall-time error " + sc);
        }
        stats("A predicted vs true impact", err, "blocks (gate <= 0.05)");
        stats("A predicted vs true fall time", tErr, "ticks (gate <= 0.01)");
        System.out.println("A scenarios without impact: " + none);
    }

    // ---------------------------------------------------------------------------------------------------------------- B: release
    /** Fly at a target placed by a reference drop at tick 60 + a fractional tick; the sight times the release. */
    static double[] releaseRun(Scenario sc, double frac, int sticks, int interval, boolean useSync, Random rnd, List<Double> syncErr) {
        // 1) Place the target: true impact of releases at ticks R-1 and R, interpolated by frac. R is early enough that a diving
        //    aircraft is still at least half its height over the target.
        int rt = releaseTickFor(sc);
        double[] i59 = trueImpactAt(sc, rt - 1), i60 = trueImpactAt(sc, rt);
        if (i59 == null || i60 == null) return null;
        double[] target = add(i59, mul(sub(i60, i59), frac));
        // the stick is centred on the target: the middle of the train falls on it
        double lead = (sticks - 1) / 2.0 * interval;
        double[] tgt = target;
        if (sticks > 1) tgt = add(i59, mul(sub(i60, i59), frac + lead));
        // 2) Fly it with the sight
        Aircraft a = sc.plane();
        List<Bomb> bombs = new ArrayList<>();
        double[] prevSpawn = null, prevPlat = null;
        NordenSync sync = new NordenSync();
        int released = 0, nextAt = -1;
        double[] out = new double[5];
        for (int t = 1; t < 4000; t++) {
            a.tick();
            for (Bomb b : bombs) entityTick(b, sc.ty, t);
            // block entity tick: the sight
            double[] sp = a.rackSpawn();
            double[] plat = mul(a.pointVel(sp), 1 / 20.0);
            if (useSync) {
                double[] eye = a.sight();
                double[] los = unit(sub(v(tgt[0], sc.ty, tgt[2]), eye));
                // operator holding the cross: 0.03 deg jitter
                double j = Math.toRadians(0.03);
                los = unit(add(los, v(rnd.nextGaussian() * j, rnd.nextGaussian() * j, rnd.nextGaussian() * j)));
                sync.add(t, eye[1] - sc.ty, los[0], los[1], los[2]);
                if (sync.solved()) {
                    double[] truth = mul(a.pointVel(eye), 1 / 20.0);
                    if (syncErr != null && sync.samples() >= NordenSync.WINDOW)
                        syncErr.add(Math.hypot(sync.groundVx() - truth[0], sync.groundVz() - truth[2]) / Math.max(1e-6, Math.hypot(truth[0], truth[2])));
                    // hardcore: the sight's own ground speed and climb; omega x r of the rack is not known to it
                    plat = v(sync.groundVx(), sync.climb(), sync.groundVz());
                } else { prevSpawn = sp; prevPlat = null; for (Bomb b : bombs) levelEnd(b); continue; }
            }
            if (prevSpawn != null && released < sticks) {
                // next tick: spawn stepped by its measured displacement, velocity by its measured change (both from the last tick)
                double[] dsp = sub(sp, prevSpawn), dpl = prevPlat == null ? v(0, 0, 0) : sub(plat, prevPlat);
                NordenImpact now = predict(a, sp, plat, sc.drag.k0, sc.ty);
                NordenImpact next = predict(a, add(sp, dsp), add(plat, dpl), sc.drag.k0, sc.ty);
                NordenReleaseClock.decide(tgt[0], tgt[2], now, next, lead, out);
                boolean go = released == 0 ? out[0] == NordenReleaseClock.RELEASE : t >= nextAt;
                if (go) {
                    bombs.add(spawn(a, sc.drag.k0, t));
                    released++;
                    nextAt = t + interval;
                }
            }
            prevSpawn = sp;
            prevPlat = plat;
            for (Bomb b : bombs) levelEnd(b);
            boolean all = released == sticks;
            for (Bomb b : bombs) all &= b.landed;
            if (all) break;
        }
        if (released < sticks) return null;
        double sx = 0, sz = 0;
        for (Bomb b : bombs) { sx += b.hit[0]; sz += b.hit[2]; }
        sx /= bombs.size(); sz /= bombs.size();
        double step = len(v(i60[0] - i59[0], 0, i60[2] - i59[2]));
        return new double[]{Math.hypot(sx - tgt[0], sz - tgt[2]), step};
    }

    static int releaseTickFor(Scenario sc) {
        double sink = Math.max(0, -Math.sin(Math.toRadians(sc.path)) * sc.speed / 20.0);
        int r = sink < 1e-9 ? 60 : (int) Math.floor(sc.alt * 0.5 / sink);
        return Math.max(3, Math.min(60, r));
    }

    static double[] trueImpactAt(Scenario sc, int releaseTick) {
        Aircraft a = sc.plane();
        Bomb b = null;
        for (int t = 1; t < 4000; t++) {
            a.tick();
            if (b != null) entityTick(b, sc.ty, t);
            if (t == releaseTick) b = spawn(a, sc.drag.k0, t);
            if (b != null) { levelEnd(b); if (b.landed) return b.hit; }
        }
        return null;
    }

    static void releaseTiming() {
        Random rnd = new Random(1102);
        List<Double> miss = new ArrayList<>(), missOverStep = new ArrayList<>();
        int n = 0;
        for (Scenario sc : scenarios()) {
            if ((n++ % 2) != 0) continue; // half the grid keeps the run short
            double frac = rnd.nextDouble();
            double[] r = releaseRun(sc, frac, 1, 0, false, rnd, null);
            if (r == null) { check(false, "B no release " + sc); continue; }
            miss.add(r[0]);
            missOverStep.add(r[0] / Math.max(1e-6, r[1]));
            double gate = 0.5 * r[1] + 0.25;
            check(r[0] <= gate, String.format(Locale.ROOT, "B miss %.3f > %.3f (half a tick of impact travel %.3f) %s", r[0], gate, r[1], sc));
        }
        stats("B single release miss", miss, "blocks");
        stats("B miss / impact travel per tick", missOverStep, "(gate <= 0.5 + 0.25 blocks)");
    }

    static void stickRelease() {
        Random rnd = new Random(7);
        List<Double> miss = new ArrayList<>();
        Scenario[] list = {new Scenario("stick", 150, 60, 0, 0, BombDrag.NORMAL, 64), new Scenario("stick", 300, 110, -10, 4, BombDrag.LOW, 64),
                new Scenario("stick", 80, 40, 0, 0, BombDrag.HIGH, 140)};
        for (Scenario sc : list) {
            double[] r = releaseRun(sc, 0.4, 4, 3, false, rnd, null);
            if (r == null) { check(false, "C stick no release " + sc); continue; }
            miss.add(r[0]);
            double gate = 0.5 * r[1] + 0.6;
            check(r[0] <= gate, String.format(Locale.ROOT, "C stick centre miss %.3f > %.3f %s", r[0], gate, sc));
        }
        stats("C stick (4 x 3 ticks) centre miss", miss, "blocks");
    }

    // ---------------------------------------------------------------------------------------------------------------- D: sync
    static void syncSolution() {
        Random rnd = new Random(42);
        List<Double> rel = new ArrayList<>(), drift = new ArrayList<>();
        double[][] cases = {{100, 40, 0}, {200, 80, 6}, {300, 120, -8}, {60, 25, 0}, {400, 200, 3}};
        for (double[] c : cases) {
            Aircraft a = new Aircraft(64 + c[0], c[1], 0, 30, c[2]);
            // target well ahead on the track
            double[] eye0 = a.sight();
            double[] tgt = add(eye0, mul(v(a.vel[0], 0, a.vel[2]), (c[0] / 20.0)));
            tgt[1] = 64;
            NordenSync s = new NordenSync();
            for (int t = 1; t <= 80; t++) {
                a.tick();
                double[] eye = a.sight();
                double[] los = unit(sub(tgt, eye));
                double j = Math.toRadians(0.03);
                los = unit(add(los, v(rnd.nextGaussian() * j, rnd.nextGaussian() * j, rnd.nextGaussian() * j)));
                s.add(t, eye[1] - 64, los[0], los[1], los[2]);
            }
            double tvx = a.vel[0] / 20, tvz = a.vel[2] / 20;
            double e = Math.hypot(s.groundVx() - tvx, s.groundVz() - tvz) / Math.hypot(tvx, tvz);
            rel.add(e);
            double dTrue = NordenSync.driftDeg(tvx, tvz, a.yaw), dEst = NordenSync.driftDeg(s.groundVx(), s.groundVz(), a.yaw);
            drift.add(Math.abs(dEst - dTrue));
            check(e <= 0.02, String.format(Locale.ROOT, "D sync ground speed error %.4f > 2%% case h=%.0f v=%.0f", e, c[0], c[1]));
            check(Math.abs(dEst - dTrue) <= 0.5, String.format(Locale.ROOT, "D drift error %.3f deg > 0.5", Math.abs(dEst - dTrue)));
            check(Math.abs(dTrue + c[2]) < 1e-6, "D drift equals -crab (heading = track + crab)");
        }
        stats("D sync ground-speed error", rel, "fraction (gate <= 0.02)");
        stats("D sync drift error", drift, "deg (gate <= 0.5)");
        // the LOS-rate law itself: V = h * dθ/dt / sin²θ along track
        double h = 200, vg = 3.0, d0 = 600;
        double th0 = Math.atan2(h, d0), th1 = Math.atan2(h, d0 - vg);
        double vRate = h * (th1 - th0) / Math.pow(Math.sin((th0 + th1) / 2), 2);
        check(Math.abs(vRate - vg) / vg < 1e-3, "D LOS-rate identity V = h theta' / sin^2 theta");
        System.out.printf(Locale.ROOT, "D LOS-rate identity: V=%.5f from theta rate (true %.5f)%n", vRate, vg);
    }

    /** Hardcore: the sight times the release with its own synced ground speed instead of the VS velocity. */
    static void syncRelease() {
        Random rnd = new Random(11);
        List<Double> miss = new ArrayList<>(), se = new ArrayList<>();
        Scenario[] list = {new Scenario("sync", 120, 45, 0, 0, BombDrag.NORMAL, 64), new Scenario("sync", 220, 80, 0, 5, BombDrag.LOW, 64),
                new Scenario("sync", 80, 30, 0, -3, BombDrag.HIGH, 64), new Scenario("sync", 300, 120, 0, 0, BombDrag.NORMAL, 140)};
        for (Scenario sc : list) {
            double[] r = releaseRun(sc, 0.5, 1, 0, true, rnd, se);
            if (r == null) { check(false, "E sync no release " + sc); continue; }
            miss.add(r[0]);
            double gate = 0.5 * r[1] + 1.5;
            check(r[0] <= gate, String.format(Locale.ROOT, "E synced release miss %.3f > %.3f %s", r[0], gate, sc));
        }
        stats("E synced (hardcore) release miss", miss, "blocks (gate <= half tick + 1.5)");
        stats("E sync speed error during the run", se, "fraction");
    }

    // ---------------------------------------------------------------------------------------------------------------- F: clock
    static void clockUnits() {
        double[] out = new double[5];
        NordenImpact now = new NordenImpact(0, 64, 0, 100, 0, -1, 0), next = new NordenImpact(0, 64, 4, 100, 0, -1, 0);
        NordenReleaseClock.decide(0, 40, now, next, 0, out);
        check(out[0] == NordenReleaseClock.WAIT && Math.abs(out[1] - 10) < 1e-9, "F 40 blocks ahead at 4/tick = 10 ticks, wait");
        NordenReleaseClock.decide(0, 1.9, now, next, 0, out);
        check(out[0] == NordenReleaseClock.RELEASE, "F within half a tick: release");
        NordenReleaseClock.decide(0, 2.1, now, next, 0, out);
        check(out[0] == NordenReleaseClock.WAIT, "F just over half a tick: wait for the next tick");
        NordenReleaseClock.decide(0, -12, now, next, 0, out);
        check(out[0] == NordenReleaseClock.LATE, "F target behind the impact point: late, no release");
        NordenReleaseClock.decide(3, 20, now, next, 0, out);
        check(Math.abs(out[3] - -3) < 1e-9 || Math.abs(out[3] - 3) < 1e-9, "F cross-track magnitude");
        // moving south (+z): right of the track is west (-x)
        NordenReleaseClock.decide(-3, 20, now, next, 0, out);
        check(out[3] > 0, "F target west of a southbound track is right of it");
        NordenReleaseClock.decide(0, 20, now, next, 3, out);
        check(Math.abs(out[1] - 2) < 1e-9, "F lead shifts the release earlier");
    }

    // ---------------------------------------------------------------------------------------------------------------- G: terrain
    /** True landing point of a reference bomb on terrain: the first point of a move segment under the ground (bisection). */
    static double[] trueOnTerrain(Scenario sc, int releaseTick, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, NordenImpact[] pred) {
        return landOnTerrain(sc, releaseTick, gr, pred, false, 0);
    }

    /**
     * packet = false: the bombsight's release in the block-entity tick of releaseTick. packet = true (CCIP-1): the HUD fire packet
     * handled from the server task queue between ticks releaseTick-1 and releaseTick, i.e. with the aircraft state at the end of
     * releaseTick-1, the bomb added before the entity loop of releaseTick (it ticks that tick; END no-clip from age 1).
     */
    static double[] landOnTerrain(Scenario sc, int releaseTick, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, NordenImpact[] pred,
            boolean packet, int burstAge) {
        return landOnTerrain(sc, releaseTick, gr, pred, packet, burstAge, 0, null);
    }

    /** CLU-1: hob > 0 = the canister carries a height of burst; burstOut (if given) gets {x, y, z, tick, vx, vy, vz, AGL the tick before}. */
    static double[] landOnTerrain(Scenario sc, int releaseTick, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, NordenImpact[] pred,
            boolean packet, int burstAge, int hob, double[] burstOut) {
        Aircraft a = sc.plane();
        Bomb b = null;
        for (int t = 1; t < 4000; t++) {
            a.tick();
            if (b != null) {
                // entityTick with a terrain clip instead of the plane
                b.tickCount++;
                double[] s0 = b.delta.clone(), p = b.pos, mv = b.delta;
                double lo = 0, hi = -1;
                for (int k = 1; k <= 32; k++) {
                    double f = k / 32.0, x = p[0] + mv[0] * f, y = p[1] + mv[1] * f, z = p[2] + mv[2] * f;
                    if (y <= gr.at(x, z)) { hi = f; lo = (k - 1) / 32.0; break; }
                }
                if (hi > 0) {
                    for (int it = 0; it < 30; it++) {
                        double m = (lo + hi) / 2, x = p[0] + mv[0] * m, y = p[1] + mv[1] * m, z = p[2] + mv[2] * m;
                        if (y <= gr.at(x, z)) hi = m; else lo = m;
                    }
                    return v(p[0] + mv[0] * hi, p[1] + mv[1] * hi, p[2] + mv[2] * hi);
                }
                b.pos = add(p, mv);
                BombBallistics.step(s0, b.pos[1], b.k0);
                b.delta = s0;
                // ClusterbombtansheEntity.tick: after the move, ClusterSubOps.tickAirburst counts this tick and opens at burstAge;
                // since 11-05 the bomblets fall from there with the canister's velocity and go off on the ground
                if (burstAge > 0 && fuzeOpens(b.tickCount, b.pos, gr, hob, burstAge)) {
                    if (burstOut != null) {
                        System.arraycopy(b.pos, 0, burstOut, 0, 3); burstOut[3] = b.tickCount; System.arraycopy(b.delta, 0, burstOut, 4, 3);
                        burstOut[7] = p[1] - gr.at(p[0], p[2]);
                    }
                    return bombletLand(b.pos, b.delta, gr);
                }
            }
            if (!packet && t == releaseTick) {
                pred[0] = NordenBallistics.onGround(a.rackSpawn(), mul(a.pointVel(a.rackSpawn()), 1 / 20.0), a.down(), a.hang(), sc.drag.k0, gr,
                        63, NordenBallistics.PHASE_BLOCK_ENTITY, new boolean[1]);
                b = spawn(a, sc.drag.k0, t);
            }
            if (b != null) levelEnd(b);
            if (packet && t == releaseTick - 1) { // between ticks: after this tick's END, before the next tick's entity loop
                pred[0] = ccipPredict(a, sc.drag.k0, gr, burstAge, hob);
                b = spawn(a, sc.drag.k0, t + 1);
            }
        }
        return null;
    }

    /** ClusterSubOps.scatter + advance as read (11-05): the middle bomblet of a burst, from the burst point to its ground contact. */
    static double[] bombletLand(double[] p0, double[] v0, com.yourname.radaraddon.firecontrol.norden.NordenGround gr) {
        double vx = v0[0], vy = v0[1], vz = v0[2], s = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (s * s > 64) { vx = vx / s * 8; vy = vy / s * 8; vz = vz / s * 8; } // openCanister: bound the parent velocity
        vy = Math.min(-.1, vy);                                                 // scatter: Math.min(-.1, inherited.y)
        double x = p0[0], y = p0[1] + 0.7, z = p0[2];                          // oy = centre.y + rng * 1.4: its mean
        for (int age = 1; age <= 1200; age++) {
            vy = Math.max(-4.0, vy - .05);                                      // advance
            double lo = 0, hi = -1;
            for (int k = 1; k <= 32; k++) {
                double f = k / 32.0;
                if (y + vy * f <= gr.at(x + vx * f, z + vz * f)) { hi = f; lo = (k - 1) / 32.0; break; }
            }
            if (hi > 0) {
                for (int it = 0; it < 30; it++) { double m = (lo + hi) / 2; if (y + vy * m <= gr.at(x + vx * m, z + vz * m)) hi = m; else lo = m; }
                return v(x + vx * hi, y + vy * hi, z + vz * hi);
            }
            x += vx; y += vy; z += vz;
            vx *= .99; vz *= .99;
        }
        return null;
    }

    /** What the CCIP service computes at the END of the tick before the packet release. --legacy: the WSO CCRP's vacuum pipper. */
    static NordenImpact ccipPredict(Aircraft a, double k0, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, int burstAge) {
        return ccipPredict(a, k0, gr, burstAge, 0);
    }

    static NordenImpact ccipPredict(Aircraft a, double k0, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, int burstAge, int hob) {
        if (LEGACY) {
            // AirborneFcrHud.predictedImpact: centre of mass, its velocity, fall time sqrt(2h/20), no drag / rack push / no-clip.
            // Given the true ground height under the aircraft (more than the HUD knows).
            double gy = gr.at(a.pos[0], a.pos[2]);
            double alt = Math.max(8.0, a.pos[1] - gy), fallT = Math.sqrt(2.0 * alt / 20.0);
            return new NordenImpact(a.pos[0] + a.vel[0] * fallT, gy, a.pos[2] + a.vel[2] * fallT, fallT * 20, 0, 0, 0);
        }
        NordenImpact can = com.yourname.radaraddon.firecontrol.norden.NordenCcip.releaseNow(a.rackSpawn(), mul(a.pointVel(a.rackSpawn()), 1 / 20.0),
                a.down(), a.hang(), k0, gr, 63, new boolean[1], burstAge, hob);
        lastCanister = can;
        return com.yourname.radaraddon.firecontrol.norden.NordenCcip.effect(can, gr, 63, new boolean[1]);
    }

    static NordenImpact lastCanister;

    /** ClusterSubOps.tickAirburst as read (CLU-1): timer 30 without a height; with one, armed at 20, open at AGL <= hob; no ground: timer. */
    static boolean fuzeOpens(int tickCount, double[] pos, com.yourname.radaraddon.firecontrol.norden.NordenGround gr, int hob, int timer) {
        if (hob <= 0) return tickCount >= timer;
        if (tickCount < 20) return false;
        double gy = gr.at(pos[0], pos[2]);
        if (Double.isNaN(gy)) return tickCount >= 30;
        return pos[1] - gy <= hob;
    }

    /** A bomblet thrown by the HOB opening at its pattern edge (ClusterSubOps.scatter, rx = +0.5: +eject along x), its landing. */
    static double[] edgeBombletLand(double[] burst, double[] vel, double half, double eject, com.yourname.radaraddon.firecontrol.norden.NordenGround gr) {
        return bombletLand(v(burst[0] + half, burst[1], burst[2]), v(vel[0] + eject, vel[1], vel[2]), gr);
    }

    // ---------------------------------------------------------------------------------------------------------------- H2: CLU-1 HOB
    static void clusterHob() {
        int[] hobs = {50, 100, 200, 400};
        double half = 12 * Math.sqrt(16 / 6.0) / 2;      // bread 500 kg canister, 16 bomblets
        double eject = 0.35;                              // as read from ClusterHobFuze.EJECT (the scatter's throw)
        List<Double> agl = new ArrayList<>(), centre = new ArrayList<>(), spreadErr = new ArrayList<>();
        for (String gname : new String[]{"flat", "hills"}) {
            var gr = grounds().get(gname);
            for (Scenario base : new Scenario[]{new Scenario("hob", 450, 45, 0, 0, BombDrag.NORMAL, 64), new Scenario("hob", 520, 90, -10, 3, BombDrag.NORMAL, 64),
                    new Scenario("hob", 480, 140, 5, 0, BombDrag.NORMAL, 64)}) {
                double prevSpread = -1;
                for (int hob : hobs) {
                    NordenImpact[] pred = new NordenImpact[1];
                    double[] burst = new double[8];
                    double[] hit = landOnTerrain(base, 7, gr, pred, true, 30, hob, burst);
                    if (hit == null || pred[0] == null || lastCanister == null) { check(false, "H2 no landing " + gname + " hob " + hob + " " + base); continue; }
                    // the fuze opens on the first tick the canister is at or below the set height over the ground under it
                    double h = burst[1] - gr.at(burst[0], burst[2]);
                    agl.add(hob - h);
                    check(h <= hob + 1e-9 && burst[7] > hob,
                            String.format(Locale.ROOT, "H2 %s burst %.2f above ground (%.2f the tick before) for hob %d %s", gname, h, burst[7], hob, base));
                    check(lastCanister.burst && Math.abs(lastCanister.ticks - burst[3]) < 1e-9, "H2 predicted opening tick " + gname + " hob " + hob);
                    double e = len(sub(v(pred[0].x, pred[0].y, pred[0].z), hit));
                    centre.add(e);
                    check(e <= 0.25, String.format(Locale.ROOT, "H2 %s hob %d: pipper vs true pattern centre %.3f %s", gname, hob, e, base));
                    if (gname.equals("flat")) {
                        double[] edge = edgeBombletLand(burst, new double[]{burst[4], burst[5], burst[6]}, half, eject, gr);
                        double trueHalf = edge[0] - hit[0];
                        double predHalf = half + com.yourname.radaraddon.munition.ClusterHobFuze.ejectReach(hob, pred[0].ticks - lastCanister.ticks);
                        spreadErr.add(Math.abs(predHalf - trueHalf));
                        check(Math.abs(predHalf - trueHalf) <= 0.5, String.format(Locale.ROOT, "H2 spread hob %d: predicted %.2f true %.2f", hob, predHalf, trueHalf));
                        check(trueHalf > prevSpread + 0.5, String.format(Locale.ROOT, "H2 spread grows with hob: %d -> %.2f after %.2f", hob, trueHalf, prevSpread));
                        check(trueHalf <= half + com.yourname.radaraddon.munition.ClusterHobFuze.maxEjectReach() + 1e-9, "H2 spread capped hob " + hob);
                        prevSpread = trueHalf;
                    }
                }
            }
        }
        // released below the set height: opens as soon as it is armed (20 ticks)
        {
            NordenImpact[] pred = new NordenImpact[1];
            double[] burst = new double[8];
            landOnTerrain(new Scenario("low", 120, 60, 0, 0, BombDrag.NORMAL, 64), 7, grounds().get("flat"), pred, true, 30, 400, burst);
            check(burst[3] == 20 && lastCanister != null && lastCanister.ticks == 20, "H2 below the hob: opens at arming, tick " + burst[3]);
        }
        // no ground known: the fuze and the prediction fall back to the 30-tick timer
        {
            com.yourname.radaraddon.firecontrol.norden.NordenGround unknown = (x, z) -> Double.NaN;
            var a = new Scenario("nan", 300, 60, 0, 0, BombDrag.NORMAL, 64).plane();
            for (int t = 0; t < 7; t++) a.tick();
            NordenImpact can = com.yourname.radaraddon.firecontrol.norden.NordenCcip.releaseNow(a.rackSpawn(), mul(a.pointVel(a.rackSpawn()), 1 / 20.0),
                    a.down(), a.hang(), BombDrag.NORMAL.k0, unknown, 63, new boolean[1], 30, 100);
            check(can != null && can.burst && can.ticks == 30, "H2 unknown ground: timer opening at 30, got " + (can == null ? "-" : can.ticks));
            check(fuzeOpens(30, v(0, 500, 0), unknown, 100, 30) && !fuzeOpens(29, v(0, 500, 0), unknown, 100, 30), "H2 reference timer fallback");
        }
        // no height set (every canister but the sight's, old saves): the 30-tick timer, exactly as before
        check(!fuzeOpens(29, v(0, 70, 0), grounds().get("flat"), 0, 30) && fuzeOpens(30, v(0, 900, 0), grounds().get("flat"), 0, 30), "H2 default timer");
        stats("H2 HOB burst below the set height", agl, "blocks (first tick at or below it)");
        stats("H2 HOB pipper vs pattern centre", centre, "blocks (gate 0.25)");
        stats("H2 HOB predicted vs true half width", spreadErr, "blocks (gate 0.5)");
    }

    static java.util.Map<String, com.yourname.radaraddon.firecontrol.norden.NordenGround> grounds() {
        java.util.Map<String, com.yourname.radaraddon.firecontrol.norden.NordenGround> grounds = new java.util.LinkedHashMap<>();
        grounds.put("flat", (x, z) -> 64);
        grounds.put("slope 0.15", (x, z) -> 64 + 0.15 * x + 0.1 * z);
        grounds.put("slope 0.35 along track", (x, z) -> 64 + 0.35 * (z * 0.9 - x * 0.42));
        grounds.put("hills", (x, z) -> 70 + 12 * Math.sin(x / 40.0) * Math.cos(z / 55.0));
        // thin walls across the track (1.2 blocks thick, 20 high, every 25 blocks): thinner than one tick of fall, so the
        // segment must be tested along its length, not only at its end
        grounds.put("thin walls", (x, z) -> (((z * 0.906 - x * 0.423) % 25 + 25) % 25) < 1.2 ? 84 : 64);
        grounds.put("cliff wall", (x, z) -> (z * 0.9 - x * 0.42) > 120 ? 150 : 64);
        grounds.put("blocky hills", (x, z) -> Math.floor(70 + 12 * Math.sin(Math.floor(x) / 40.0) * Math.cos(Math.floor(z) / 55.0)));
        return grounds;
    }

    static Scenario[] terrainScenarios() {
        return new Scenario[]{new Scenario("t", 120, 45, 0, 0, BombDrag.NORMAL, 64), new Scenario("t", 250, 90, -10, 4, BombDrag.LOW, 64),
                new Scenario("t", 80, 30, 0, -3, BombDrag.HIGH, 64), new Scenario("t", 400, 140, 0, 0, BombDrag.NORMAL, 64),
                new Scenario("t", 180, 70, 10, 0, BombDrag.LOW, 64)};
    }

    // ---------------------------------------------------------------------------------------------------------------- H: CCIP
    /** CCIP-1: the HUD packet release (between ticks, before the entity loop) lands where the CCIP said, on every terrain. */
    static void ccipRelease() {
        for (var g : grounds().entrySet()) {
            List<Double> miss = new ArrayList<>();
            boolean blocky = g.getKey().startsWith("blocky");
            Scenario[] scs = terrainScenarios();
            for (int i = 0; i < scs.length; i++) {
                Scenario sc = scs[i];
                if (i == 1) sc.pitchRate = 2.5;       // pulling up while the pilot presses
                if (i == 4) { sc.yawRate = 6; sc.rollAmp = 3; } // turning, rocking wings
                NordenImpact[] pred = new NordenImpact[1];
                double[] hit = landOnTerrain(sc, 7, g.getValue(), pred, true, 0);
                if (hit == null || pred[0] == null) { check(false, "H no impact " + g.getKey() + " " + sc); continue; }
                double e = Math.hypot(pred[0].x - hit[0], pred[0].z - hit[2]);
                miss.add(e);
                double gate = blocky ? 1.0 : 0.25;
                check(e <= gate, String.format(Locale.ROOT, "H CCIP %s: pipper vs true landing %.3f > %.1f %s", g.getKey(), e, gate, sc));
            }
            stats("H CCIP " + g.getKey(), miss, "blocks (gate " + (blocky ? "1.0" : "0.25") + ")");
        }
        // cluster canister (NORMAL drag, opens after 30 entity ticks; bomblets fall from the burst with its velocity): the CCIP
        // marks the middle bomblet's ground contact, the centre of the pattern
        List<Double> burst = new ArrayList<>();
        for (Scenario sc : terrainScenarios()) {
            sc.drag = BombDrag.NORMAL;
            for (var g : new String[]{"flat", "hills"}) {
                NordenImpact[] pred = new NordenImpact[1];
                double[] hit = landOnTerrain(sc, 7, grounds().get(g), pred, true, 30);
                if (hit == null || pred[0] == null) { check(false, "H cluster no landing " + g + " " + sc); continue; }
                double e = len(sub(v(pred[0].x, pred[0].y, pred[0].z), hit));
                burst.add(e);
                check(e <= 0.25, String.format(Locale.ROOT, "H cluster %s: pipper vs true bomblet landing %.3f > 0.25 %s", g, e, sc));
            }
        }
        stats("H CCIP cluster bomblet centre (3D)", burst, "blocks (gate 0.25)");
    }

    static void terrainImpact() {
        for (var g : grounds().entrySet()) {
            List<Double> miss = new ArrayList<>();
            boolean blocky = g.getKey().startsWith("blocky");
            for (Scenario sc : terrainScenarios()) {
                NordenImpact[] pred = new NordenImpact[1];
                double[] hit = trueOnTerrain(sc, 6, g.getValue(), pred);
                if (hit == null || pred[0] == null) { check(false, "G no impact " + g.getKey() + " " + sc); continue; }
                double e = Math.hypot(pred[0].x - hit[0], pred[0].z - hit[2]);
                miss.add(e);
                double gate = blocky ? 1.0 : 0.25;
                check(e <= gate, String.format(Locale.ROOT, "G %s: predicted vs true landing %.3f > %.1f %s", g.getKey(), e, gate, sc));
            }
            stats("G terrain " + g.getKey(), miss, "blocks (gate " + (blocky ? "1.0" : "0.25") + ")");
        }
    }

    public static void main(String[] args) {
        double[] released=new double[3];
        for(double speed:new double[]{28,50,80}) {
            BombReleaseKinematics.releaseVelocity(new double[]{0,0,-speed}, new double[]{0,-1,0}, new double[]{1,0,0}, released);
            check(Math.abs(released[2]+Math.min(64,speed))<1e-9,"fast aircraft release "+speed);
        }

        System.out.println(LEGACY ? "== LEGACY predictor (BombBallistics.impact from the aircraft velocity) ==" : "== NB-1 solver ==");
        predictionAccuracy();
        releaseTiming();
        stickRelease();
        syncSolution();
        syncRelease();
        clockUnits();
        terrainImpact();
        ccipRelease();
        clusterHob();
        System.out.printf(Locale.ROOT, "%s %d/%d%n", fails == 0 ? "PASS" : "FAIL", checks - fails, checks);
        System.exit(fails == 0 ? 0 : 1);
    }
}
