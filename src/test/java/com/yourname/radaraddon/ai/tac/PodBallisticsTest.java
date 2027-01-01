package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.flight.EnvironmentSnapshot;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.FlightKernel;
import com.yourname.radaraddon.flight.FlightScratch;
import com.yourname.radaraddon.flight.FlightStepResult;
import com.yourname.radaraddon.flight.MunitionProfile;
import com.yourname.radaraddon.flight.MunitionState;
import java.util.Locale;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.*;

public class PodBallisticsTest {
    private static final TacV MUZZLE = new TacV(1024, 123, -438);
    private static final TacV MOVING = new TacV(8, 0, 4);

    @Test public void hoverAndForwardShotsReachGroundContact() {
        for (int range : new int[]{200, 400, 600}) {
            TacV strike = MUZZLE.add(new TacV(0, -60, range));
            for (int speed : new int[]{0, 35}) {
                TacV carrier = new TacV(0, 0, speed);
                for (TacV target : new TacV[]{TacV.ZERO, MOVING}) {
                    TacV dir = GaBallistics.solve(GaBallistics.POD, MUZZLE, carrier, strike, target, null);
                    assertNotNull(dir);
                    double error = groundMiss(dir, carrier, strike, target);
                    System.out.printf(Locale.ROOT, "pod range=%d forward=%d target=%s pitch=%.2f miss=%.4f%n",
                            range, speed, target, Math.toDegrees(Math.asin(dir.y)), error);
                    assertTrue("ground error " + error, error < 1);
                }
            }
        }
    }

    @Test public void plannerUsesFlightSolutionAtBothRangeLimits() {
        for (boolean run : new boolean[]{false, true}) {
            for (int range : new int[]{150, 600}) {
                HeliPicture p = new HeliPicture();
                p.kind = HeliPlanner.KIND_RK;
                p.landTarget = p.los = true;
                p.pos = MUZZLE;
                p.vel = run ? new TacV(0, 0, 35) : TacV.ZERO;
                p.tpos = MUZZLE.add(new TacV(0, -60, Math.sqrt(range * range - 60 * 60)));
                p.tvel = MOVING;
                TacV dir = GaBallistics.solve(GaBallistics.POD, p.pos, p.vel, p.tpos, p.tvel, null);
                assertNotNull(dir);
                HeliCommand command = new HeliCommand(run ? HeliMode.RUN : HeliMode.HOVER, p.vel, 0, "");
                HeliPlanner.weapons(p, new HeliMemory(), dir, p.tpos.sub(p.pos), range, run, command);
                assertTrue(command.fireRockets);
                assertTrue(command.pitch >= HeliBody.AIM_PITCH_MIN && command.pitch <= HeliBody.AIM_PITCH_MAX);
                assertEquals(0, HeliBody.noseOf(command.yaw, command.pitch).sub(dir).len(), 1e-8);
                assertEquals(0, command.rocketAim.sub(p.pos).unit().sub(dir).len(), 1e-8);
            }
        }
        assertFalse(HeliPlanner.rocketRange(149.9));
        assertFalse(HeliPlanner.rocketRange(600.1));
    }

    @Test public void noSolutionForRecedingTargetFasterThanRocket() {
        TacV strike = MUZZLE.add(new TacV(0, -60, 400));
        assertNull(GaBallistics.solve(GaBallistics.POD, MUZZLE, TacV.ZERO, strike, new TacV(0, 0, 180), null));
    }

    /** Replay from the stamped muzzle until the first downward ground crossing, independently of the sight's time or plane. */
    private static double groundMiss(TacV dir, TacV ship, TacV strike, TacV target) {
        MunitionProfile profile = MunitionProfile.prototypeRocket();
        MunitionState s = profile.initialState();
        TacV pos = MUZZLE.add(dir.scale(.55));
        TacV velocity = dir.scale(RocketpodOps.LIGHT_SPEED).add(ship.scale(.05)).scale(20);
        s.positionX = pos.x; s.positionY = pos.y; s.positionZ = pos.z;
        s.velocityX = velocity.x; s.velocityY = velocity.y; s.velocityZ = velocity.z;
        // Logical admission reads projectile yaw/pitch as floats, independently of its inherited velocity.
        float yaw = (float) Math.toDegrees(Math.atan2(dir.x, dir.z));
        float pitch = (float) Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z)));
        TacV axis = HeliBody.noseOf(Math.toRadians(yaw), Math.toRadians(pitch));
        Quaterniond q = new Quaterniond().rotationTo(new Vector3d(0, 0, 1), new Vector3d(axis.x, axis.y, axis.z));
        s.quaternionX = q.x; s.quaternionY = q.y; s.quaternionZ = q.z; s.quaternionW = q.w;
        FlightCommand command = new FlightCommand();
        EnvironmentSnapshot env = new EnvironmentSnapshot();
        FlightStepResult step = new FlightStepResult();
        FlightScratch scratch = new FlightScratch();
        for (int tick = 0; tick < 300; tick++) {
            FlightKernel.sampleEnvironment(1228, 8888 + tick, s.positionY, env);
            FlightKernel.step(profile, s, command, env, step, scratch);
            assertTrue(step.valid);
            for (int i = 1; i < step.pathY.length; i++) {
                if (step.pathY[i] > strike.y) continue;
                double fraction = (step.pathY[i - 1] - strike.y) / (step.pathY[i - 1] - step.pathY[i]);
                double seconds = (tick + (i - 1 + fraction) / (step.pathY.length - 1)) / 20;
                TacV point = strike.add(target.scale(seconds));
                double x = step.pathX[i - 1] + fraction * (step.pathX[i] - step.pathX[i - 1]);
                double z = step.pathZ[i - 1] + fraction * (step.pathZ[i] - step.pathZ[i - 1]);
                return Math.hypot(x - point.x, z - point.z);
            }
            s.copyFrom(step.nextState);
        }
        throw new AssertionError("no ground contact");
    }
}
