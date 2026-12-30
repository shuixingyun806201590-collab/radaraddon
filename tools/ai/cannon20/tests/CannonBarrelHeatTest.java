package com.yourname.radaraddon.cannon;

import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;

public final class CannonBarrelHeatTest {
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("barrel heat " + checks);
        ++checks;
    }

    private static void near(float a, float b) { check(Math.abs(a-b)<1e-5f); }

    private static void thermal(AircraftCannonProfile p) {
        CannonCycle server = new CannonCycle(p);
        CannonBarrelHeat view = new CannonBarrelHeat(p);
        float prior = 0;
        for (int t=0; t<360; ++t) {
            boolean powered = t<20 || t>=27 && t<220;
            int n = server.advance(powered,1000);
            if (n>0) server.fired(n);
            if (n>0 || powered && server.spin()>0) view.fire(t,n);
            if (t==20 || t==220 || server.cooling()==p.cooldown-1)
                view.snapshot(t,t,server.heat(),server.cooling(),0);
            check(view.heat(t)==server.heat() && view.cooling(t)==server.cooling());
            near(view.normalized(t,0),prior);
            for (int i=1; i<=8; ++i) {
                float value = view.normalized(t,i/8f);
                check(value>=0 && value<=1 && Float.isFinite(value));
                check(Math.abs(value-prior)<.004f);
                prior=value;
            }
            check(Math.abs(prior*p.threshold-server.heat())<1.001f);
        }
        near(prior,0);
        // A late-tracking observer may not render this cannon for the entire cooldown.
        view = new CannonBarrelHeat(p);
        view.snapshot(Long.MIN_VALUE,60,p.threshold,p.cooldown,0);
        view.bind(500);
        view.snapshot(510,59,0,0,0);
        near(view.normalized(500+p.cooldown/2,1),.5f);
        near(view.normalized(500+p.cooldown,1),0);
    }

    private static void cosmetic(AircraftCannonProfile p) {
        CannonBarrelHeat view = new CannonBarrelHeat(p);
        CannonCycle server = new CannonCycle(p);
        float prev = 0;
        for (int t=0; t<140; ++t) {
            int n=server.advance(true,1000);
            server.fired(n);
            if (n>0) view.fire(t,n);
            near(prev,view.normalized(t,0));
            for (int i=1;i<=5;i++) {
                float v=view.normalized(t,i/5f);
                check(v>=prev-1e-6f && v<=1 && v-prev<=.011f);
                prev=v;
            }
            check(view.heat(t)==0 && view.cooling(t)==0 && server.heat()==0 && server.cooling()==0);
        }
        near(prev,1);
        view.release(140);
        var late = new CannonBarrelHeat(p);
        late.snapshot(140,50,view.amount(140),0,view.hold(140));
        for (int t=140; t<280; ++t) {
            near(view.normalized(t,1),late.normalized(t,1));
            check(view.normalized(t,1)<=prev);
            prev=view.normalized(t,1);
        }
        near(prev,0);
        near(view.normalized(10000,Float.NaN),0);
    }

    public static void main(String[] args) {
        for (var gun:AircraftCannonProfile.values()) {
            if (gun.thermal()) thermal(gun);
            else cosmetic(gun);
        }
        System.out.println("CannonBarrelHeatTest PASS " + checks + " checks on " +
                AircraftCannonProfile.values().length + " profiles, live fire, spin, cooldown, late snapshots and interpolation");
    }
}
