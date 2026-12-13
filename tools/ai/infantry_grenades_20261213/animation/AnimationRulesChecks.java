package grenadechecks;

import com.yourname.radaraddon.campaign.soldier.SoldierBlend;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadePose;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;

/** Real production pure-Java rules. The old SoldierPose must fail the AIM -> THROW counterexample. */
public final class AnimationRulesChecks {
    private static int checks;
    private static void check(boolean condition, String name) {
        checks++;
        if (!condition) throw new AssertionError(name);
    }

    public static void main(String[] args) {
        for (float tick = 0; tick < SoldierPose.THROW_LEN; tick += .25f) {
            float[] f = SoldierPose.frame(SoldierPose.THROW, SoldierPose.AIM, tick, 100, 0, true);
            check(f[0] == SoldierPose.THROW && f[1] == tick, "AIM lowering swallowed THROW at " + tick);
        }
        check(SoldierPose.frame(SoldierPose.SIGNAL, SoldierPose.AIM, 3, 100, 0)[0] == SoldierPose.SIGNAL,
                "signal starts immediately");
        check(SoldierPose.frame(SoldierPose.RELOAD, SoldierPose.AIM, 3, 100, 0)[0] == SoldierPose.AIM,
                "reload keeps its lowering");
        check(SoldierPose.frame(SoldierPose.AIM, SoldierPose.THROW, 0, 100, 0)[1] == SoldierPose.SHOULDERED,
                "return to aim remains shouldered");
        check(SoldierPose.THROW_LEN == 18 && SoldierGrenadePose.LENGTH == 32
                && SoldierGrenadePose.RELEASE == 18 && SoldierGrenadePose.DRAW == 6, "separate smoke/grenade clocks");
        for (float t = 0; t <= 40; t += .25f) {
            check(!SoldierGrenadePose.inHand(false, false, t), "cancelled action has no hand item");
            check(!SoldierGrenadePose.inHand(true, true, t), "released item never reappears");
            check(SoldierGrenadePose.inHand(true, false, t) == (t >= 6), "hand appears after belt pickup");
            check(SoldierGrenadePose.onBelt(false, true, t, 1), "idle remaining grenade returns to belt");
            check(!SoldierGrenadePose.onBelt(false, false, t, 0), "empty kit does not draw belt grenade");
            check(SoldierGrenadePose.onBelt(true, false, t, 1) == (t < 6), "one item during pickup");
            check(!SoldierGrenadePose.onBelt(true, true, t, 1), "recovery does not draw next grenade early");
        }
        check(SoldierGrenadePose.clipTick(25.5f) == 25.5f, "late tracking uses elapsed server time");
        check(SoldierGrenadePose.clipTick(200) == 32, "finished clip stays at recovery endpoint");
        check(SoldierGrenadePose.clipTick(-3) == 0 && SoldierGrenadePose.clipTick(Float.NaN) == 0,
                "invalid age is bounded");
        float[] from = {0, 1, 2, 170, -170, 0, 1, 1, 1};
        float[] to = {4, 5, 6, -170, 170, 80, 2, 3, 4};
        SoldierGrenadePose.blend(from, .5f, to);
        check(to[0] == 2 && to[1] == 3 && to[2] == 4, "positions blend");
        check(to[3] == 180 && to[4] == -180 && to[5] == 40, "rotations take shortest arc");
        check(to[6] == 1.5f && to[7] == 2 && to[8] == 2.5f, "scale blend");
        check(SoldierBlend.weight(6) == 1, "legacy pose has reached pickup by DRAW");
        System.out.println("animation_rule_checks=" + checks);
    }
}
