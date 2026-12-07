package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.*;
import com.yourname.radaraddon.campaign.AceFlightEnvelope;

/** Production ace pursuit and actuator; ideal point-mass, not TAOV or weapon performance. */
public final class AceHighSpeedHarness {
    private static int checks;
    private static void check(boolean ok, String name) { checks++; if (!ok) throw new AssertionError(name); }
    public static void main(String[] args) {
        for (int speed = 0; speed <= 1100; speed++)
            check(AceFlightEnvelope.figureAllowed(speed,45,130) == (speed>=45 && speed<=130),
                    "scripted figure admission must never clamp a high-speed entry");
        check(!AceFlightEnvelope.figureAllowed(Double.NaN,45,130), "nonfinite figure rejected");
        for (double targetSpeed : new double[]{200,300,400,1000}) {
            chase(targetSpeed,false);
            if (targetSpeed<1000) chase(targetSpeed,true);
        }
        for (double measured : new double[]{0,60,130,200,300,440}) {
            AceFlightEnvelope envelope = new AceFlightEnvelope();
            AcmCommand c = envelope.command(1,new AcmVec(0,100,0),AcmVec.NORTH,measured,
                    new AcmVec(0,60,20),new AcmVec(0,0,400),-4,true,true);
            check(c.finite() && c.dy>0, "break-away demands climb near ground");
            check(Math.abs(c.speed*20-measured)<3, "break-away never resets speed to an old constant");
            check(AcmVec.angleDeg(AcmVec.NORTH,new AcmVec(c.dx,c.dy,c.dz))
                    <=AcmEnergy.fighter().maxTurnRateDeg(measured)+1e-6,"break turn bounded");
        }
        System.out.println("PASS ACE highspeed checks="+checks);
    }
    private static void chase(double targetSpeed, boolean crossing) {
        AceFlightEnvelope envelope = new AceFlightEnvelope();
        AcmVec pos=new AcmVec(0,1000,0),nose=new AcmVec(1,0,0),target=new AcmVec(6000,1000,0);
        AcmVec velocity=crossing?new AcmVec(0,0,targetSpeed):new AcmVec(targetSpeed,0,0);
        double speed=200,minRange=6000; int tick=0;
        for (;tick<4800 && minRange>500;tick++) {
            AcmCommand applied=envelope.command(tick,pos,nose,speed,target,velocity,
                    pos.distance(target)-24,false,false);
            AcmVec next=new AcmVec(applied.dx,applied.dy,applied.dz);
            double nextSpeed=applied.speed*20;
            check(applied.finite() && nextSpeed<=440.00001,"level speed bounded; no target-speed copying");
            check(Math.abs(nextSpeed-speed)<2.3,"no instantaneous acceleration or braking");
            check(AcmVec.angleDeg(nose,next)<=AcmEnergy.fighter().maxTurnRateDeg(speed)+1e-6,"turn envelope respected");
            pos=pos.add(next.scale(nextSpeed/20));target=target.add(velocity.scale(1.0/20));
            speed=nextSpeed;nose=next;minRange=Math.min(minRange,pos.distance(target));
        }
        check(targetSpeed>=1000?pos.distance(target)>6000:minRange<=500,
                "pursuit target="+targetSpeed+" crossing="+crossing+" minRange="+minRange);
        System.out.printf(java.util.Locale.ROOT,"ACE target=%.0f crossing=%s seconds=%.1f range=%.1f speed=%.1f%n",
                targetSpeed,crossing,tick/20.0,minRange,speed);
    }
}
