package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

public final class CannonAmmoTest {
    private static int checks;
    private static void ok(boolean pass) {
        if (!pass) throw new AssertionError("Failed check " + (checks+1));
        checks++;
    }
    private static void eq(double actual, double expected) {
        if (Math.abs(actual-expected)>1e-5 || !Double.isFinite(actual))
            throw new AssertionError(actual + " != " + expected);
        checks++;
    }
    static void supply(AircraftCannonProfile p) {
        CannonMagazine b = new CannonMagazine(p);
        ok(b.rounds() == p.capacity && b.refill(APHE,250) == 0);
        for (int i=0; i<p.capacity; ++i) ok(b.consume() == (i%2==0 ? HEI : API));
        ok(b.consume() == null && b.next()==null && b.rounds()==0);
        for (CannonAmmo a : CannonAmmo.values()) {
            int count = Math.min(250,p.capacity);
            ok(b.refill(a,255)==count && b.next()==a);
            CannonCycle c = new CannonCycle(p);
            for (int t=0;t<p.spinUp;t++) ok(c.advance(true,b.rounds())==0);
            int n = c.advance(true,b.rounds());
            ok(n==p.volley);
            c.fired(n);
            for (int i=0;i<n;i++) ok(b.consume()==a);
            ok(b.refill(APHE,n)==n);
            CannonMagazine copy = new CannonMagazine(p);
            copy.restore(b.rounds(),b.snapshot());
            ok(Arrays.equals(copy.snapshot(),b.snapshot()));
            for (int i=0;i<count;i++) ok(copy.consume()==(i<count-n ? a : APHE));
            b.restore(0,null);
        }
        for(int i=0;i<4;i++) b.refill(APDS,250);
        ok(b.rounds()==p.capacity);
        for(int i=0;i<37;i++) ok(b.consume()==APDS);
        ok(b.refill(APHE,250)==37);
        ok(b.refill(API,1)==0);
        b.restore(b.rounds(),b.snapshot());
        for(int i=0;i<p.capacity;i++) ok(b.consume()==(i<p.capacity-37 ? APDS : APHE));
        b.restore(-2,null);
        ok(b.rounds()==0);
        b.restore(999,null);
        ok(b.rounds()==p.capacity);
    }

    static void cycle(AircraftCannonProfile p) {
        CannonCycle c = new CannonCycle(p);
        for(int t=0;t<p.spinUp;t++) ok(c.advance(true,1000)==0 && c.spin()==t+1);
        ok(c.advance(false,1000)==0 && c.spin()==0);
        for(int t=0;t<20;t++) {
            int n = c.advance(true,1000);
            ok(n==(t>=p.spinUp && (t-p.spinUp)%p.interval==0 ? p.volley : 0));
            c.fired(n);
        }
        ok(c.advance(true,0)==0 && c.burst()==0);
        ok(p.spread(20)>p.spread(0) && p.spread(22)==p.spread(20));
        if (p.spinUp > 0) {
            int duration = p == HEAVY ? 22 : 5;
            float last = Float.POSITIVE_INFINITY;
            for (int t=1;t<=duration;t++) {
                float velocity=CannonCycle.coastDegrees(p,t)-CannonCycle.coastDegrees(p,t-1);
                ok(velocity>0 && velocity<last);
                last=velocity;
            }
            eq(CannonCycle.coastDegrees(p,duration),CannonCycle.coastDegrees(p,duration+1));
        }
        if(!p.rapid()) return;
        c.restore(0,0);
        int shots=0;
        for(int t=0;t<p.spinUp+p.threshold/p.volley;t++) {
            int n=c.advance(true,1000);
            shots+=n;
            c.fired(n);
        }
        ok(c.cooling()==p.cooldown && shots==p.threshold && c.heat()==shots);
        CannonCycle restored = new CannonCycle(p);
        restored.restore(c.heat(),c.cooling());
        for(int i=0;i<p.cooldown;i++) ok(restored.advance(true,1000)==0);
        ok(restored.heat()==0 && restored.cooling()==0);
        for(int t=0;t<p.spinUp;t++) ok(restored.advance(true,1000)==0);
        ok(restored.advance(true,1)==1);
    }

