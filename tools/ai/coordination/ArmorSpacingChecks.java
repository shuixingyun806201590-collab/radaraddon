package com.yourname.radaraddon.campaign;

/** Standalone, no game or mod classes required. */
public final class ArmorSpacingChecks {
    private static int count;
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        count++;
    }

    public static void main(String[] args) {
        check(ArmorSpacing.gap(false) == 50 && ArmorSpacing.gap(true) == 5, "clearance");
        check(ArmorSpacing.maneuverRoom(53,false)==0,"turn reserve on plain");
        check(ArmorSpacing.maneuverRoom(6.5,true)==0,"turn reserve in town");
        double room=ArmorSpacing.maneuverRoom(51.42,false); // Before the observed pivot to 49.83.
        check(ArmorSpacing.mustBrake(room,1.5,.5,false),"brake before sweep");
        check(ArmorSpacing.forward(room,true,false)<0 && !ArmorSpacing.mustBrake(room,1.5,0,true),
                "at rest head back outward instead of parking");
        check(!ArmorSpacing.covered(0), "plain");
        for (int i = 0; i < 8; i++) {
            int a = 1 << i;
            check(!ArmorSpacing.covered(a), "pillar");
            check(!ArmorSpacing.covered(a | 1 << ((i + 1) & 7)), "one wall");
            check(ArmorSpacing.covered(a | 1 << ((i + 2) & 7)), "corner");
            check(ArmorSpacing.covered(a | 1 << ((i + 4) & 7)), "street");
            check(ArmorSpacing.covered(a | 1 << ((i + 3) & 7) | 1 << ((i + 6) & 7)), "dense");
        }
        check(ArmorSpacing.extent(1, 0, -3, 6, -4, 4) == 6, "offset origin");
        check(ArmorSpacing.extent(-1, 0, -3, 6, -4, 4) == 3, "rear");
        check(Math.abs(ArmorSpacing.extent(.6, .8, -3, 7, -5, 6) - 9) < 1e-8, "oblique");
        check(ArmorSpacing.brake(5, 4, 7.79) > ArmorSpacing.brake(5, 0, 7.79), "closing opponent");
        check(ArmorSpacing.brake(5, 0, 2) > ArmorSpacing.brake(5, 0, 7.79), "weak brakes");
        check(ArmorSpacing.hold(4, 1.5, true) && !ArmorSpacing.hold(4, 1.5, false), "hysteresis");
        check(!ArmorSpacing.hold(8, 1.5, true), "resume");
        check(ArmorSpacing.step(42) == 36 && ArmorSpacing.step(-8) == 0, "bounded steps");
        for (boolean urban : new boolean[]{true, false}) {
            for (double hulls : new double[]{8, 28, 52}) {
                double minimum = ArmorSpacing.gap(urban) + hulls;
                for (double initialSpeed : new double[]{1, 3, 5, 10, 14}) {
                    // Two equal vehicles. Delay both brakes by 3 ticks after the decision.
                    double distance = 300, speed = initialSpeed;
                    int stop = -1;
                    for (int t = 0; t < 4000 && speed > 0; ++t) {
                        double remaining = distance - minimum;
                        if (stop < 0 && ArmorSpacing.hold(remaining, ArmorSpacing.brake(speed, speed, 7.79), false))
                            stop = t + 3;
                        if (stop >= 0 && t >= stop) speed = Math.max(0, speed - 5.0 / 20);
                        distance -= 2 * speed / 20;
                    }
                    check(speed == 0 && stop > 0, "approached and stopped");
                    check(distance >= minimum, "did not cross edge clearance");
                }
            }
        }
        for (boolean urban : new boolean[]{false,true}) {
            for (int available=-20;available<=180;available++) {
                check(!ArmorSpacing.mustBrake(available,1.5,0,true),"resume lateral from rest");
                check(!ArmorSpacing.mustBrake(available,1.5,-1,true),"leaving gap");
                boolean cut=ArmorSpacing.cut(available,1.5,urban,false);
                double f=ArmorSpacing.forward(available,cut,urban);
                if(available<0)check(cut && f<0,"recover invaded gap");
                if(available>0)check(f<=available,"never plan through clearance");
                double left=ArmorSpacing.lateral(-1,-1,cut,urban,0);
                double right=ArmorSpacing.lateral(1,1,cut,urban,0);
                check(left<0 && left==-right,"split without crossing");
                if(cut)check(Math.abs(left)>=10,"brisk sidestep");
                else check(f>0,"advance");
                for (int v=1;v<=14;v++) {
                    double b=ArmorSpacing.brake(v,v,7.79);
                    check(ArmorSpacing.mustBrake(available,b,v,false)==ArmorSpacing.hold(available,b,false),
                            "preserve braking for closing hull");
                }
            }
        }
        for (int sign : new int[]{-1,1}) {
            check(ArmorSpacing.returnLeg(16*sign,1,sign,false)==-sign,"open return leg");
            check(ArmorSpacing.returnLeg(8*sign,1,sign,false)==sign,"finish current pass");
            check(ArmorSpacing.returnLeg(8*sign,1,sign,true)==-sign,"short urban pass");
            check(ArmorSpacing.returnLeg(16*sign,-1,sign,false)==sign,"reversed bearing");
        }
        System.out.println("ArmorSpacingChecks " + count + " passed");
    }
}
