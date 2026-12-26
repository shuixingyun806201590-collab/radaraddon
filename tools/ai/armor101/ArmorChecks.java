package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.TraverseRig;
import com.yourname.radaraddon.rcws.RcwsCrewServo;

public final class ArmorChecks {
    public static void main(String[] args) {
        assert GroundGuardRules.yawDps("t72") == GroundGunSpec.t72(null).yawSlewDps;
        int prev = 0;
        for (String model : new String[]{"t72", "n54", "n90m", "n1000"}) {
            int dps = GroundGuardRules.yawDps(model);
            GroundGuardReview review = new GroundGuardReview();
            int ticks = TraverseRig.turn(dps, 0, 180, (t, error) -> {
                review.traversing(t, error);
                assert !review.failed("other", t, false, GroundGuardRules.CANNON_RELOAD, true);
            });
            assert ticks > prev && ticks > 3600.0 / dps;
            prev = ticks;
            int right = TraverseRig.turn(dps, 0, 90, (t,e) -> {});
            assert right == TraverseRig.turn(dps, 0, -90, (t,e) -> {});
            assert TraverseRig.turn(dps, 179, -179, (t,e) -> {}) < 30;
            assert TraverseRig.turn(dps, -179, 179, (t,e) -> {}) < 30;
            TraverseRig.transitions(dps);
            System.out.printf("%s %d deg/s, 90 deg %.2fs, 180 deg %.2fs (20 TPS, within 0.05 deg)%n",
                    model, dps, right / 20.0, ticks / 20.0);
        }
        GroundGuardReview review = new GroundGuardReview();
        for (int i = 0; i <= 190; i++) {
            review.traversing(i, 88 + (i % 2));
            assert review.failed("jam", i, false, 110) == (i == 190);
        }
        for (int i = 0; i <= 16; i++) assert review.failed("cover", i, true, 110) == (i == 16);
        int z = GroundGuardRules.yawDps("z90m");
        assert RcwsCrewServo.step(0,0,160,10,-60,60,z)[0] == 1.8f;
        assert RcwsCrewServo.step(0,0,160,10,-60,60)[0] == 2.25f;
        assert RcwsCrewServo.step(179,0,-179,10,-60,60,z)[0] < -179;
        assert RcwsCrewServo.step(0,0,160,10,-60,60,Float.NaN) == null;
        System.out.println("PASS turn, seam, brake, hull, gaps, review, RCWS and player isolation");
    }
}
