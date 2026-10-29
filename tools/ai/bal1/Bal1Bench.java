import com.yourname.radaraddon.campaign.CampaignAirFuze;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.PlayerAirFeel;
import com.yourname.radaraddon.flight.FlightKernelWork;
import com.yourname.radaraddon.flight.FlightSample;
import com.yourname.radaraddon.flight.FlightWrite;
import com.yourname.radaraddon.flight.MissileFlightScale;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import com.yourname.radaraddon.guidance.aam.StackedSeduceChance;
import com.yourname.radaraddon.guidance.ir.IrFlareDiscount;
import com.yourname.radaraddon.guidance.ir.IrHeatSource;
import com.yourname.radaraddon.guidance.ir.IrSeekerLogic;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import com.yourname.radaraddon.guidance.ir.IrSeekerState;
import com.yourname.radaraddon.guidance.ir.IrSeekerStep;
import com.yourname.radaraddon.guidance.ir.IrSignature;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * BAL1 offline bench: player missile vs campaign AI aircraft.
 * Real production classes: FlightKernelWork (missile flight), MissileFlightScale (world preset 2.5/2), IrSeekerLogic/IrSignature/
 * IrSeekerSpec (IR seeker), PlayerAirFeel / CampaignAirFuze / IrFlareDiscount (BAL1). Replicas (marked REPLICA) of the Forge-bound
 * glue: CampaignCombat.step for a player round, CampaignRuntime.move evasion, IrSeekerFlight's virtual-unit fuze, TacPilot flares,
 * MissileGuidanceSystem's anchor fuze, a voxel jet hull. Output: one "ROW key value" line per number, then "GATE" lines.
 */
public class Bal1Bench {
    // ---- profiles: numbers from MissileFlightProfiles (SARH/ARH_MED, ARH_FOX3_FAR, IR_FOX2) ----
    static final double[] MED = {8.0, 0.08, 5.25, 1.50, 86, 45, 650, 1.30, 0.9992, 0.993, 0.110, 260, 330, 1.15, FlightAeroCoeff.balance(0.08, 5.25), 0.0016};
    static final double[] FAR = {8.0, 0.16, 5.70, 1.55, 88, 50, 900, 1.20, 0.9994, 0.994, 0.100, 250, 320, 1.20, FlightAeroCoeff.balance(0.16, 5.70), 0.0015};
    static final double[] IR = {8.0, 0.08, 6.60, 1.40, 84, 35, 320, 1.40, 0.9990, 0.990, 0.130, 340, 400, 1.05, FlightAeroCoeff.balance(0.08, 6.60), 0.0014};
    static final CampaignKind KIND = CampaignKind.FIGHTER;
    static final double LETHAL = 5.0; // "should have counted": true pass within this many blocks of the airframe

    static Vec3[] fly(double[] p, Vec3 pos, Vec3 vel, Vec3 body, Vec3 desired, long age, double distance, double gScale, boolean ai) {
        FlightSample f = new FlightSample();
        f.px = pos.x; f.py = pos.y; f.pz = pos.z; f.vx = vel.x; f.vy = vel.y; f.vz = vel.z;
        f.bodyX = body.x; f.bodyY = body.y; f.bodyZ = body.z; f.desiredX = desired.x; f.desiredY = desired.y; f.desiredZ = desired.z;
        f.engineTicks = (int) age; f.powered = age < (int) p[6]; f.thrustPerTick = p[1]; f.boostTicks = (int) p[5]; f.burnTicks = (int) p[6];
        f.boostThrustMultiplier = p[7]; f.maxSpeed = p[2]; f.minSpeed = p[3]; f.poweredDrag = p[8]; f.coastDrag = p[9]; f.turnEnergyLoss = p[10];
        boolean terminal = distance < 120;
        f.structG = (terminal ? p[12] : p[11]); f.minControlSpeed = p[13]; f.maxTurnDegPerTick = p[0]; f.turnScale = 1; f.maxDiveAngleDeg = p[4];
        f.overshootRad = Math.PI; f.terminal = terminal; f.aam = true; f.ai = ai; f.gravity = !f.powered; f.distAim = distance; f.aero = true;
        f.maxAoADeg = 20; f.dragCoeff = p[14]; f.inducedCoeff = p[15];
        MissileFlightScale.WORLD_DEFAULT.apply(f); // MissileTuning.sample with the world preset
        f.structG *= gScale;                       // IR rounds: MissileTuning.irGScale (= speed 2.5)
        FlightWrite w = FlightKernelWork.integrate(f, 1);
        Vec3 b = new Vec3(w.bodyX, w.bodyY, w.bodyZ);
        return new Vec3[]{new Vec3(w.vx, w.vy, w.vz), b.lengthSqr() < 1e-9 ? body : b.normalize()};
    }

    /** REPLICA MissileGuidanceSystem.computeInterceptPoint (blocks/second, 8 s cap). */
    static Vec3 intercept(Vec3 m, double ms, Vec3 tp, Vec3 tv) {
        Vec3 r = tp.subtract(m); double dist = r.length(); if (dist < .001) return tp;
        double a = tv.dot(tv) - ms * ms, b = 2 * tv.dot(r), c = r.dot(r), t = -1;
        if (Math.abs(a) < 1e-6) { if (Math.abs(b) > 1e-6) t = -c / b; }
        else { double disc = b * b - 4 * a * c; if (disc >= 0) { double s = Math.sqrt(disc), t1 = (-b - s) / (2 * a), t2 = (-b + s) / (2 * a);
            if (t1 > .05 && t2 > .05) t = Math.min(t1, t2); else if (t1 > .05) t = t1; else if (t2 > .05) t = t2; } }
        if (t < 0) { double closing = Math.max(.75, ms - tv.dot(r.scale(1 / dist))); t = dist / closing; }
        return tp.add(tv.scale(Math.min(Math.max(t, 0), 8)));
    }

    static double angle(Vec3 a, Vec3 b) { return IrSeekerLogic.angleDeg(a, b); }

