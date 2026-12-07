package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.*;
import java.util.List;

/** Deterministic production-code checks; not a native flight simulator. */
public final class AcmHighSpeedHarness {
    private static int checks;
    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError(label);
    }
    private static AcmSelf self(AcmVec p, AcmVec n, double v, long tick) {
        return new AcmSelf(p.x, p.y, p.z, n.x * v / 20, n.y * v / 20, n.z * v / 20,
                n.x, n.y, n.z, v / 20, 0, tick, 1, 1);
    }
    private static AcmContact contact(AcmVec p, AcmVec v, long tick) {
        AcmVec n = v.norm(AcmVec.NORTH);
        return new AcmContact(2, p.x, p.y, p.z, v.x / 20, v.y / 20, v.z / 20,
                n.x, n.y, n.z, 0, false, true, false, tick);
    }
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("legacy")) {
            legacy();
            System.out.println("PASS legacy envelope checks=" + checks);
            return;
        }
        AcmEnergy en = AcmEnergy.fighter();
        check(AcmUnits.toTaovSpeed(AcmBrain.SPEED_MAX) == 440, "brain output retains fighter maximum");
        check(AcmDefense.SPEED_MAX == AcmBrain.SPEED_MAX, "defense shares maximum");
        check(AcmEnergy.attacker().vMax == 52 && AcmEnergy.forAirframe(AcmEnergy.HELI) == null,
                "attacker and helicopter models unchanged");
        check(en.withMaxTurn(6).rMax == en.rMax, "old graph yaw cap cannot defeat g limit");
        check(en.withMaxTurn(0) == en && en.withMaxTurn(Double.NaN) == en, "invalid native turn cap ignored");
        for (double v = 0; v <= 550; v += 0.5) {
            double normalG = v * Math.toRadians(en.maxTurnRateDeg(v)) * 20 / en.gravity;
            check(Math.hypot(1, normalG) <= 9.000001, "coordinated level-turn g limit at " + v);
        }
        AcmEnergyState start = new AcmEnergyState(0);
        en.step(start, 0, 0, 1, en.vMax);
        check(start.speed > 0 && start.speed <= 1.75, "no free speed on spawn: " + start.speed);
        AcmEnergyState run = new AcmEnergyState(80);
        int to300 = 0;
        while (run.speed < 300 && to300 < 400) {
            double prev = run.speed;
            en.step(run, 0, 0, 1, en.vMax);
            check(run.speed - prev <= 1.750001, "acceleration bounded per tick");
            to300++;
        }
        check(to300 <= 300, "80 to 300 m/s within 15 s");
        System.out.printf(java.util.Locale.ROOT, "ACCEL 80->300: %.2f s%n", to300 / 20.0);
        AcmEnergyState turn = new AcmEnergyState(en.vCorner);
        for (int i = 0; i < 100; i++) en.step(turn, en.maxTurnRateDeg(turn.speed), 0, 1, en.vMax);
        check(turn.speed < en.vCorner - 5, "maximum turn bleeds energy");
        AcmEnergyState climb = new AcmEnergyState(300), level = new AcmEnergyState(300);
        en.step(climb, 0, 10, 1, 440); en.step(level, 0, 0, 1, 440);
        check(climb.speed < level.speed, "climb costs energy");
        check(FighterCombatEnvelope.interceptLeadSeconds(6000, 0, 0, 1000, 0, 0, 440) == 0,
                "uncatchable target has no fictitious positive intercept");
        double crossing = FighterCombatEnvelope.interceptLeadSeconds(3000, 0, 0, 0, 0, 300, 400);
        check(Math.abs(crossing - 3000 / Math.sqrt(400 * 400 - 300 * 300)) < 1e-8,
                "crossing intercept solves trajectory rather than fixed three seconds");
        AcmManeuverBrain m = new AcmManeuverBrain();
        m.setMaxTurn(1, 6);
        AcmEnergy cached = m.memory(1).energy;
        for (int i = 0; i < 100; i++) m.setMaxTurn(1, 6);
        check(m.memory(1).energy == cached, "bounded native cap does not rebuild model each tick");
        AcmCommand turnCmd = m.account(self(new AcmVec(0, 1000, 0), new AcmVec(1, 0, 0), 400, 1),
                new AcmCommand(0, 0, 1, 22, false, 0, 0, "defend"));
        check(AcmVec.angleDeg(new AcmVec(1, 0, 0), new AcmVec(turnCmd.dx, turnCmd.dy, turnCmd.dz))
                <= en.maxTurnRateDeg(400) + 1e-6, "defense account applies actual direction limit");
        for (double targetSpeed : new double[] {200, 300, 400, 1000}) {
            pursue(targetSpeed, false);
            if (targetSpeed < 1000) pursue(targetSpeed, true);
        }
        AcmManeuvers.set(null);
        System.out.println("PASS highspeed checks=" + checks);
    }
    private static void legacy() {
        check(FighterCombatEnvelope.legacyManeuverSpeed(44) == 220, "climb band");
        check(FighterCombatEnvelope.legacyManeuverSpeed(48) == 260, "cruise band");
        check(FighterCombatEnvelope.legacyManeuverSpeed(52) == 360, "fast band");
        check(FighterCombatEnvelope.legacyManeuverSpeed(58) == 440, "extension band");
        check(FighterCombatEnvelope.legacyManeuverSpeed(4) == 4, "taxi left alone");
        check(FighterCombatEnvelope.legacyManeuverSpeed(300) == 300, "explicit high-speed configuration retained");
        FighterLegacyEnvelope envelope = new FighterLegacyEnvelope();
        AcmVec nose = new AcmVec(1, 0, 0);
        double speed = 0;
        for (int tick = 0; tick < 400; tick++) {
            AcmCommand c = envelope.command(tick, nose, nose, speed, 440);
            double next = AcmUnits.toTaovSpeed(c.speed);
            check(c.finite() && next > speed && next - speed <= 1.750001, "bounded legacy acceleration");
            check(envelope.command(tick, nose, nose, speed, 440) == c, "same tick cannot integrate twice");
            speed = next;
        }
        check(speed > 390 && speed < 440, "legacy speed can catch ordinary players: " + speed);
        AcmCommand resume = envelope.command(10000, nose, nose, 50, 440);
        check(AcmUnits.toTaovSpeed(resume.speed) < 52, "unloaded time does not grant free acceleration");
        for (double v = 110; v <= 440; v += 5) {
            AcmCommand c = envelope.command(10001 + (long) v, nose, new AcmVec(0, 0, 1), v, 440);
            check(AcmVec.angleDeg(nose, new AcmVec(c.dx, c.dy, c.dz)) <= AcmEnergy.fighter().maxTurnRateDeg(v) + 1e-6,
                    "legacy desired turn respects speed envelope");
        }
        System.out.printf(java.util.Locale.ROOT, "LEGACY spawn->20 s: %.1f m/s%n", speed);
    }
    private static void pursue(double targetSpeed, boolean crossing) {
        AcmBrain brain = new AcmBrain();
        AcmManeuverBrain maneuver = new AcmManeuverBrain();
        maneuver.personaEnabled = false;
        maneuver.setMaxTurn(1, 6);
        AcmManeuvers.set(maneuver);
        AcmVec pos = new AcmVec(0, 250, 0), nose = new AcmVec(1, 0, 0);
        AcmVec tgt = new AcmVec(6000, 250, 0);
        AcmVec tv = crossing ? new AcmVec(0, 0, targetSpeed) : new AcmVec(targetSpeed, 0, 0);
        double speed = 200, minRange = 6000, maxSpeed = speed;
        int ticks = 0;
        for (; ticks < 4800 && minRange > 1500; ticks++) {
            AcmSelf own = self(pos, nose, speed, ticks);
            AcmContact ct = contact(tgt, tv, ticks);
            AcmCommand cmd = brain.tick(new AcmBrainInput(own, List.of(ct), null, false,
                    AcmKinds.NONE, false, null, null, 0, null, null));
            cmd = maneuver.account(own, cmd);
            check(cmd.finite(), "finite flight output");
            double nextSpeed = AcmUnits.toTaovSpeed(cmd.speed);
            check(nextSpeed <= 440.000001, "no escape-target speed copying");
            check(nextSpeed - speed <= 1.9, "no instantaneous acceleration in integrated brain");
            AcmVec nextNose = new AcmVec(cmd.dx, cmd.dy, cmd.dz);
            check(AcmVec.angleDeg(nose, nextNose) <= AcmEnergy.fighter().maxTurnRateDeg(speed) + 1e-5,
                    "integrated turn rate bounded");
            speed = nextSpeed; nose = nextNose;
            pos = pos.addScaled(nose, speed / 20);
            tgt = tgt.addScaled(tv, 1.0 / 20);
            minRange = Math.min(minRange, pos.distance(tgt));
            maxSpeed = Math.max(maxSpeed, speed);
            if (targetSpeed == 400 && !crossing && ticks % 600 == 0) {
                System.out.printf(java.util.Locale.ROOT, "TRACE t=%.0f range=%.1f speed=%.1f nose=(%.3f,%.3f,%.3f) mode=%s%n",
                        ticks / 20.0, pos.distance(tgt), speed, nose.x, nose.y, nose.z, maneuver.memory(1).label);
            }
        }
        check(targetSpeed >= 1000 ? pos.distance(tgt) > 6000 : minRange <= 1500,
                "pursuit outcome target=" + targetSpeed + " crossing=" + crossing + " range=" + minRange);
        System.out.printf(java.util.Locale.ROOT, "PURSUIT target=%.0f crossing=%s seconds=%.1f minRange=%.1f maxSpeed=%.1f%n",
                targetSpeed, crossing, ticks / 20.0, minRange, maxSpeed);
    }
}