    static void convergence() {
        Vec3 origin=new Vec3(7000020,74,-2000001);
        Vec3 f=new Vec3(0,0,-1), right=new Vec3(1,0,0);
        Vec3 left=origin.add(-4,0,0);
        Vec3 a=CannonConvergence.direction(origin,left,f,right,400);
        Vec3 b=CannonConvergence.direction(origin,origin.add(4,0,0),f,right,400);
        ok(a.x>0 && b.x<0);
        eq(a.x,-b.x);
        eq(Math.toDegrees(Math.atan2(a.x,-a.z)),Math.toDegrees(Math.atan(4./400)));
        ok(CannonConvergence.direction(origin,origin,f,right,400).equals(f));
        ok(CannonConvergence.direction(origin,origin.add(.25,-.25,1),f,right,400).equals(f));
        ok(CannonConvergence.direction(null,left,f,right,400).equals(f));
        ok(CannonConvergence.direction(origin,left,f,right,100).x>CannonConvergence.direction(origin,left,f,right,800).x);
        ok(CannonConvergence.direction(origin,origin.add(0,3,0),f,right,400).y<0);
        ok(CannonConvergence.direction(origin,origin.add(0,-3,0),f,right,400).y>0);
        Vec3 muzzle=origin.add(4.03125,-2,-5.5);
        eq(CannonConvergence.direction(origin,muzzle,f,right,400).distanceTo(origin.add(f.scale(400)).subtract(muzzle).normalize()),0);
        ok(CannonConvergence.meters(20)==100 && CannonConvergence.meters(848)==800 && CannonConvergence.meters(401)==400);
        System.out.printf(java.util.Locale.ROOT,"Convergence PASS   left/right +/-%.5f deg, center 0, 100m > 800m%n", Math.toDegrees(Math.atan2(a.x,-a.z)));
    }

    public static void main(String[] args) {
        for (AircraftCannonProfile p : AircraftCannonProfile.values()) {
            supply(p);
            cycle(p);
            ok(p.penetration(APDS)>p.penetration(APHE) && p.penetration(APHE)>p.penetration(API) && p.penetration(API)>p.penetration(HEI));
            eq(p.radius(APDS),0); eq(p.splash(APDS,0),0); eq(p.speed(APDS),p.speed(HEI)*1.25);
            eq(p.radius(HEI),p.large()?3.2:2.2); eq(p.radius(APHE),p.large()?1.8:1.2);
            ok(p.splash(APHE,0)>p.splash(HEI,0));
            ok(p.direct(APDS,true)>p.direct(APHE,true) && p.direct(APDS,true)>p.direct(API,true));
        }
        for (CannonAmmo a : CannonAmmo.values()) {
            CannonMagazine large = new CannonMagazine(SINGLE_30), small = new CannonMagazine(SINGLE_20);
            large.restore(0,null); small.restore(0,null);
            int left=250-large.refill(a,250);
            ok(left==100 && small.refill(a,left)==left && small.consume()==a && large.consume()==a);
            for(boolean armor : new boolean[]{true,false}) ok(SINGLE_30.direct(a,armor)>SINGLE_20.direct(a,armor));
            eq(SINGLE_20.direct(a,false),14*new double[]{1,1.25,1.55,1.35}[a.code-1]);
            System.out.println(a.label+" shared case PASS   30mm "+ SINGLE_30.direct(a,false)+" > 20mm "+SINGLE_20.direct(a,false));
        }
        ok(AircraftCannonRules.armoredCore("example","reactor_core"));
        ok(AircraftCannonRules.armoredCore("taov_core","ai_manager"));
        ok(AircraftCannonRules.armoredCore("vscontrolcraft","ai_schematic"));
        ok(!AircraftCannonRules.armoredCore("example","ai_manager"));
        convergence();
        System.out.println("CannonAmmoTest PASS  "+checks+" checks, five profiles, four shared payloads");
    }
}
