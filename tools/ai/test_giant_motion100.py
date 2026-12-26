"""Close the navigation/driver/track loop on a 26x18 giant test chassis.
Uses production wheel solver and the repository rigid body, not a live VS server.
"""
import re
import tempfile
from pathlib import Path
from subprocess import run
import test_track_giant_sim as rig

TEST="""
package com.yourname.radaraddon.vehicle.wheel;
import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.ai.ground.nav.*;

public class Motion100 {
    static void test(String name, GiantSimProbe.Terrain t, double dx){
        test(name,t,dx,60);
    }
    static void test(String name, GiantSimProbe.Terrain t, double dx, double forward){
        var car=new GiantSimProbe(false,t);
        car.useDriver=true;
        for(int i=0;i<120;i++)car.tick();
        GroundTerrain terrain=new GroundTerrain(){
            public int version(int x,int z){return 0;}
            public int cellClass(int x,int z){return GroundCell.OPEN;}
            public double height(int x,int z){return t.h(x+.5,z+.5);}
            public double waterDepth(int x,int z){return 0;}
        };
        GroundNavMap map=new GroundNavMap(terrain,new GroundNavRules(GroundModel.N1000));
        var pilot=new GroundNavPilot(0,GroundModel.N1000,map,new GroundReservations(1));
        var driver=new GroundDriver(GroundModel.N1000);
        var state=new GroundNavState();
        var budget=new GroundNavBudget();
        var none=new GroundContact[0];
        GroundDriveOutput previous=null;
        double x=car.pos.x+dx,z=car.pos.z-forward;
        pilot.goTo(x,z);
        int turns=0,straight=0,tick=0,escape=0;
        double end=60;
        int timeout=forward==60?600:900;
        for(;tick<timeout;tick++){
            var own=GroundState.of(car.state(),new WheelVec(0,0,-1));
            GroundNavBridge.toNav(own,previous,state);
            budget.beginTick();
            var plan=pilot.tick(state,none,0,budget);
            GroundNavBridge.cap(plan,5);
            var input=GroundNavBridge.toDrive(plan,state,pilot.arrived());
            var out=driver.step(own,input,0,.05);
            if(out.status()==GroundDriver.PIVOT)turns++;
            if(out.status()==GroundDriver.ESCAPE)escape++;
            if("giant-through".equals(plan.why))straight++;
            car.leftRequest=out.left();car.rightRequest=out.right();car.brake=out.brake();
            previous=out;
            for(int k=0;k<3;k++)car.tick();
            end=Math.hypot(car.pos.x-x,car.pos.z-z);
            if(pilot.arrived() && end<3 && Math.abs(car.speed())<.2)break;
        }
        System.out.printf(java.util.Locale.ROOT,"%s time %.2f s pivot %d straight %d escape %d remain %.2f m %s%n",
                name,tick*.05,turns,straight,escape,end,pilot.lastEvent);
        if(tick>=timeout || turns>(forward==60?0:350) || escape>0 || straight==0 || end>=3)throw new AssertionError(name);
    }
    public static void main(String[] args){
        test("flat",(x,z)->63,0);
        test("ledge",(x,z)->z<-12?65:63,0);
        test("dip",(x,z)->z<-12 && z>=-18?61:63,0);
        test("descent",(x,z)->63-Math.min(6,Math.max(0,Math.floor((-z-8)/2))),0);
        test("offset",(x,z)->63,10);
        test("oblique",(x,z)->z<-12?65:63,30);
        test("oblique45",(x,z)->z<-12?65:63,60);
        test("flat90",(x,z)->63,70,0);
        test("flat99",(x,z)->63,80,-12);
    }
}
"""
if __name__=="__main__":
    with tempfile.TemporaryDirectory() as tmp:
        g=rig.SRC.parents[1]/"ai/ground"
        files=[rig.SRC/(f+".java") for f in rig.PURE]
        files+=[g/(f+".java") for f in ["GroundModel","GroundState","GroundNavBridge","GroundDriver","GroundDriveIntent","GroundDriveOutput"]]
        files+=list((g/"nav").glob("*.java"))
        geom=(rig.SRC/"GiantGeom.java").read_text(encoding="utf8")
        thick=re.search(r"static final double T = ([0-9.]+)",geom).group(1)
        chassis=rig.SOURCE.replace("ROADS = 5, GAP = 4","ROADS = 10, GAP = 10")
        assert chassis!=rig.SOURCE
        for name,src in [("GiantGeom","package com.yourname.radaraddon.vehicle.wheel;final class GiantGeom {static final double T="+thick+";}"),("GiantSimProbe",chassis),("Motion100",TEST)]:
            file=Path(tmp)/(name+".java")
            file.write_text(src,encoding="utf8")
            files.append(file)
        run(["javac","-J-Xmx110m","-J-XX:+UseSerialGC","-J-XX:ActiveProcessorCount=2","-J-XX:TieredStopAtLevel=1","-proc:none","-encoding","UTF-8","-d",tmp,*files],check=True)
        run(["java","-Xmx72m","-XX:+UseSerialGC","-XX:ActiveProcessorCount=2","-cp",tmp,"com.yourname.radaraddon.vehicle.wheel.Motion100"],check=True)
