package com.yourname.radaraddon.campaign.soldier;

import org.junit.Test;

import static org.junit.Assert.*;

public class SoldierTurnTest {
    @Test public void idleAndNonLoopingClipsRecenterAlongShortestArc() {
        for (int rate : new int[]{1, 3, 6, 12}) for (float side : new float[]{-1, 1}) {
            float pelvis = side * 179, leg = SoldierBlend.wrap(pelvis + side * 55);
            float dt = 1f / rate;
            for (int i = 0; i < 8 * rate; i++) {
                float target = SoldierGait.legTarget(leg, pelvis, i % 2 == 0, i % 2 != 0, 0, SoldierGait.FORWARD, 0, 0);
                assertEquals(pelvis, target, 0);
                float next = SoldierBlend.approachYaw(leg, target, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
                assertTrue(Math.abs(next - leg) <= 30 * dt + .001f);
                assertTrue(Math.abs(SoldierBlend.wrap(pelvis - next)) <= Math.abs(SoldierBlend.wrap(pelvis - leg)));
                leg = next;
            }
            assertEquals(0, SoldierGait.legOffsetOf(leg, pelvis), .001f);
            assertEquals(2 * side, SoldierRig.twist(-pelvis, pelvis), .001f);
            assertEquals(pelvis + 2 * side, SoldierRig.approachTwist(pelvis, -pelvis, 1), .001f);
        }
    }

    @Test public void stopWhileAimingKeepsWorldAimAndDoesNotFlipUpperBody() {
        float[] pose = new float[27], prev = new float[27], rest = new float[9];
        for (int side : new int[]{-1, 1}) for (int roll : new int[]{-18, 0, 18}) {
            for (int i = 0; i <= 110; i++) {
                float turn = side * (55 - i * .5f);
                pose[4] = 0;
                pose[12] = -16;
                pose[13] = side * 60;
                pose[14] = roll;
                pose[22] = 47;
                double[][] aim = rotation(pose);
                SoldierRig.turnLegs(pose, 0, 1, turn);
                assertTrue(Math.abs(pose[13]) <= 75);
                assertEquals(47, pose[22], 0);
                double[][] actual = SoldierRig.mul(SoldierRig.rotY(pose[4]), rotation(pose));
                for (int row = 0; row < 3; row++) assertArrayEquals(aim[row], actual[row], 1e-5);
                if (i > 0) {
                    for (int k = 12; k <= 14; k++) assertTrue(Math.abs(prev[k] - pose[k]) < 3);
                    assertTrue(SoldierRig.nodeAngle(prev, pose, 1, rest) <= .501);
                }
                System.arraycopy(pose, 0, prev, 0, pose.length);
            }
        }
    }

    private static double[][] rotation(float[] pose) {
        return SoldierRig.mul(SoldierRig.rotZ(pose[14]), SoldierRig.mul(SoldierRig.rotY(pose[13]), SoldierRig.rotX(pose[12])));
    }

    @Test public void layeredTurnStaysBoundedEvenAtRestAndOnRepeatPasses() {
        var spring = new SoldierInertialBlend(3, 0, new int[]{-1,-1,-1,-1,-1,-1,-1,-1}, -1, -1);
        float[] frame = new float[27];
        double[] scratch = new double[4];
        for (int tick = 0; tick <= 40; tick++) {
            frame[4] = 0;
            frame[13] = tick < 20 ? 88 : -86;
            float leg = tick < 10 ? 55 : 0;
            spring.apply(frame, tick == 0 ? -1 : 1, tick/10, 0, 0, 0);
            SoldierRig.turnLegs(frame, 0, 1, leg, scratch);
            assertTrue(Math.abs(frame[13]) <= 75);
            float[] drawn = frame.clone();
            spring.apply(frame, 0, tick/10, 0, 0, 0);
            SoldierRig.turnLegs(frame, 0, 1, leg, scratch);
            assertArrayEquals(drawn, frame, 0);
        }
    }
}