    // ---- virtual campaign unit (REPLICA CampaignRuntime.move for an aircraft on a straight leg, plus the lastThreat break) ----
    static final class Unit { Vec3 pos, vel, cruise; double skill = .5; int decoys = 12, side = 1; boolean radiating = true; long lastThreat = -1000; }

    static void moveUnit(Unit u, long clock, PlayerAirFeel feel) {
        Vec3 target = u.pos.add(u.cruise.scale(1000));
        boolean evading = u.lastThreat + 80 > clock;
        if (evading) { Vec3 lateral = new Vec3(-u.vel.z, 0, u.vel.x).normalize().scale(u.side * 600); target = u.pos.add(lateral).add(0, 100 * u.skill, 0); }
        Vec3 desired = target.subtract(u.pos).normalize().scale(KIND.speed), change = desired.subtract(u.vel);
        double limit = (8 + u.skill * 10) / 20;
        if (evading && PlayerAirFeel.aircraft(KIND)) limit *= feel.evadeScale();
        if (change.length() > limit) change = change.normalize().scale(limit);
        u.vel = u.vel.add(change); u.pos = u.pos.add(u.vel.scale(.05));
    }

    /** REPLICA CampaignCombat.canDetectMissile: node-style sweep, 65 deg half cone turning 1.8 deg/tick (detection assumed inside the cone). */
    static boolean detects(Unit u, Vec3 m, long clock) {
        double heading = (clock * 1.8) % 360, bearing = Math.toDegrees(Math.atan2(m.z - u.pos.z, m.x - u.pos.x));
        double diff = Math.abs(((bearing - heading) % 360 + 540) % 360 - 180);
        return diff <= 65 && m.distanceTo(u.pos) < 3000;
    }

