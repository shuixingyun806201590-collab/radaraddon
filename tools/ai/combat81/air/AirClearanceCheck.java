package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Exercise production arithmetic, takeoff queue and save format, without mutating a player's world. */
public final class AirClearanceCheck {
    private static int checks;
    private static void check(boolean ok,String issue){
        if(!ok)throw new AssertionError(issue);
        ++checks;
    }
    private static CampaignUnit plane(long id){
        CampaignUnit u=new CampaignUnit(new UUID(13,id),id,1,1,CampaignKind.FIGHTER,new Vec3(2108,75,6435));
        u.air=new AirMission();u.air.flight=42;u.air.role=AirMission.INTERCEPT;
        u.air.runway=new Vec3(0,0,1);u.air.departure=id;
        u.task="INVESTIGATE";return u;
    }

    public static void main(String[] args){
        CampaignUnit a=plane(164),b=plane(165);
        check(!CampaignFlightClearance.active(a),"taxi");
        check(AirRoute.blocksStart(b,a)&&!AirRoute.blocksStart(a,b),"delayed lead");
        b.air.departure=a.air.departure;
        check(AirRoute.blocksStart(b,a)&&!AirRoute.blocksStart(a,b),"same clock tie");
        a.representation="MATERIALIZING";check(AirRoute.blocksStart(b,a),"spawn pending");
        a.shipId=164;a.representation="LIVE";a.air.airborneAt=101;
        check(AirRoute.blocksStart(b,a),"occupied");
        a.pos=a.pos.add(0,0,50);
        check(!AirRoute.blocksStart(b,a),"departed");
        a.pos=new Vec3(200,221,300);
        a.flightClearance=new CampaignFlightClearance(a.generation);
        CampaignUnit restored=CampaignUnit.load(a.save());
        check(restored.flightClearance==null&&restored.shipId==a.shipId&&restored.air.flight==42
                &&restored.id.equals(a.id)&&CampaignFlightClearance.active(restored),"live reload");
        restored.task="RETURN";check(CampaignFlightClearance.active(restored),"return protected");
        restored.air.landingTick=1;check(!CampaignFlightClearance.active(restored),"final approach");
        restored.air.landingTick=0;restored.pausedHeld=true;check(!CampaignFlightClearance.active(restored),"paused");
        restored.pausedHeld=false;restored.hp=0;check(!CampaignFlightClearance.active(restored),"wreck");

        for(int height:new int[]{221,223,225}){
            Vec3 p=new Vec3(200,height,300),goal=p.add(3000,-100,0);
            Vec3 up=CampaignFlightClearance.protectedGoal(p,goal,356);
            check(up.subtract(p).normalize().y>.50,"distant waypoint");
            check(CampaignFlightClearance.protectedGoal(p,goal,Double.NEGATIVE_INFINITY)==goal,"empty");
            check(CampaignFlightClearance.protectedGoal(p,goal,180).y==180,"descent");
            for(int top:new int[]{256,320,512}){
                double h=CampaignFlightClearance.recoveryHeight(height,top,20);
                check(h>=top+52&&h>=height+64,"build ceiling");
            }
            var c=new CampaignFlightClearance(4);
            for(int t=0;t<80;t+=4)check(!c.stalled(t,p.add(t%3,1,2),true),"premature");
            check(c.stalled(80,p,true),"stuck");
            check(!c.stalled(84,p,true),"retry flood");
            check(!c.stalled(120,p,true),"missing checks");
            for(int t=124;t<320;t+=4)check(!c.stalled(t,p.add(t,0,0),true),"passing");
            for(int t=320;t<480;t+=4)check(!c.stalled(t,p,false),"hover far above terrain");
        }
        for(int gap=-200;gap<=200;gap++){
            double[] cmd={.8,-.3,.6,150};
            CampaignFlightClearance.raise(cmd,gap);
            check(cmd[3]==150&&cmd[1]>=-.3&&Math.abs(cmd[0]/cmd[2]-4d/3)<1e-8,"heading/speed");
            if(gap>0)check(cmd[1]>0&&Math.abs(new Vec3(cmd[0],cmd[1],cmd[2]).length()-1)<1e-8,"normalized climb");
        }
        check(CampaignFlightClearance.lift(230,-100,255)==6,"bounded emergency");
        check(CampaignFlightClearance.lift(230,42,255)==0,"no extra boost");
        check(CampaignFlightClearance.lift(380,-10,255)==0,"clear");
        System.out.println("AirClearanceCheck passed: "+checks);
    }
}
