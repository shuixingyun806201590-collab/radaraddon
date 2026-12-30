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
        boolean acceptsVt = p == SINGLE_40 || p == SINGLE_57 || p == SINGLE_75;
        ok(p.accepts(VT) == acceptsVt);
        for (CannonAmmo a : CannonAmmo.values()) {
            if (a == VT && !acceptsVt) {
                ok(b.refill(VT,250)==0 && b.rounds()==0 && b.next()==null);
                ok(b.refill(API,3)==3);
                byte[] saved=b.snapshot();
                ok(b.refill(VT,250)==0 && b.rounds()==3 && Arrays.equals(saved,b.snapshot()));
                b.restore(0,null);
                continue;
            }
            ok(p.accepts(a));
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
        for(int i=0;i<5;i++) b.refill(APDS,250);
        ok(b.rounds()==p.capacity);
        int spent=Math.min(37,p.capacity-1);
        for(int i=0;i<spent;i++) ok(b.consume()==APDS);
        ok(b.refill(APHE,250)==spent);
        ok(b.refill(API,1)==0);
        b.restore(b.rounds(),b.snapshot());
        for(int i=0;i<p.capacity;i++) ok(b.consume()==(i<p.capacity-spent ? APDS : APHE));
        b.restore(-2,null);
        ok(b.rounds()==0);
        b.restore(1999,null);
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
        if(!p.thermal()) return;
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

    static void heavySingle(AircraftCannonProfile p, int capacity, int halfLength, int range, int rpm,
                            double speed, double cold, double hot, int damageBase, int... intervals) {
        ok(p.capacity == capacity && p.halfLength == halfLength && p.range == range && p.rpm() == rpm);
        ok(p.spinUp == 0 && p.volley == 1 && !p.thermal() && p.large());
        eq(p.spread(0),cold); eq(p.spread(20),hot);
        double[] damage={1,1.25,1.55,1.35}, penetration={.8,1.8,2.6,2};
        double[] radii={3.2,.8,0,1.8}, splash={1,.4,0,1.25};
        for(CannonAmmo a : new CannonAmmo[]{HEI,API,APDS,APHE}) {
            int i=a.code-1;
            eq(p.speed(a),speed*(a==APDS ? 1.25 : 1));
            eq(p.penetration(a),penetration[i]);
            eq(p.direct(a,false),(float)(damageBase*damage[i]));
            eq(p.direct(a,true),(float)(damageBase*damage[i]*penetration[i]));
            eq(p.radius(a),radii[i]);
            eq(p.splash(a,0),damageBase/14.0*splash[i]*10);
            eq(p.splash(a,radii[i]),damageBase/14.0*splash[i]*8);
            ok(p.direct(a,false)>SINGLE_30.direct(a,false));
            System.out.printf(java.util.Locale.ROOT, "%s %s PASS direct=%.2f penetration=%.2f armored=%.2f%n",
                    p.id,a.label,p.direct(a,false),p.penetration(a),p.direct(a,true));
        }
        eq(p.splash(HEI,0),p.splash(HEI,2.2));
        eq(p.splash(APHE,0),p.splash(APHE,1.2));
        ok(p.splash(HEI,3.2)>0 && p.splash(HEI,3.21)==0);
        ok(p.splash(APHE,1.8)>0 && p.splash(APHE,1.81)==0);
        CannonCycle c=new CannonCycle(p);
        int fired=0, next=0;
        for(int i=0;i<1200;i++) {
            int k=c.advance(true,capacity);
            ok(k==(i==next ? 1 : 0));
            if(k!=0) next+=intervals[fired%intervals.length];
            c.fired(k);
            fired+=k;
        }
        ok(fired==rpm && next==1200);
        System.out.println(p.id+" cadence PASS "+fired+" rounds / 1200 ticks, intervals "+Arrays.toString(intervals));
    }

    static void rates() {
        eq(ROTARY_20.speed(HEI),42);
        eq(HMG_127.speed(HEI),38);
        eq(SINGLE_20.speed(HEI),36);
        eq(HEAVY.speed(HEI),36);
        eq(TWIN.speed(HEI),34);
        eq(SINGLE_30.speed(HEI),32);
        eq(BELLY_30.speed(HEI),30);
        heavySingle(SINGLE_40,80,23,36,180,7.2,.35,.85,46,7,7,6);
        heavySingle(SINGLE_57,60,40,44,120,7.8,.20,.50,68,10);
        heavySingle(SINGLE_75,36,37,44,45,8.2,.18,.45,96,27,27,26);
        ok(ROTARY_20.capacity==500 && ROTARY_20.rpm()==2400);
        eq(ROTARY_20.speed(API),42); eq(ROTARY_20.spread(0),.85); eq(ROTARY_20.spread(20),1.65);
        System.out.println("Rotary 20mm PASS 500 rounds, 2400 RPM");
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
        ok(AircraftCannonProfile.values().length==10 && CannonAmmo.values().length==5);
        ok(HMG_127.capacity==400 && HMG_127.rpm()==1200 && HMG_127.range==20 && !HMG_127.accepts(VT));
        eq(HMG_127.direct(HEI,false),9);
        var stream = new CannonCycle(HMG_127);
        for (int tick=0; tick<100; tick++) {
            ok(stream.advance(true,400-tick)==1);
            stream.fired(1);
        }
        ok(stream.advance(false,300)==0);
        ok(VT.code==5 && CannonAmmo.decode(5)==VT);
        for (AircraftCannonProfile p : AircraftCannonProfile.values()) {
            supply(p);
            cycle(p);
            ok(p.penetration(APDS)>p.penetration(APHE) && p.penetration(APHE)>p.penetration(API) && p.penetration(API)>p.penetration(HEI));
            eq(p.radius(APDS),0); eq(p.splash(APDS,0),0); eq(p.speed(APDS),p.speed(HEI)*1.25);
            eq(p.radius(HEI),p==BELLY_30?2.8:p.large()?3.2:2.2); eq(p.radius(APHE),p.large()?1.8:1.2);
            ok(p.splash(APHE,0)>p.splash(HEI,0));
            ok(p.direct(APDS,true)>p.direct(APHE,true) && p.direct(APDS,true)>p.direct(API,true));
        }
        for (CannonAmmo a : new CannonAmmo[]{HEI,API,APDS,APHE}) {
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
        rates();
        convergence();
        System.out.println("CannonAmmoTest PASS  "+checks+" checks, ten profiles, four shared payloads plus VT at 40mm and above");
    }
}