    static boolean clipBox(Vec3 c, double hx, double hy, double hz, Vec3 a, Vec3 b) { // AABB.clip / contains, box centred at c
        Vec3 p = a.subtract(c), d = b.subtract(a); double t0 = 0, t1 = 1;
        double[] o = {p.x, p.y, p.z}, v = {d.x, d.y, d.z}, h = {hx, hy, hz};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(v[i]) < 1e-12) { if (Math.abs(o[i]) > h[i]) return false; continue; }
            double ta = (-h[i] - o[i]) / v[i], tb = (h[i] - o[i]) / v[i]; if (ta > tb) { double s = ta; ta = tb; tb = s; }
            t0 = Math.max(t0, ta); t1 = Math.min(t1, tb); if (t0 > t1) return false;
        }
        return true;
    }

    /** REPLICA CampaignCombat.segmentT (the old player fuze: centre distance on the intel velocity). */
    static double segmentT(Vec3 a, Vec3 b, double radius) {
        Vec3 d = b.subtract(a); double t = d.lengthSqr() < 1e-12 ? 0 : Math.max(0, Math.min(1, -a.dot(d) / d.lengthSqr()));
        return a.add(d.scale(t)).length() <= radius ? t : -1;
    }

    static final String HIT = "hit", FUZE_GAP = "fuze_gap", DECOY = "decoy", EVADE = "evade", ENERGY = "energy", LOCK = "lock";

    /** True relative closest approach to the airframe (no inflate) over one tick. */
    static double trueMiss(Vec3 a, Vec3 b) {
        double best = 1e9; for (int k = 0; k <= 24; k++) { double t = k / 24.0; best = Math.min(best, CampaignAirFuze.boxDistance(a.add(b.subtract(a).scale(t)), KIND.dx / 2, KIND.dy / 2, KIND.dz / 2)); }
        return best;
    }

    static String classify(double minSurf, long minClock, long decoyAt, long decoyUntilAtMin, double speedAtMin, double minRange) {
        if (minSurf <= LETHAL) return FUZE_GAP;
        if (decoyUntilAtMin > minClock || (decoyAt > -1 && minClock - decoyAt <= 80)) return DECOY;
        if (speedAtMin < KIND.speed / 20 * 1.2 || minRange > 300) return ENERGY;
        return EVADE;
    }

    // ---- radar / adopted round at a virtual aircraft: REPLICA CampaignCombat.step (s.source == 0) ----
    static String radarShot(double[] p, Unit u, Vec3 pos, Vec3 vel, PlayerAirFeel feel, long clock, long seed) {
        Vec3 body = vel.normalize(); long age = 0, decoyUntil = 0, decoyAt = -1, minClock = 0, decoyAtMin = 0;
        Vec3 intelP = u.pos, intelV = u.vel; long intelAt = clock;
        double minSurf = 1e9, minRange = 1e9, speedAtMin = 0;
        while (true) {
            clock++;
            if (clock % 20 == 0) { intelP = u.pos; intelV = u.vel; intelAt = clock; } // player radar track, 1 Hz
            if (age == 0) intelV = u.vel;
            Vec3 aim = intelP.add(intelV.scale(Math.min(40, clock - intelAt) / 20.0)), tv = intelV;
            if (pos.distanceTo(u.pos) < 1200 && angle(body, u.pos.subtract(pos)) <= 60) aim = u.pos;
            if (pos.distanceTo(u.pos) < 1800 && clock % 20 == 0 && u.radiating && detects(u, pos, clock)) {
                u.lastThreat = clock;
                if (u.decoys > 0 && u.skill > .45 && clock % 80 == 0) { u.decoys--;
                    if (feel.decoyBreaks(seed, clock)) { decoyUntil = clock + Math.round(20 + u.skill * 30); aim = null; decoyAt = clock; } }
            }
            if (clock < decoyUntil) aim = null;
            double distance = aim == null ? 1e9 : pos.distanceTo(aim);
            Vec3 desired = aim == null ? body : intercept(pos, Math.max(15, vel.length() * 20), aim, tv).subtract(pos).normalize();
            Vec3[] w = fly(p, pos, vel, body, desired, age, distance, 1, false);
            Vec3 v = w[0], next = pos.add(v);
            Vec3 ra = pos.subtract(u.pos), rb = next.subtract(u.pos.add(u.vel.scale(.05)));
            double miss = trueMiss(ra, rb);
            if (miss < minSurf) { minSurf = miss; minClock = clock; speedAtMin = v.length(); decoyAtMin = decoyUntil; }
            minRange = Math.min(minRange, pos.distanceTo(u.pos));
            boolean contact = clipBox(u.pos, KIND.dx / 2 + .25, KIND.dy / 2 + .25, KIND.dz / 2 + .25, pos, next);
            double t = feel.on ? CampaignAirFuze.bodyPass(pos, next, u.pos, u.vel.scale(.05), KIND.dx, KIND.dy, KIND.dz, feel.fuze)
                    : segmentT(pos.subtract(u.pos), next.subtract(u.pos.add(tv.scale(.05))), Math.max(3, KIND.dy * .55));
            if (contact || t >= 0) return HIT;
            age++; pos = next; vel = v; body = w[1];
            if (age > (int) p[6] + 600 || (clock - minClock > 60 && pos.distanceTo(u.pos) > minRange + 400))
                return classify(minSurf, minClock, decoyAt, decoyAtMin, speedAtMin, minRange);
            moveUnit(u, clock, feel);
        }
    }

    // ---- IR round at a virtual aircraft: REPLICA IrSeekerFlight.tick / fuze (CAMPAIGN) / campaignContact; real IrSeekerLogic ----
    static String irShot(Unit u, Vec3 pos, Vec3 vel, PlayerAirFeel feel, long clock) {
        IrSeekerSpec spec = IrSeekerSpec.AAM.trackScaled(2.5); IrSeekerState s = new IrSeekerState();
        Vec3 body = vel.normalize(), launch = pos; IrSeekerLogic.cue(s, spec, pos, body, u.pos);
        long age = 0, lastStep = Long.MIN_VALUE, trackAt = 0, minClock = 0; Vec3 trackPoint = null, aimDir = body, aimVel = Vec3.ZERO, fuzePrev = null;
        double aimRange = 0, minDist = Double.MAX_VALUE, minSurf = 1e9, minRange = 1e9, speedAtMin = 0; int outcome = IrSeekerStep.SEARCH; boolean lostEver = false;
        while (true) {
            clock++;
            if (age >= 2) { // RAIL_TICKS
                boolean first = lastStep == Long.MIN_VALUE;
                if (first || clock - lastStep >= 2) {
                    int dt = first ? 2 : (int) Math.min(20, clock - lastStep);
                    List<IrHeatSource> seen = new ArrayList<>(); Vec3 to = u.pos.subtract(pos); double d = to.length();
                    if (d < spec.range) { IrHeatSource h = new IrHeatSource(IrHeatSource.CAMPAIGN, "cmp:1", u.pos, u.vel,
                            IrSignature.apparent(IrSignature.campaign(KIND.name(), u.vel, to, spec.frontAspect), d)); h.contact = 1; seen.add(h); }
                    IrSeekerStep st = IrSeekerLogic.step(s, spec, pos, body, seen, dt);
                    outcome = st.outcome; aimDir = st.aimDir; aimRange = st.range; aimVel = st.aimVel; lastStep = clock;
                    if (st.outcome == IrSeekerStep.TRACK && st.primary != null) {
                        trackPoint = pos.add(st.aimDir.scale(st.range)); trackAt = clock;
                        // legacy CAMPAIGN fuze: static AABB surface distance at the sample, pass rule
                        double sd = CampaignAirFuze.boxDistance(pos.subtract(u.pos), KIND.dx / 2, KIND.dy / 2, KIND.dz / 2);
                        boolean pass = minDist <= spec.fuseRadius * 3 && sd > minDist + 1.0; minDist = Math.min(minDist, sd);
                        if (sd <= spec.fuseRadius || pass) return HIT;
                    } else if (st.outcome != IrSeekerStep.MEMORY) { minDist = Double.MAX_VALUE; fuzePrev = null; trackPoint = null; if (st.outcome == IrSeekerStep.LOST) lostEver = true; }
                }
            }
            Vec3 aim = null, av = aimVel;
            if (outcome == IrSeekerStep.TRACK && aimRange > 0) aim = pos.add(aimDir.scale(aimRange)).add(aimVel.scale((clock - lastStep) / 20.0));
            else if (outcome == IrSeekerStep.MEMORY && trackPoint != null) aim = trackPoint.add(aimVel.scale((clock - trackAt) / 20.0));
            double distance = aim == null ? 1e9 : pos.distanceTo(aim);
            Vec3 desired = aim == null ? body : intercept(pos, Math.max(15, vel.length() * 20), aim, av).subtract(pos).normalize();
            Vec3[] w = fly(IR, pos, vel, body, desired, age, distance, 2.5, false);
            Vec3 v = w[0], next = pos.add(v);
            double miss = trueMiss(pos.subtract(u.pos), next.subtract(u.pos.add(u.vel.scale(.05))));
            if (miss < minSurf) { minSurf = miss; minClock = clock; speedAtMin = v.length(); }
            minRange = Math.min(minRange, pos.distanceTo(u.pos));
            if (age >= 2 && clipBox(u.pos, KIND.dx / 2 + .25, KIND.dy / 2 + .25, KIND.dz / 2 + .25, pos, next)) return HIT; // campaignContact
            age++; pos = next; vel = v; body = w[1];
            if (pos.distanceTo(launch) > 2500 || age > 900 || (clock - minClock > 40 && pos.distanceTo(u.pos) > minRange + 300)) {
                if (minSurf <= LETHAL) return FUZE_GAP;
                if (lostEver && minRange > 60) return LOCK;
                return speedAtMin < KIND.speed / 20 * 1.2 || minRange > 300 ? ENERGY : EVADE;
            }
            moveUnit(u, clock, feel);
        }
    }

    // ---- live aircraft (TacPilot defence) vs player IR: real IrSeekerLogic + IrFlareDiscount; REPLICA flare physics/dispense ----
    static long FLARE_IDS = 1;
    static final class Flare { Vec3 pos, vel; int age; long ship, id = FLARE_IDS++ * 0x9E3779B97F4A7C15L; Flare(Vec3 p, Vec3 v, long s) { pos = p; vel = v; ship = s; } }

    static String flareShot(Vec3 jetPos, Vec3 jetVel, Vec3 pos, Vec3 vel, PlayerAirFeel feel, boolean dispense, Random rnd) {
        IrSeekerSpec spec = IrSeekerSpec.AAM.trackScaled(2.5); IrSeekerState s = new IrSeekerState();
        Vec3 body = vel.normalize(), launch = pos; IrSeekerLogic.cue(s, spec, pos, body, jetPos);
        List<Flare> flares = new ArrayList<>(); long clock = 0, lastFlare = -1000, lastStep = Long.MIN_VALUE, trackAt = 0, age = 0;
        Vec3 aimDir = body, aimVel = Vec3.ZERO, trackPoint = null; double aimRange = 0, minRange = 1e9; int outcome = IrSeekerStep.SEARCH; boolean seduced = false;
        final long JET_ID = 77;
        double hx = 6.5, hy = 1.5, hz = 6.5; // REPLICA voxel jet bounds (fuselage 12 x wing 13)
        while (true) {
            clock++;
            // jet: TacPlanner DEFEND_MISSILE - beam (90 deg off the missile line) inside 6 s TTI, flares inside 4 s every 1 s
            Vec3 rel = pos.subtract(jetPos); double closing = -vel.scale(20).subtract(jetVel.scale(20)).dot(rel.normalize()), tti = closing > 1 ? rel.length() / closing : 1e9;
            if (tti < 6) { Vec3 flat = new Vec3(rel.x, 0, rel.z).normalize(), beam = new Vec3(-flat.z, 0, flat.x); if (beam.dot(jetVel) < 0) beam = beam.scale(-1);
                jetVel = IrSeekerLogic.rotateToward(jetVel, beam, .6).scale(jetVel.length()); }
            if (dispense && tti < 4 && clock - lastFlare >= 20) { lastFlare = clock; Vec3 n = jetVel.normalize(), right = new Vec3(-n.z, 0, n.x);
                for (int i = 0; i < 4; i++) { double side = i < 2 ? -1 : 1, lat = side * (3.5 + (i % 2) * 2.2);
                    Vec3 at = jetPos.add(right.scale(lat)).add(-n.x * 1.6, .4 + (i % 2) * .6, -n.z * 1.6);
                    Vec3 kick = right.scale(side * 2.4).add(-n.x * .5, 1.1, -n.z * .5);
                    Vec3 jit = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).scale(.0172275 * 6 * .5);
                    flares.add(new Flare(at, jetVel.add(kick.normalize().add(jit).normalize().scale(2.4)), JET_ID)); } }
            for (Flare f : flares) { f.vel = f.vel.scale(.99).add(0, -.02, 0); f.pos = f.pos.add(f.vel); f.age++; }
            if (age >= 2 && (lastStep == Long.MIN_VALUE || clock - lastStep >= 2)) {
                int dt = lastStep == Long.MIN_VALUE ? 2 : (int) (clock - lastStep);
                List<IrHeatSource> seen = new ArrayList<>(); Vec3 to = jetPos.subtract(pos); double d = to.length();
                IrHeatSource ship = new IrHeatSource(IrHeatSource.SHIP, "ship:" + JET_ID, jetPos, jetVel.scale(20), IrSignature.apparent(IrSignature.ship(IrSignature.JET, jetVel.scale(20), to, spec.frontAspect), d));
                ship.shipId = JET_ID; seen.add(ship);
                for (Flare f : flares) { double heat = IrSignature.flare(f.age); if (heat <= 0) continue; Vec3 ft = f.pos.subtract(pos);
                    IrHeatSource h = new IrHeatSource(IrHeatSource.FLARE, "flare:" + System.identityHashCode(f), f.pos, f.vel.scale(20), IrSignature.apparent(heat, ft.length())); h.launchShip = f.ship; seen.add(h); }
                if (feel.on) IrFlareDiscount.apply(seen, id -> id == JET_ID, feel.flareScale()); // PlayerAirFuze.discountFlares
                IrSeekerStep st = IrSeekerLogic.step(s, spec, pos, body, seen, dt);
                outcome = st.outcome; aimDir = st.aimDir; aimRange = st.range; aimVel = st.aimVel; lastStep = clock;
                if (st.outcome == IrSeekerStep.TRACK) { trackPoint = pos.add(aimDir.scale(aimRange)); trackAt = clock; if (st.primary != null && st.primary.decoy()) seduced = true; }
            }
            Vec3 aim = outcome == IrSeekerStep.TRACK && aimRange > 0 ? pos.add(aimDir.scale(aimRange)) : outcome == IrSeekerStep.MEMORY && trackPoint != null ? trackPoint.add(aimVel.scale((clock - trackAt) / 20.0)) : null;
            double distance = aim == null ? 1e9 : pos.distanceTo(aim);
            Vec3 desired = aim == null ? body : intercept(pos, Math.max(15, vel.length() * 20), aim, aimVel).subtract(pos).normalize();
            Vec3[] w = fly(IR, pos, vel, body, desired, age, distance, 2.5, false);
            Vec3 v = w[0], next = pos.add(v);
            Vec3 ra = pos.subtract(jetPos), rb = next.subtract(jetPos.add(jetVel));
            double best = 1e9; for (int k = 0; k <= 24; k++) best = Math.min(best, CampaignAirFuze.boxDistance(ra.add(rb.subtract(ra).scale(k / 24.0)), hx, hy, hz));
            if (best <= spec.fuseRadius) return HIT; // IR-1 swept hull fuze (MF-1 / IR-1 path, unchanged by BAL1)
            minRange = Math.min(minRange, pos.distanceTo(jetPos));
            age++; pos = next; vel = v; body = w[1]; jetPos = jetPos.add(jetVel);
            if (pos.distanceTo(launch) > 2500 || age > 900 || (age > 40 && pos.distanceTo(jetPos) > minRange + 200)) return seduced ? DECOY : minRange > 300 ? ENERGY : EVADE;
        }
    }

    // ---- live aircraft vs player radar AAM: REPLICA voxel jet + anchor fuze; real CampaignAirFuze.closestT for the BAL1 hull pass ----
    static boolean solid(int x, int y, int z) { if (x >= -6 && x < 6 && y >= -1 && y < 1 && z >= -1 && z < 1) return true; return x >= -2 && x < 1 && y == -1 && z >= -6 && z < 7; }
    static boolean in(Vec3 p) { return solid((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)); }
    static Vec3 raycast(Vec3 a, Vec3 b) { int n = Math.max(1, (int) Math.ceil(a.distanceTo(b) / .05)); for (int i = 0; i <= n; i++) { Vec3 p = a.add(b.subtract(a).scale(i / (double) n)); if (in(p)) return p; } return null; }
    static double toHull(Vec3 p, double reach) { double len = p.length(); if (len < 1e-6) return 0; Vec3 to = len > reach ? p.add(p.scale(-reach / len)) : Vec3.ZERO; Vec3 hit = raycast(p, to); return hit == null ? Double.MAX_VALUE : p.distanceTo(hit); }
    static double hullDistance(Vec3 p) { double best = 1e9; for (int x = -6; x < 7; x++) for (int y = -1; y < 1; y++) for (int z = -6; z < 7; z++) if (solid(x, y, z)) {
        double cx = Math.max(x, Math.min(p.x, x + 1)), cy = Math.max(y, Math.min(p.y, y + 1)), cz = Math.max(z, Math.min(p.z, z + 1)); best = Math.min(best, new Vec3(cx, cy, cz).distanceTo(p)); } return best; }

    /** One straight pass in the jet frame (relative motion already folded in). Returns {legacy burst, BAL1 burst}. */
    static boolean[] hullPass(Vec3 start, Vec3 relStep, int ticks, PlayerAirFeel feel) {
        Vec3 anchor = new Vec3(.5, .5, .5);
        boolean legacy = false, bal = false;
        for (int i = 0; i < ticks && !(legacy && bal); i++) {
            Vec3 a = start.add(relStep.scale(i)), b = a.add(relStep);
            boolean direct = raycast(a, b) != null;
            Vec3 ab = b.subtract(a); double t = ab.lengthSqr() < 1e-12 ? 0 : Math.max(0, Math.min(1, anchor.subtract(a).dot(ab) / ab.lengthSqr()));
            boolean anchorFuze = a.add(ab.scale(t)).distanceTo(anchor) <= 5.0;
            boolean step = direct || anchorFuze;
            boolean extra = false;
            if (feel.on && !step) { double len = ab.length(), tc = CampaignAirFuze.closestT(a, b);
                for (double off : new double[]{0, -2, 2}) { double tt = len < 1e-6 ? 0 : Math.max(0, Math.min(1, tc + off / len));
                    if (toHull(a.add(ab.scale(tt)), feel.fuze) <= feel.fuze) { extra = true; break; } } }
            legacy |= step; bal |= step || extra;
        }
        return new boolean[]{legacy, bal};
    }

    // ---- live aircraft (TacPilot beam + BOTH decoys) vs player radar AAM: REPLICA AamSeekerLogic chaff roll (real StackedSeduceChance),
    //      MGS anchor fuze on a voxel jet; BAL1 pm_chaff and the hull pass (real CampaignAirFuze.closestT) ----
    static Vec3 local(Vec3 rel, Vec3 fwd) { Vec3 f = new Vec3(fwd.x, 0, fwd.z).normalize(), side = new Vec3(-f.z, 0, f.x); return new Vec3(rel.dot(f), rel.y, rel.dot(side)); }

    static String radarLive(Vec3 jetPos, Vec3 jetVel, Vec3 pos, Vec3 vel, PlayerAirFeel feel, boolean dispense, Random rnd, double[] prof) {
        List<Flare> chaff = new ArrayList<>(); long clock = 0, lastFlare = -1000, age = 0, missileId = rnd.nextLong(); Vec3 body = vel.normalize(), launch = pos; double minRange = 1e9, minHull = 1e9;
        Vec3 anchor = new Vec3(.5, .5, .5);
        while (true) {
            clock++;
            Vec3 rel = pos.subtract(jetPos); double closing = -vel.scale(20).subtract(jetVel.scale(20)).dot(rel.normalize()), tti = closing > 1 ? rel.length() / closing : 1e9;
            if (tti < 6) { Vec3 flat = new Vec3(rel.x, 0, rel.z).normalize(), beam = new Vec3(-flat.z, 0, flat.x); if (beam.dot(jetVel) < 0) beam = beam.scale(-1);
                jetVel = IrSeekerLogic.rotateToward(jetVel, beam, .6).scale(jetVel.length()); }
            if (dispense && tti < 4 && clock - lastFlare >= 20) { lastFlare = clock; Vec3 n = jetVel.normalize(), right = new Vec3(-n.z, 0, n.x);
                for (int i = 0; i < 4; i++) { double side = i < 2 ? -1 : 1, lat = side * (3.5 + (i % 2) * 2.2);
                    Vec3 at = jetPos.add(right.scale(lat)).add(-n.x * 1.6, .4 + (i % 2) * .6, -n.z * 1.6);
                    Vec3 kick = right.scale(side * 2.4).add(-n.x * .5, 1.1, -n.z * .5);
                    Vec3 jit = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).scale(.0172275 * 6 * .5);
                    chaff.add(new Flare(at, jetVel.add(kick.normalize().add(jit).normalize().scale(2.4)), 77)); } }
            for (Flare f : chaff) { f.vel = f.vel.scale(.99).add(0, -.02, 0); f.pos = f.pos.add(f.vel); f.age++; }
            chaff.removeIf(f -> f.age > 200);
            // active seeker (pitbull) roll, every tick (AamSeekerLogic: chaff in the 18+6 deg cone, near the missile or within 72 of the target)
            if (dispense && pos.distanceTo(jetPos) < 2200) {
                int nIn = 0; Flare pick = null; double best = 1e18; Vec3 bore = jetPos.subtract(pos);
                for (Flare f : chaff) { Vec3 to = f.pos.subtract(pos); boolean near = to.length() <= 96 || f.pos.distanceTo(jetPos) <= 72;
                    if (!near || angle(bore, to) > 24) continue; nIn++; double sc = to.lengthSqr() + f.pos.distanceToSqr(jetPos) * .15; if (sc < best) { best = sc; pick = f; } }
                if (pick != null) { double scale = 1.0; // ChaffDipole.response(9.5 GHz) = 1, no echo ring
                    double p = StackedSeduceChance.stacked(Math.max(.22, .11) * scale, nIn);
                    if (angle(bore, pick.pos.subtract(pos)) <= 22) p = Math.max(p, .55 * scale);
                    // legacy: AamSeekerLogic rolls level.random every tick; BAL1: PlayerAirFuze.chaffSeduces -> one roll per decoy
                    if (feel.on ? feel.chaffSeduces(missileId, pick.id, p) : rnd.nextDouble() < p) return DECOY; }
            }
            Vec3 desired = intercept(pos, Math.max(15, vel.length() * 20), jetPos, jetVel.scale(20)).subtract(pos).normalize();
            Vec3[] w = fly(prof, pos, vel, body, desired, age, pos.distanceTo(jetPos), 1, false);
            Vec3 v = w[0], next = pos.add(v), jetNext = jetPos.add(jetVel);
            Vec3 a = local(pos.subtract(jetPos), jetVel), b = local(next.subtract(jetNext), jetVel);
            for (int k = 0; k <= 12; k++) minHull = Math.min(minHull, hullDistance(a.add(b.subtract(a).scale(k / 12.0))));
            boolean direct = raycast(a, b) != null; Vec3 ab = b.subtract(a);
            double t = ab.lengthSqr() < 1e-12 ? 0 : Math.max(0, Math.min(1, anchor.subtract(a).dot(ab) / ab.lengthSqr()));
            if (direct || a.add(ab.scale(t)).distanceTo(anchor) <= 5.0) return HIT;
            if (feel.on) { double len = ab.length(), tc = CampaignAirFuze.closestT(a, b);
                for (double off : new double[]{0, -2, 2}) { double tt = len < 1e-6 ? 0 : Math.max(0, Math.min(1, tc + off / len));
                    if (toHull(a.add(ab.scale(tt)), feel.fuze) <= feel.fuze) return HIT; } }
            minRange = Math.min(minRange, pos.distanceTo(jetPos));
            age++; pos = next; vel = v; body = w[1]; jetPos = jetNext;
            if (pos.distanceTo(launch) > 4000 || age > 1200 || (age > 40 && pos.distanceTo(jetPos) > minRange + 200))
                return minHull <= LETHAL ? FUZE_GAP : minRange > 300 ? ENERGY : EVADE;
        }
    }

    // ---- driver ----
    static final Map<String, Double> ROWS = new LinkedHashMap<>();
    static void row(String k, double v) { ROWS.put(k, v); System.out.printf("ROW %s %.4f%n", k, v); }

    static Unit unit(Random r, Vec3 at, Vec3 dir, double skill, boolean radiating, int decoys) {
        Unit u = new Unit(); u.pos = at; u.cruise = dir.normalize(); u.vel = u.cruise.scale(KIND.speed); /* blocks/second, as CampaignUnit.vel */ u.skill = skill; u.radiating = radiating; u.decoys = decoys; u.side = r.nextBoolean() ? 1 : -1; return u;
    }

    static Vec3 rotY(Vec3 v, double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c); }

    /** Aspect: 0 head-on (target flies at the shooter), 180 tail (target flies away), 90 beam. */
    static Map<String, Integer> radarCell(String label, double[] prof, double range, double aspect, String ai, double skill, PlayerAirFeel feel, int n, long seed0, boolean ir) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            Random r = new Random(seed0 * 7919 + i);
            Vec3 shooter = new Vec3(0, 200, 0), los = rotY(new Vec3(1, 0, 0), r.nextDouble() * 360);
            Vec3 at = shooter.add(los.scale(range)).add(r.nextGaussian() * 30, r.nextGaussian() * 30, r.nextGaussian() * 30);
            Vec3 dir = rotY(los.scale(-1), aspect + r.nextGaussian() * 10);
            boolean radiating = !ai.equals("passive"); int decoys = ai.equals("evade_decoy") ? 12 : 0;
            Unit u = unit(r, at, dir, skill, radiating, decoys);
            Vec3 mv = at.subtract(shooter).normalize().scale(4.0); // launcher at ~80 b/s, nose on the target
            long clock = r.nextInt(160);
            String o = ir ? irShot(u, shooter, mv, feel, clock) : radarShot(prof, u, shooter, mv, feel, clock, r.nextLong());
            out.merge(o, 1, Integer::sum);
        }
        return out;
    }

    static void liveRows(String key, PlayerAirFeel feel, boolean dispense, boolean ir, int n, String[] reasons) {
        Map<String, Integer> total = new LinkedHashMap<>(); int shots = 0;
        for (double range : ir ? new double[]{500, 800} : new double[]{800, 1400}) for (double aspect : new double[]{0, 90, 180}) for (int i = 0; i < n; i++) {
            Random r = new Random((ir ? 9000 + i * 17 : 12000 + i * 31) + (int) range + (int) aspect);
            FLARE_IDS = 1; // decoy ids seed the BAL1 per-decoy roll: same shot, same ids
            Vec3 shooter = new Vec3(0, 200, 0), los = rotY(new Vec3(1, 0, 0), r.nextDouble() * 360), jet = shooter.add(los.scale(range));
            Vec3 jv = rotY(los.scale(-1), aspect + r.nextGaussian() * 10).normalize().scale(3.5), mv = jet.subtract(shooter).normalize().scale(4);
            String o = ir ? flareShot(jet, jv, shooter, mv, feel, dispense, r) : radarLive(jet, jv, shooter, mv, feel, dispense, r, MED);
            total.merge(o, 1, Integer::sum); shots++;
        }
        for (String k : reasons) row(key + "." + k, total.getOrDefault(k, 0) / (double) shots);
    }

    /** Deterministic geometry checks on the real BAL1 classes (1 = pass). */
    static void units() {
        Vec3 o = Vec3.ZERO;
        // the old fuze measured 3 blocks to the centre: a pass 2.25 blocks off a 15-wide wing never counted
        row("unit.wing_pass_old_misses", segmentT(new Vec3(-30, 0, 10), new Vec3(30, 0, 10), 3) < 0 ? 1 : 0);
        row("unit.wing_pass_new_hits", CampaignAirFuze.bodyPass(new Vec3(-30, 0, 10), new Vec3(30, 0, 10), o, o, 12, 4, 15, 5) >= 0 ? 1 : 0);
        // the unit's own motion over the tick: 5.75 blocks off a static box, 1.75 off the moving one
        row("unit.true_motion", CampaignAirFuze.bodyPass(new Vec3(12, 0, -20), new Vec3(12, 0, 20), o, new Vec3(8, 0, 0), 12, 4, 15, 2) >= 0
                && CampaignAirFuze.bodyPass(new Vec3(12, 0, -20), new Vec3(12, 0, 20), o, o, 12, 4, 15, 2) < 0 ? 1 : 0);
        // the burst is where the round first comes within the radius, not past the airframe
        double t = CampaignAirFuze.bodyPass(new Vec3(-40, 0, 0), new Vec3(40, 0, 0), o, o, 12, 4, 15, 5);
        row("unit.first_entry", Math.abs(t - (40 - 11.25) / 80) < .01 ? 1 : 0);
        row("unit.far_pass_no_burst", CampaignAirFuze.bodyPass(new Vec3(-40, 0, 14), new Vec3(40, 0, 14), o, o, 12, 4, 15, 5) < 0 ? 1 : 0);
        // decoy roll: deterministic, rate ~ chance, LEGACY always breaks
        PlayerAirFeel half = PlayerAirFeel.of(1, 5, .5, 1, 1, 1); int k = 0;
        for (int i = 0; i < 4000; i++) if (half.decoyBreaks(i * 977L, i * 80L)) k++;
        row("unit.decoy_rate_half", Math.abs(k / 4000.0 - .5) < .03 ? 1 : 0);
        row("unit.decoy_legacy_always", PlayerAirFeel.LEGACY.decoyBreaks(1, 2) && PlayerAirFeel.LEGACY.decoyBreaks(3, 4) ? 1 : 0);
        row("unit.chaff_once_per_decoy", PlayerAirFeel.DEFAULT.chaffSeduces(11, 22, .5) == PlayerAirFeel.DEFAULT.chaffSeduces(11, 22, .5) ? 1 : 0);
        k = 0; for (int i = 0; i < 4000; i++) if (PlayerAirFeel.DEFAULT.chaffSeduces(i * 31L, i * 7L + 5, .8)) k++;
        row("unit.chaff_rate", Math.abs(k / 4000.0 - .8 * PlayerAirFeel.CHAFF) < .03 ? 1 : 0);
        // flare discount: campaign aircraft flares only
        List<IrHeatSource> seen = new ArrayList<>();
        IrHeatSource mine = new IrHeatSource(IrHeatSource.FLARE, "f1", o, o, 10); mine.launchShip = 5; seen.add(mine);
        IrHeatSource other = new IrHeatSource(IrHeatSource.FLARE, "f2", o, o, 10); other.launchShip = 6; seen.add(other);
        IrHeatSource jet = new IrHeatSource(IrHeatSource.SHIP, "s5", o, o, 10); jet.shipId = 5; seen.add(jet);
        int nd = IrFlareDiscount.apply(seen, id -> id == 5, .3);
        row("unit.flare_discount_scoped", nd == 1 && Math.abs(mine.apparent - 3) < 1e-9 && other.apparent == 10 && jet.apparent == 10 ? 1 : 0);
        // gate matrix
        row("unit.gate_matrix", PlayerAirFeel.applies(true, CampaignKind.FIGHTER) && PlayerAirFeel.applies(true, CampaignKind.BOMBER) && PlayerAirFeel.applies(true, CampaignKind.HELI)
                && !PlayerAirFeel.applies(false, CampaignKind.FIGHTER) && !PlayerAirFeel.applies(true, CampaignKind.SHIP) && !PlayerAirFeel.applies(true, CampaignKind.TOR)
                && !PlayerAirFeel.applies(true, null) ? 1 : 0);
        row("unit.feel_off_is_legacy", PlayerAirFeel.of(0, 9, .1, .1, .5, .1) == PlayerAirFeel.LEGACY && PlayerAirFeel.LEGACY.flareScale() == 1
                && PlayerAirFeel.LEGACY.chaffScale() == 1 && PlayerAirFeel.LEGACY.evadeScale() == 1 ? 1 : 0);
    }

    public static void main(String[] args) {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 40;
        PlayerAirFeel tuned = PlayerAirFeel.of(1, Double.parseDouble(System.getProperty("bal.fuze", "" + PlayerAirFeel.FUZE)),
                Double.parseDouble(System.getProperty("bal.decoy", "" + PlayerAirFeel.DECOY)), Double.parseDouble(System.getProperty("bal.flare", "" + PlayerAirFeel.FLARE)),
                Double.parseDouble(System.getProperty("bal.evade", "" + PlayerAirFeel.EVADE)), Double.parseDouble(System.getProperty("bal.chaff", "" + PlayerAirFeel.CHAFF)));
        PlayerAirFeel[] feels = {PlayerAirFeel.LEGACY, tuned};
        String[] names = {"old", "new"};
        String[] reasons = {HIT, FUZE_GAP, DECOY, EVADE, ENERGY, LOCK};
        // radar / adopted rounds at a virtual fighter
        double[][] ranges = {{800, 0}, {1600, 0}, {3000, 1}}; String[] rn = {"near800", "mid1600", "far3000"};
        double[] aspects = {0, 90, 180}; String[] an = {"head", "beam", "tail"};
        String[] ais = {"passive", "evade", "evade_decoy"};
        for (int f = 0; f < 2; f++) {
            Map<String, Integer> total = new LinkedHashMap<>(); int shots = 0;
            for (int ri = 0; ri < 3; ri++) for (int ai = 0; ai < 3; ai++) for (String aiMode : ais) for (double skill : new double[]{.5, .8}) {
                if (aiMode.equals("passive") && skill > .5) continue;
                double[] prof = ranges[ri][1] > 0 ? FAR : MED;
                Map<String, Integer> c = radarCell(rn[ri], prof, ranges[ri][0], aspects[ai], aiMode, skill, feels[f], n, (ri * 31 + ai) * 101 + aiMode.hashCode() % 97 + (int) (skill * 10), false);
                int cn = c.values().stream().mapToInt(Integer::intValue).sum(); shots += cn;
                c.forEach((k, v) -> total.merge(k, v, Integer::sum));
                row(names[f] + ".radar." + rn[ri] + "." + an[ai] + "." + aiMode + ".s" + (int) (skill * 10) + ".hit", c.getOrDefault(HIT, 0) / (double) cn);
            }
            for (String k : reasons) row(names[f] + ".radar.all." + k, total.getOrDefault(k, 0) / (double) shots);
            // per AI mode aggregate
            for (String aiMode : ais) { int h = 0, all = 0; for (Map.Entry<String, Double> e : ROWS.entrySet()) if (e.getKey().startsWith(names[f] + ".radar.") && e.getKey().contains("." + aiMode + ".s")) { h += (int) Math.round(e.getValue() * n); all += n; }
                row(names[f] + ".radar.mode." + aiMode + ".hit", h / (double) all); }
        }
        // IR rounds at a virtual fighter (no evasion / decoys exist on this path)
        double[] irRanges = {400, 700, 1000}; String[] irn = {"r400", "r700", "r1000"};
        for (int f = 0; f < 2; f++) {
            Map<String, Integer> total = new LinkedHashMap<>(); int shots = 0;
            for (int ri = 0; ri < 3; ri++) for (int ai = 0; ai < 3; ai++) {
                Map<String, Integer> c = radarCell(irn[ri], IR, irRanges[ri], aspects[ai], "passive", .5, feels[f], n, 5000 + ri * 13 + ai, true);
                int cn = c.values().stream().mapToInt(Integer::intValue).sum(); shots += cn; c.forEach((k, v) -> total.merge(k, v, Integer::sum));
                row(names[f] + ".ir." + irn[ri] + "." + an[ai] + ".hit", c.getOrDefault(HIT, 0) / (double) cn);
            }
            for (String k : reasons) row(names[f] + ".ir.all." + k, total.getOrDefault(k, 0) / (double) shots);
        }
        // live aircraft (TacPilot defence): flares vs player IR, beam + chaff vs player radar AAM
        for (int f = 0; f < 2; f++) for (boolean dispense : new boolean[]{false, true}) {
            liveRows(names[f] + ".flare." + (dispense ? "on" : "off"), feels[f], dispense, true, n, reasons);
            liveRows(names[f] + ".live_radar." + (dispense ? "on" : "off"), feels[f], dispense, false, n, reasons);
        }
        // scope: the same shots through the production gate (PlayerAirFeel.applies) must be the old numbers exactly
        String[][] scope = {{"ai_round", "false", "FIGHTER"}, {"pvp", "true", ""}, {"ship_target", "true", "SHIP"}, {"player_aircraft", "true", "FIGHTER"}};
        for (String[] sc : scope) {
            PlayerAirFeel g = PlayerAirFeel.applies(Boolean.parseBoolean(sc[1]), sc[2].isEmpty() ? null : CampaignKind.valueOf(sc[2])) ? tuned : PlayerAirFeel.LEGACY;
            liveRows("scope." + sc[0] + ".flare.on", g, true, true, n, new String[]{HIT});
            liveRows("scope." + sc[0] + ".live_radar.on", g, true, false, n, new String[]{HIT});
        }
        units();
        // live aircraft hull fuze geometry (player radar AAM): passes 0..8 blocks off the hull
        int[] should = new int[2], shouldBurst = new int[4], falseBurst = new int[2], far = new int[1];
        Random r = new Random(4242);
        for (int i = 0; i < 4000; i++) {
            Vec3 dir = new Vec3(r.nextGaussian(), r.nextGaussian() * .4, r.nextGaussian()).normalize();
            Vec3 jetV = new Vec3(4, 0, 0), rel = dir.scale(13).subtract(jetV);           // 13 b/t round, 4 b/t jet
            Vec3 perp = rel.cross(new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian())).normalize();
            Vec3 aimAt = new Vec3(r.nextDouble() * 12 - 6, r.nextDouble() * 2 - 1, r.nextDouble() * 13 - 6).add(perp.scale(r.nextDouble() * 9));
            Vec3 start = aimAt.subtract(rel.normalize().scale(60)).add(rel.scale(r.nextDouble()));
            double truth = 1e9; for (int k = 0; k <= 400; k++) truth = Math.min(truth, hullDistance(start.add(rel.scale(k * 10 / 400.0))));
            boolean[] b = hullPass(start, rel, 10, PlayerAirFeel.DEFAULT);
            if (truth <= LETHAL) { should[0]++; if (b[0]) shouldBurst[0]++; if (b[1]) shouldBurst[1]++; }
            else if (truth > LETHAL + .5) { far[0]++; if (b[0]) falseBurst[0]++; if (b[1]) falseBurst[1]++; }
        }
        row("old.hull.should_burst", shouldBurst[0] / (double) should[0]);
        row("new.hull.should_burst", shouldBurst[1] / (double) should[0]);
        row("old.hull.far_burst", falseBurst[0] / (double) Math.max(1, far[0]));
        row("new.hull.far_burst", falseBurst[1] / (double) Math.max(1, far[0]));
        row("hull.samples_should", should[0]);
    }
}
