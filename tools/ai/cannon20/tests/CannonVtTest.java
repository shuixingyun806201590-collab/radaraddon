package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;
import static com.yourname.radaraddon.cannon.CannonVtFuse.*;

public final class CannonVtTest {
    private static int checks;
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        ++checks;
    }

    private static void near(double actual, double expected) {
        check(Math.abs(actual - expected) < 1e-7, actual + " != " + expected);
    }

    public static void main(String[] args) {
        var pilot = new UUID(0, 51);
        var target = new UUID(0, 75);
        check(protectedTarget(pilot, pilot, 9, 0), "operator after dismount");
        check(protectedTarget(pilot, target, 9, 9), "same hull");
        check(!protectedTarget(pilot, target, 9, 10), "other hull");
        check(!protectedTarget(null, target, 0, 0), "two unmounted entities are not shipmates");

        Vec3 muzzle = new Vec3(100, 54, -25);
        Vec3 start = muzzle.add(8, 0, 0), end = muzzle.add(16, 0, 0);
        double armed = armedFrom(muzzle, start, end);
        near(armed, .5);
        check(!armed(muzzle, muzzle.add(11.9999,0,0)), "target in protected range");
        check(armed(muzzle, muzzle.add(12,0,0)), "exact threshold");
        check(armedFrom(muzzle, start, muzzle.add(11.9999,0,0)) == MISS, "before arming");
        near(armedFrom(muzzle, muzzle.add(0,-8,0), muzzle.add(0,-12,0)), 1);
        near(armedFrom(muzzle, muzzle, muzzle.add(12,0,16)), .6);
        System.out.println("VT safety PASS 12 blocks, threshold interpolation, operator and same ship excluded");

        double last = 0;
        for (var p : AircraftCannonProfile.values()) {
            var box = new CannonMagazine(p);
            box.restore(2, new byte[] {1,4});
            byte[] before = box.snapshot();
            int taken = box.refill(VT, 250);
            if (p.caliberMm < 40) {
                check(!p.accepts(VT) && p.proximityRadius() == 0, p.id);
                check(taken == 0 && box.rounds() == 2 && Arrays.equals(before, box.snapshot()), "reject " + p.id);
                box.restore(3, new byte[] {1,5,4});
                check(Arrays.equals(before, box.snapshot()), "no injected VT via saved belt");
                System.out.println("VT refusal PASS " + p.id + " consumed=0 orderedBelt=unchanged");
                continue;
            }
            check(p.accepts(VT) && taken == p.capacity-2 && box.rounds() == p.capacity, "load " + p.id);
            box.restore(box.rounds(), box.snapshot());
            check(box.consume() == HEI && box.consume() == APHE && box.consume() == VT, "mixed VT reload");
            double r = p.proximityRadius();
            near(r, switch (p.caliberMm) { case 40 -> 3.5; case 57 -> 4.5; case 75 -> 5.5; default -> -1; });
            check(r > last, "ordered trigger ranges");
            last = r;
            check(p.splash(VT, r) > 0, "trigger is inside damage envelope");
            var atLimit = start.add(6,r,0);
            var tangent = new AABB(atLimit, atLimit);
            near(entry(start, end, armed, tangent, r), .75);
            check(entry(start, end, armed, tangent.move(0,.0001,0), r) == MISS, "outside radius");
            check(entry(start, end, armed, tangent.move(0,-.01,r), r) == MISS, "inflated box corner");
            near(entry(start, end, armed, tangent.move(0,-r,0), r), .5);
            check(entry(start, end, MISS, tangent, r) == MISS, "unarmed segment");
            // Both tick endpoints miss the tangent. A direct hit earlier in the tick truncates the search.
            check(entry(start, start.add(5,0,0), .8, tangent, r) == MISS, "behind contact");
            near(entry(start, end, armed, tangent.move(0,0,0).inflate(.125,0,.125), r), (6-.125)/8);
            System.out.println("VT sweep PASS " + p.id + " radius=" + r + " tangent, first entry, clipped contact, mixed belt");
        }
        System.out.println("CannonVtTest PASS checks=" + checks);
    }
}
