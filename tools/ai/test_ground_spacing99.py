"""Run the AI vehicle spacing controller against deterministic traffic and a 20 Hz braking loop."""
import subprocess
import test_ground_ai as bench
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
GROUND = ROOT / "ai/ground"
WHEELS = ROOT / "vehicle/wheel"
PROBE = """
package com.yourname.radaraddon.ai.ground;
import java.util.List;
import com.yourname.radaraddon.ai.ground.nav.*;
import com.yourname.radaraddon.vehicle.wheel.*;

public class Traffic99 {
    static final Object DIM = new Object();
    static int checks;
    static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    static GroundPilot vehicle(double x, double z, double yaw, double speed) {
        GroundPilot p = new GroundPilot(++counter);
        sample(p,DIM,1,1,x,0,z,yaw,speed);
        return p;
    }
    static int counter;
    static GroundState sample(GroundPilot p,Object dim,int side,long tick,double x,double y,double z,double yaw,double speed) {
        WheelFrame frame = WheelFrame.fromQuaternion(0,-Math.sin(.5*yaw),0,Math.cos(.5*yaw));
        WheelVec f = new WheelVec(0,0,-1);
        WheelBodyState b = new WheelBodyState(new WheelVec(x,y,z),WheelVec.ZERO,frame,frame.apply(f).mul(speed),WheelVec.ZERO,50000);
        GroundState s = GroundState.of(b,f);
        p.traffic.observe(dim,side,tick,b,s,p.model());
        return s;
    }
    static double gap(GroundPilot a,GroundPilot b,double cmd) { return a.traffic.limit(b.traffic,cmd,0); }
    static void simulate(double speed,boolean opposed) {
        double z = 0, otherZ = -152, minimum = 200;
        GroundPilot a = vehicle(0,z,0,speed), b = vehicle(0,otherZ,Math.PI,opposed?speed:0);
        for (int i=1;i<=1400;i++) {
            GroundState state = sample(a,DIM,1,i,0,0,z,0,speed);
            sample(b,DIM,1,i,0,0,otherZ,Math.PI,opposed?speed:0);
            GroundDriveOutput raw = a.driver.step(state,GroundDriveIntent.heading(0,14),0,.05);
            GroundDriveOutput out = a.traffic.apply(a,List.of(a,b),raw);
            if (out.status()==GroundDriver.ESCAPE || out.status()==GroundDriver.STUCK) throw new AssertionError("false stuck");
            double want = out.brake()>=1 ? 0 : .5*(out.left()+out.right());
            speed += Math.max(-.1,Math.min(.1,want-speed));
            z -= .05*speed;
            if(opposed) otherZ += .05*speed;
            minimum = Math.min(minimum,z-otherZ-8);
        }
        check(minimum>=5 && minimum<6.5 && speed<.01,"spacing "+minimum+" speed "+speed);
        System.out.printf("opposed=%s minimum gap %.3f m%n",opposed,minimum);
    }
    // Production track and wheel physics, including one full game tick of command latency.
    static void liveTracks(boolean opposed) {
        GroundBench.Tank t = new GroundBench.Tank(GroundBench.flat(),0,0,0,0);
        GroundPilot a = vehicle(0,0,0,0), b = vehicle(0,-102,Math.PI,0);
        t.ctl = tank -> {
            GroundState s = tank.gs();
            a.traffic.observe(DIM,1,tank.step,tank.state(),s,a.model());
            sample(b,DIM,1,tank.step,0,s.y(),-102-(opposed?s.z():0),Math.PI,opposed?s.speed():0);
            var out = a.traffic.apply(a,List.of(a,b),a.driver.step(s,GroundDriveIntent.heading(0,12),0,.05));
            return new double[]{out.left(),out.right(),out.brake()};
        };
        double minimum=102;
        for(int i=0;i<1800;i++) {
            t.tick();
            minimum = Math.min(minimum,102+(opposed?2:1)*t.pos.z-8);
        }
        System.out.printf("WheelVehicleSolver opposed=%s min %.3f m end %.3f m/s%n",opposed,minimum,t.gs().speed());
        check(minimum>=5 && minimum<8 && Math.abs(t.gs().speed())<.12,"track solver");
    }
    // Hold a route for 30 s, well beyond both the road watchdog and follower timeout.
    static void queue() {
        GroundTerrain flat = new GroundTerrain(){
            public double height(int x,int z){return 64;}
            public int cellClass(int x,int z){return GroundCell.OPEN;}
            public double waterDepth(int x,int z){return 0;}
            public int version(int x,int z){return 0;}
        };
        GroundPilot a=vehicle(0,0,0,0), b=vehicle(0,-13,0,0);
        var map=new GroundNavMap(flat,new GroundNavRules(a.model()));
        var nav=new GroundNavPilot(1,a.model(),map,new GroundReservations(8));
        var trip=new GroundRoadTrip(0,-80);
        var state=new GroundNavState();
        var budget=new GroundNavBudget();
        budget.nanosPerTick=0;
        var contacts=new GroundContact[0];
        nav.goTo(0,-80);
        for(int t=1;t<=601;t++){
            budget.beginTick();
            var s=sample(a,DIM,1,t,0,0,0,0,0);
            sample(b,DIM,1,t,0,0,t<601?-13:-140,0,0);
            var raw=a.driver.step(s,GroundDriveIntent.heading(0,8),0,.05);
            a.lastOut=a.traffic.apply(a,List.of(a,b),raw);
            a.lastTick=t;
            GroundNavBridge.toNav(s,a.lastOut,state);
            if(t<601 && (!a.waitingForTraffic(t)|| !state.waitingForTraffic || state.driverStuck
                    || GroundNavBridge.driverBusy(a.lastOut))) throw new AssertionError("queue signalled recovery");
            if(trip.update(nav,state,t,false)) throw new AssertionError("false road recovery");
            nav.tick(state,contacts,0,budget);
        }
        check(nav.mode==GroundNavPilot.FOLLOWING && nav.stuckEventsTotal==0,"queue retained navigation");
        check(!state.waitingForTraffic && !a.waitingForTraffic(601) && a.lastOut.left()>0,"queue releases");
        for(int i=0;i<200;i++){
            budget.beginTick();
            nav.tick(state,contacts,0,budget);
        }
        check(nav.stuckEventsTotal>0,"real obstruction still detected after waiting");
    }

    public static void main(String[] args) {
        GroundPilot a=vehicle(0,0,0,0), b=vehicle(0,-13,0,0);
        check(gap(a,b,3)==0,"parked leader");
        check(gap(b,a,3)>3,"leader pulls away");
        check(gap(a,b,-3)>3,"reverse out");
        check(gap(b,a,-3)==0,"rear obstacle");
        check(gap(a,a,3)>3,"self");
        sample(b,DIM,-1,1,0,0,-12,0,0);
        check(gap(a,b,3)>3,"enemy unaffected");
        sample(b,new Object(),1,1,0,0,-12,0,0);
        check(gap(a,b,3)>3,"other dimension");
        sample(b,DIM,1,1,0,10,-12,0,0);
        check(gap(a,b,3)>3,"overpass");
        sample(b,DIM,1,1,0,0,-12,0,0);
        sample(a,DIM,1,2,0,0,0,0,0);
        check(gap(a,b,3)==0,"previous tick still visible");
        sample(a,DIM,1,3,0,0,0,0,0);
        check(gap(a,b,3)>3,"stale pilot");
        a=vehicle(0,0,0,0);
        b=vehicle(0,-27,0,0);
        b.traffic.bounds(-8,-3,-18,7,2,17);
        sample(b,DIM,1,1,0,0,-27,0,0);
        check(gap(a,b,3)==0,"36m hull");
        sample(b,DIM,1,1,0,0,-27,Math.PI/2,0);
        check(gap(a,b,3)>3,"turned 36m hull");
        a=vehicle(0,0,Math.PI/4,5);
        b=vehicle(7.2,7.2,Math.PI/4,5);
        check(gap(a,b,5)>5,"parallel diagonal columns");
        a=vehicle(0,0,0,0);
        b=vehicle(10.2,0,0,0);
        check(a.traffic.limit(b.traffic,0,.6)==0,"corner swing");
        for(double v:new double[]{0,5,10,14}) {
            simulate(v,false);
            simulate(v,true);
        }
        liveTracks(false);
        liveTracks(true);
        queue();
        System.out.println("traffic checks "+checks);
    }
}
"""

if __name__ == "__main__":
    files = [GROUND / (name + ".java") for name in
             "GroundDriver GroundPilot GroundDriveIntent GroundDriveOutput GroundModel GroundState GroundTraffic".split()]
    files += [GROUND / "GroundNavBridge.java", *sorted((GROUND / "nav").glob("*.java"))]
    files += [WHEELS / (name + ".java") for name in bench.PURE_WHEEL]
    files += [bench.CREW / (name + ".java") for name in bench.PURE_CREW]
    files += [bench.HULL, bench.CAR_HULL, bench.BENCH]
    with tempfile.TemporaryDirectory() as tmp:
        test = Path(tmp) / "Traffic99.java"
        test.write_text(PROBE, encoding="utf-8")
        subprocess.run(["javac","-J-Xmx128m","-proc:none","-encoding","UTF-8","-d",tmp,*files,test],check=True)
        subprocess.run(["java","-Xmx64m","-cp",tmp,"com.yourname.radaraddon.ai.ground.Traffic99"],check=True)
