package com.yourname.radaraddon.cannon;

import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

public final class CannonAmmoTest {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("failed at check " + (checks + 1));
        checks++;
    }
    public static void main(String[] args) {
        CannonMagazine belt = new CannonMagazine();
        check(belt.rounds() == 250);
        int hei = 0;
        long ready = 0;
        for (int i = 0; i < 250; i++) {
            check(AircraftCannonRules.canFire(belt.rounds(), i * 2L, ready));
            check(belt.consume() == (i % 2 == 0 ? HEI : API));
            if (i < 10 && i % 2 == 0) hei++;
            ready += SINGLE_20.interval;
            check(!AircraftCannonRules.canFire(belt.rounds(), i * 2L + 1, ready));
        }
        check(hei == 5 && ready == 500 && belt.consume() == null);
        check(!AircraftCannonRules.canFire(belt.rounds(), 500, ready));
        check(AircraftCannonRules.spread(0) == .35 && AircraftCannonRules.spread(20) == .75);
        for (var type : CannonAmmo.values()) {
            int left = 250;
            for (var weapon : AircraftCannonProfile.values()) {
                check(belt.rounds() == 0);
                int taken = belt.refill(type, Math.min(80, left));
                left -= taken;
                check(taken == 80 && belt.next() == type);
                for (int n = 0; n < 80; n++) {
                    var fired = belt.consume();
                    check(fired == type && weapon.direct(fired, false) > 0);
                }
                check(belt.consume() == null);
                check(weapon.penetration(APDS) > weapon.penetration(API) && weapon.penetration(APDS) > weapon.penetration(HEI));
            }
            check(left == 10);
            for (boolean armored : new boolean[]{false, true})
                check(SINGLE_30.direct(type, armored) > SINGLE_20.direct(type, armored));
            check(SINGLE_30.radius(type) > SINGLE_20.radius(type));
            check(SINGLE_30.splash(type, 0) > SINGLE_20.splash(type, 0));
            check(SINGLE_20.splash(type, 3) == 0);
            System.out.printf("%s direct 20/30 %.1f/%.1f  armor multiplier %.2f/%.2f%n", type,
                    SINGLE_20.direct(type,false), SINGLE_30.direct(type,false),
                    SINGLE_20.penetration(type), SINGLE_30.penetration(type));
        }
        check(SINGLE_20.direct(HEI,false) == 14 && SINGLE_20.direct(API,false) == 22);
        check(SINGLE_20.radius(HEI) == 2.2 && Math.abs(SINGLE_20.radius(API) - .6) < 1e-8);
        check(SINGLE_20.penetration(API) == 1.6 && SINGLE_20.splash(HEI, 0) == 10);
        check(belt.refill(APDS, 249) == 249 && belt.refill(HEI, 250) == 1 && belt.refill(API, 1) == 0);
        for (int i = 0; i < 205; i++) check(belt.consume() == APDS);
        check(belt.refill(API, 249) == 205);
        var copy = new CannonMagazine();
        copy.restore(250, belt.snapshot());
        for (int n=0; n<250; n++) check(copy.consume() == (n < 44 ? APDS : n == 44 ? HEI : API));
        copy.restore(-10, null);
        check(copy.consume() == null && copy.refill(HEI, -1) == 0);
        check(copy.refill(API, Integer.MAX_VALUE) == 250);
        System.out.println("CANNON_AMMO PASS checks=" + checks + " profiles=3 payloads=3 empty=251");
    }
}
