package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.*;
import com.yourname.radaraddon.ai.tac.*;

/** Production TAC planner + shared actuator, with ideal point-mass command following, not native physics. */
public final class TacHighSpeedHarness {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        check(FighterCombatEnvelope.tacticalCruise(48) == 260, "legacy TAC blueprint now cruises at 260");
        check(FighterCombatEnvelope.tacticalCruise(300) == 300, "existing fast cruise retained");
        for (int v = 0; v <= 550; v++) {
            check(Math.abs(FighterCombatEnvelope.turnRateRadians(v)
                    - Math.toRadians(AcmEnergy.fighter().maxTurnRateDeg(v)) * 20) < 1e-10,
                    "planner turn radius agrees with actuator envelope");
        }
        for (double targetSpeed : new double[]{200,300,400,1000}) {
            chase(targetSpeed,false);
            if (targetSpeed < 1000) chase(targetSpeed,true);
        }
        System.out.println("PASS TAC highspeed checks="+checks);
    }
    private static void chase(double targetSpeed, boolean crossing) {
        TacMemory memory = new TacMemory();
        FighterLegacyEnvelope actuator = new FighterLegacyEnvelope();
        TacV pos = new TacV(0,1000,0), nose = new TacV(1,0,0), target = new TacV(6000,1000,0);
        TacV targetVel = crossing ? new TacV(0,0,targetSpeed) : new TacV(targetSpeed,0,0);
        double speed=200, minRange=6000; int tick=0;
        for (; tick<4800 && minRange>1300; tick++) {
            TacPicture p = new TacPicture();
            p.t=tick/20.0; p.pos=pos; p.nose=nose; p.vel=nose.scale(speed); p.cruise=260;
            p.agl=pos.y; p.aglAhead=pos.y; p.hasTarget=true; p.tpos=target; p.tvel=targetVel; p.gun=false;
            TacCommand requested = TacPlanner.plan(p,memory);
            AcmCommand applied = actuator.command(tick,new AcmVec(nose.x,nose.y,nose.z),
                    new AcmVec(requested.dir.x,requested.dir.y,requested.dir.z),speed,requested.speed);
            double next = applied.speed*20;
            TacV nextNose = new TacV(applied.dx,applied.dy,applied.dz);
            check(applied.finite() && requested.speed<=440 && next<=550, "finite output bounded by flight envelope");
            check(nose.angle(nextNose)<=FighterCombatEnvelope.turnRateRadians(speed)/20+1e-6,
                    "actual requested turn respects energy model");
            check(next-speed<2.3, "no instant speed jump");
            pos=pos.add(nextNose.scale(next/20));target=target.add(targetVel.scale(1.0/20));
            nose=nextNose;speed=next;minRange=Math.min(minRange,pos.sub(target).len());
        }
        check(targetSpeed>=1000 ? pos.sub(target).len()>6000 : minRange<=1300,
                "TAC pursuit target="+targetSpeed+" crossing="+crossing+" minRange="+minRange);
        System.out.printf(java.util.Locale.ROOT,"TAC target=%.0f crossing=%s seconds=%.1f range=%.1f speed=%.1f%n",
                targetSpeed,crossing,tick/20.0,minRange,speed);
    }
}
