package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

public final class SecondaryMathChecks {
    static int checks;
    static void check(boolean ok, String why) { checks++; if (!ok) throw new AssertionError(why); }
    static void shot(Vec3d from, Vec3d target, Vec3d tv, Vec3d own) {
        var s=GroundSecondaryBallistics.hmg(from,target,tv,own,8,100);
        check(s!=null,"reachable HMG intercept");
        Vec3d at=GunPodBallistics.position(from,s.direction().scale(8).add(own),s.ticks());
        check(at.distanceTo(target.add(tv.scale(s.ticks())))<1e-6,"same native AP step model meets moving target");
        check(Math.abs(s.direction().length()-1)<1e-10,"normalised bore direction");
        check(s.ticks()>0&&s.ticks()<=100,"native HMG lifetime");
    }
    public static void main(String[] args) {
        shot(Vec3d.ZERO,new Vec3d(0,0,40),Vec3d.ZERO,Vec3d.ZERO);
        shot(new Vec3d(100,60,200),new Vec3d(150,63,450),new Vec3d(.2,0,-.03),new Vec3d(.3,.02,.1));
        shot(new Vec3d(-100,120,-400),new Vec3d(-240,80,-210),new Vec3d(-.3,.03,.1),new Vec3d(-.4,-.05,.2));
        var eight=GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(0,0,300),Vec3d.ZERO,Vec3d.ZERO,8,100);
        var ten=GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(0,0,300),Vec3d.ZERO,Vec3d.ZERO,10,100);
        check(eight.ticks()>ten.ticks()+5,"HMG must use 8 blocks/tick, not gun pod speed");
        check(GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(0,0,1000),Vec3d.ZERO,Vec3d.ZERO,8,100)==null,"outside native life");
        check(GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(0,0,100),new Vec3d(0,0,20),Vec3d.ZERO,8,100)==null,"escaping contact");
        check(GroundSecondaryBallistics.hmg(null,Vec3d.ZERO,Vec3d.ZERO,Vec3d.ZERO,8,100)==null,"null rejected");
        check(GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(Double.NaN,0,1),Vec3d.ZERO,Vec3d.ZERO,8,100)==null,"NaN rejected");
        check(GroundSecondaryBallistics.hmg(Vec3d.ZERO,new Vec3d(0,0,1),Vec3d.ZERO,Vec3d.ZERO,0,100)==null,"invalid speed");
        Vec3d p=new Vec3d(10,50,30),v=new Vec3d(3,2,7),start=p;
        for(int i=1;i<=70;i++) {
            var step=GunPodBallistics.step(p,v);p=step[0];v=step[1];
            check(p.distanceTo(GunPodBallistics.position(start,new Vec3d(3,2,7),i))<1e-8,"closed form equals native discrete integration tick "+i);
        }
        var mg=GroundSecondaryBallistics.rcws(Vec3d.ZERO,new Vec3d(0,0,70),new Vec3d(8,0,0));
        check(mg!=null,"native 80m MG intercept");
        check(mg.direction().scale(RcwsBallistics.MG.speedPerTick()*mg.ticks()).distanceTo(new Vec3d(8,0,0).scale(mg.ticks()/20).add(new Vec3d(0,0,70)))<1e-6,"native MG uses m/s contact velocity");
        check(GroundSecondaryBallistics.rcws(Vec3d.ZERO,new Vec3d(0,0,81),Vec3d.ZERO)==null,"native 80m limit retained");
        GroundTrack t=new GroundTrack();t.used=true;t.id=8;t.kind=GroundTrack.FOOT;t.losState=GroundTrack.LOS_CLEAR;t.losTick=t.lastSeen=t.seenTick=100;
        check(GroundSecondaryRules.target(t,8,true,100,8,40),"current own visual contact");
        check(GroundSecondaryRules.target(t,8,true,104,8,40),"held sight between existing 5Hz sensing ticks");
        check(!GroundSecondaryRules.target(t,9,true,100,8,40),"wrong tactical target");
        check(!GroundSecondaryRules.target(t,8,false,100,8,40),"planner did not authorize");
        t.shared=true;check(!GroundSecondaryRules.target(t,8,true,100,8,40),"shared only cannot fire");t.shared=false;
        t.heard=true;check(!GroundSecondaryRules.target(t,8,true,100,8,40),"heard only cannot fire");t.heard=false;
        t.kind=GroundTrack.VEHICLE;check(!GroundSecondaryRules.target(t,8,true,100,8,40),"MG contact type");t.kind=GroundTrack.FOOT;
        check(!GroundSecondaryRules.target(t,8,true,109,8,40),"stale sight");
        check(!GroundSecondaryRules.target(t,8,true,99,8,40),"future sight rejected after time rollback");
        t.seenTick=Long.MIN_VALUE;check(!GroundSecondaryRules.target(t,8,true,100,8,40),"unseen sentinel");t.seenTick=100;
        t.vx=Double.POSITIVE_INFINITY;check(!GroundSecondaryRules.target(t,8,true,100,8,40),"nonfinite contact velocity");
        check(GroundSecondaryRules.cooled(0,Long.MIN_VALUE,3),"first round sentinel must not overflow");
        check(!GroundSecondaryRules.cooled(102,100,3),"native three tick interval");
        check(GroundSecondaryRules.cooled(103,100,3),"interval reached");
        check(!GroundSecondaryRules.cooled(99,100,3),"time rollback cannot burst");
        check(!GroundSecondaryRules.fresh(Long.MAX_VALUE,-1,100),"overflow cannot make old sight fresh");
        System.out.println("PASS secondary math: "+checks+" assertions; full unchanged production sources");
    }
}
