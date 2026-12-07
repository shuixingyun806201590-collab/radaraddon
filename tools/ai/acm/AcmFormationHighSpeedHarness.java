package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.*;

/** Real station controller + energy model; point-mass command following, not native physics or FPS. */
public final class AcmFormationHighSpeedHarness {
    private static int checks;
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static final AcmVec NORTH=new AcmVec(0,0,1);
    private static AcmSteer station(AcmVec own,AcmVec point,double speed){
        return AcmFlight.station(own,NORTH,point,NORTH.scale(speed),speed,AcmEnergy.fighter(),"formation-test");
    }
    public static void main(String[] args){
        for(double speed:new double[]{400,200,260,300,301,360}){
            AcmVec point=new AcmVec(320,1000,0);
            AcmSteer arrived=station(point,point,speed);
            check(Math.abs(arrived.throttle-speed)<1e-9,"stationed wingman must match leader at "+speed+" m/s; got "+arrived.throttle);
            check(AcmVec.angleDeg(NORTH,arrived.dir)<1e-6,"stationed heading remains parallel");
            AcmSteer behind=station(point.addScaled(NORTH,-50),point,speed);
            check(behind.throttle>speed&&behind.throttle<=speed+8,"small lag uses bounded closure, not false full throttle");
            AcmSteer ahead=station(point.addScaled(NORTH,50),point,speed);
            check(ahead.throttle<speed,"slightly ahead must slow");
            AcmSteer farAhead=station(point.addScaled(NORTH,2000),point,speed);
            check(farAhead.throttle<speed,"far ahead must not accelerate away");
            AcmSteer farBehind=station(point.addScaled(NORTH,-2000),point,speed);
            check(farBehind.throttle==AcmEnergy.fighter().vMax,"far behind may use full catch-up thrust");
            follow(speed,0,30);
            follow(speed,-1000,150);
        }
        // Four pairs at their assigned spread stations must not acquire an artificial speed error.
        for(int ordinal=0;ordinal<8;ordinal++){
            AcmVec leader=new AcmVec(0,1000+AcmFlight.altitudeOffset(ordinal,true),0);
            AcmVec point=AcmFlight.spreadPoint(leader,NORTH,AcmFlight.splitSide(ordinal+1,ordinal/2*2+1,false));
            AcmSteer cmd=station(point,point,400);
            check(cmd.throttle==400,"eight-aircraft station slot "+ordinal+" holds leader speed");
        }
        System.out.println("PASS formation highspeed checks="+checks+" scope=station-controller-and-point-mass-only");
    }
    private static void follow(double leaderSpeed,double initialAlong,int seconds){
        AcmVec point=new AcmVec(0,1000,0),own=point.addScaled(NORTH,initialAlong);
        AcmEnergy energy=AcmEnergy.fighter();AcmEnergyState state=new AcmEnergyState(leaderSpeed);
        double maxError=0;
        for(int tick=0;tick<seconds*20;tick++){
            AcmSteer command=station(own,point,leaderSpeed);
            check(AcmVec.angleDeg(NORTH,command.dir)<1e-6,"straight tail catch-up should not reverse");
            double previous=state.speed;energy.step(state,0,0,1,command.throttle);
            check(state.speed-previous<=FighterCombatEnvelope.ACCELERATION/20+1e-6,"bounded closure acceleration");
            own=own.addScaled(NORTH,state.speed/20);point=point.addScaled(NORTH,leaderSpeed/20);
            maxError=Math.max(maxError,own.distance(point));
        }
        double error=own.distance(point);
        check(initialAlong==0?maxError<1e-6:error<100,"station convergence leader="+leaderSpeed+" initial="+initialAlong+" final="+error+" max="+maxError);
        System.out.printf(java.util.Locale.ROOT,"FORMATION leader=%.0f initialAlong=%.0f after=%ds error=%.3f maxError=%.3f%n",leaderSpeed,initialAlong,seconds,error,maxError);
    }
}
