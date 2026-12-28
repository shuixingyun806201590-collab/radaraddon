package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;

/** Pure terrain side of StalkerDrive. Ground elevation only; no teleport or VS force simulation. */
public final class StalkerPathTest {
    static int checks;
    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        checks++;
    }

    static StalkerPath route(CoreGround g, StalkerBrain b, StalkerSense s) {
        StalkerPath p = new StalkerPath();
        p.choose(g, .5, .5, 1, 0, 1, 6, 9.5, .5, b, s);
        return p;
    }

    public static void main(String[] args) {
        CoreGround flat = (x,z) -> 0;
        CoreGround building = (x,z) -> x >= 3 && Math.abs(z) <= 3 ? 5 : 0;
        StalkerBrain b = new StalkerBrain();
        StalkerSense s = new StalkerSense();
        StalkerPath p = route(flat, b, s);
        check(p.valid && p.x > .99 && !p.wall, "flat approach");
        p = route((x,z) -> Double.NaN, b, s);
        check(!p.valid, "unknown terrain is not a path");
        p = route((x,z) -> x >= 3 ? Double.NaN : 0, b, s);
        check(p.valid && p.x < .4, "turn before a missing chunk");
        p = route((x,z) -> x >= 4 ? -5 : 0, b, s);
        check(p.valid && p.x < .6, "turn before a drop");
        p = route(building, b, s);
        check(p.valid && !p.wall && Math.abs(p.z) > .7, "low climb preference uses alley");
        b.climb = b.high = .8;
        p = route(building, b, s);
        check(p.valid && p.wall && p.x > .9, "reachable high roof preferred");
        p.choose(building, .5, .5, 1, 0, 1, 2, 9.5, .5, b, s);
        check(p.valid && !p.wall && p.align, "a short-legged hull turns away from the same roof");
        p = route((x,z) -> x >= 2 && Math.abs(z) < 2 ? 18 : 0, b, s);
        check(p.valid && !p.wall && p.x < .5, "no blind climb up an endless face");
        b.state = StalkerBrain.FLANK;
        s.heavy = true;
        for (int sign : new int[]{-1,1}) {
            b.side = sign;
            p = route(flat, b, s);
            check(p.valid && p.x < .55 && sign*p.z > .8, "flank side " + sign);
        }
        b.retreat = true;
        b.state = StalkerBrain.CRIPPLED;
        s.lostLegs = 1;
        p = route(flat, b, s);
        check(p.valid && p.x < -.7 && !p.wall, "withdraw from fire");
        p = route((x,z) -> x < 0 ? 3 : 0, b, s);
        check(!p.valid, "broken leg must not charge or climb");
        b.retreat = s.heavy = false;
        b.state = StalkerBrain.STALK;
        b.climb = b.high = 0;
        s.lostLegs = 0;
        p = route((x,z) -> x <= 3 && z >= 3 ? 5 : 0, b, s);
        check(p.valid && p.x > .8 && p.z > .1, "stalk along accessible cover");
        for (int i = 0; i < 8; i++) p.choose(flat, .5, .5, 1, 0, 1, 6, 9.5, .5, b, s);
        check(p.valid && Math.abs(p.z) > .6, "no progress changes the approach");
        p = new StalkerPath();
        p.choose(flat, .5, .5, 1, 0, 1, 6, Double.NaN, Double.NaN, b, s);
        check(p.valid && p.x > .9, "patrol without a target");
        p.choose(flat, 21, .5, 1, 0, 1, 6, Double.NaN, Double.NaN, b, s);
        check(p.valid && p.x < -.9, "return to patrol centre");
        p.roadX=55; p.roadZ=.5;
        p.choose(flat, 21, .5, 1, 0, 1, 6, Double.NaN, Double.NaN, b, s);
        check(p.valid && p.x > .9, "city waypoint replaces local wander centre");
        p.roadX=Double.NaN; p.roadZ=Double.NaN;
        p.choose(flat, 21, .5, 1, 0, 1, 6, Double.NaN, Double.NaN, b, s);
        check(p.valid && p.x < -.9, "expired waypoint restores local patrol");
        b.climb = b.high = 1;
        CoreGround lip = (x,z) -> x <= -12 ? 3 : 0;
        p = new StalkerPath();
        p.choose(lip, .5, .5, -1, 0, 5.5, 6, -24, .5, b, s, 9);
        check(p.valid && p.align && !p.wall && p.x > -.5, "S50 turns before the nose reaches a high ledge");
        p.choose((x,z) -> x <= -12 ? 1 : 0, .5, .5, -1, 0, 5.5, 6, -24, .5, b, s, 9);
        check(p.valid && !p.align && !p.wall && p.x < -.99, "S50 crosses a low step");
        p.choose((x,z) -> Math.max(0, -x/3), .5, .5, -1, 0, 5.5, 6, -24, .5, b, s, 9);
        check(p.valid && !p.wall && p.x < -.99, "S50 distinguishes a ramp from a single tall ledge");
        p.choose((x,z) -> x <= -12 && z == 9 ? Double.NaN : 0, .5, .5, -1, 0, 5.5, 6, -24, .5, b, s, 9);
        check(p.valid && p.x > -.99, "outer S50 pads avoid unloaded columns");
        p.choose(lip, .5, .5, -1, 0, 1, 6, -24, .5, b, s);
        check(p.valid && !p.align && p.x < -.99, "the small walker retains its short scan");
        System.out.println("StalkerPath: " + checks + " checks passed");
    }
}
