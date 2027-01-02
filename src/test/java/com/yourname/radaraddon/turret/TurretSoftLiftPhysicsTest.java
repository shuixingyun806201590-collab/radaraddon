package com.yourname.radaraddon.turret;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class TurretSoftLiftPhysicsTest {
    private static final Direction[] HEADINGS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final double[] YAWS = {0.0, 45.0, 90.0, 180.0, -90.0, 135.0};

    @Test public void anchorForCenterRecoversWorldCenterAtAnyYaw() {
        Vec3 center = new Vec3(12.25, 64.5, -7.75);
        for (int size : TurretRingSpec.SIZES) {
            for (Direction fac : HEADINGS) {
                for (double yaw : YAWS) {
                    double[] q = TurretSoftLift.poseQuat(yaw, 0.0, 0.0);
                    Vec3 anchor = TurretSoftLift.anchorForCenter(center, size, fac, q);
                    Vec3 recovered = anchor.add(TurretSoftLift.rotatedOffset(size, fac, q, 0.0));
                    assertEquals("x size=" + size + " fac=" + fac + " yaw=" + yaw, center.x, recovered.x, 1.0e-6);
                    assertEquals("y size=" + size + " fac=" + fac + " yaw=" + yaw, center.y, recovered.y, 1.0e-6);
                    assertEquals("z size=" + size + " fac=" + fac + " yaw=" + yaw, center.z, recovered.z, 1.0e-6);
                }
            }
        }
    }

    @Test public void evenRingHalfTurnShiftsRotatedOffsetByOneBlock() {
        // 4x4 NORTH has centerOffset (0, 0); rotating 180 deg around (0.5, 0.5) moves it to (1.0, 1.0).
        double[] q180 = TurretSoftLift.poseQuat(180.0, 0.0, 0.0);
        Vec3 off = TurretSoftLift.rotatedOffset(4, Direction.NORTH, q180, 1.4);
        assertEquals(1.0, off.x, 1.0e-6);
        assertEquals(1.4, off.y, 1.0e-6);
        assertEquals(1.0, off.z, 1.0e-6);
    }

    @Test public void slackCableNeverPushesTurretDownward() {
        // Hook is only 1.0m above turret sling point while rope length is 4.0m (slack).
        Vec3 hook = new Vec3(0.0, 11.0, 0.0);
        Vec3 sling = new Vec3(0.0, 10.0, 0.0);
        TurretSoftLift.RopeStep step = TurretSoftLift.solveRope(hook, sling, Vec3.ZERO, 4.0);
        assertFalse(step.taut());
        assertFalse(step.lifting());
        assertEquals(-TurretSoftLift.GRAVITY * 0.92, step.velocity().y, 1.0e-6);
        assertEquals(0.0, step.targetTiltX(), 1.0e-6);
        assertEquals(0.0, step.targetTiltZ(), 1.0e-6);
    }

    @Test public void tautCablePullsTowardHookWithBoundedSwingTilt() {
        Vec3 hook = new Vec3(0.0, 15.0, 0.0);
        Vec3 sling = new Vec3(3.0, 10.0, 1.0); // dist ~= 5.916 > ropeLen 4.0
        TurretSoftLift.RopeStep step = TurretSoftLift.solveRope(hook, sling, new Vec3(0.2, -0.3, 0.0), 4.0);
        assertTrue(step.taut());
        assertTrue("taut cable must pull upward", step.velocity().y > -0.3);
        assertTrue("taut cable must pull back toward hook X", step.velocity().x < 0.2);
        assertTrue(Math.abs(step.targetTiltX()) <= TurretSoftLift.MAX_TILT_DEG);
        assertTrue(Math.abs(step.targetTiltZ()) <= TurretSoftLift.MAX_TILT_DEG);
    }

    @Test public void tiltSpringClampsAndSettlesCleanly() {
        double val = 25.0, vel = 5.0;
        for (int i = 0; i < 80; i++) {
            double[] next = TurretSoftLift.stepTilt(val, vel, 0.0);
            val = next[0];
            vel = next[1];
            assertTrue(Math.abs(val) <= TurretSoftLift.MAX_TILT_DEG);
        }
        assertEquals(0.0, val, 1.0e-6);
        assertEquals(0.0, vel, 1.0e-6);
    }
}
