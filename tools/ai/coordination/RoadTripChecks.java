import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.ai.ground.nav.*;

/** Straight road, bridge approach and stale partial-endpoint regressions. */
public final class RoadTripChecks implements GroundTerrain {
    final SynthTerrain terrain=new SynthTerrain(-96,-96,192,544,1);
    public double height(int x,int z){return terrain.height(x,z);}
    public int cellClass(int x,int z){return terrain.cellClass(x,z);}
    public double waterDepth(int x,int z){return terrain.waterDepth(x,z);}
    public int version(int x,int z){return terrain.version(x,z);}
    public boolean cruiseRoad(int x,int z){return z>=20 && (z<162 || z>=205);}
    static void check(boolean ok,String problem){if(!ok)throw new AssertionError(problem);}
    int run(GroundModel model,boolean cruise,boolean jam){
        terrain.fill(-12,-48,13,410,GroundCell.ROAD);
        terrain.computeHardDist();
        GroundNavRules rules=new GroundNavRules(model);
        GroundNavBudget b=new GroundNavBudget();
        GroundNavMap map=new GroundNavMap(this,rules);
        GroundNavPilot p=new GroundNavPilot(0,model,map,new GroundReservations(8));
        SimTank car=new SimTank(model,rules,terrain,.5,.5,0);
        double base=model.heavyWheeled()?4:5,top=0;
        GroundContact[] none=new GroundContact[0];
        p.roadBase=cruise?base:Double.NaN;
        GroundRoadTrip trip=new GroundRoadTrip(.5,360.5);
        p.goTo(trip.x,trip.z);
        boolean injected=false,diverted=false,resumed=false;
        for(int tick=0;tick<2800;tick++){
            b.beginTick();
            if(jam && !injected && car.z>75){
                p.mode=GroundNavPilot.ARRIVED;p.partial=true;injected=true;
            }
            if(cruise && trip.update(p,car.state,tick,false)){
                if(p.goalZ!=trip.z)diverted=true;
                else if(diverted)resumed=true;
            }
            var in=p.tick(car.state,none,0,b);
            if(in.mode==GroundDriveIntent.DRIVE){
                if(!cruise)in.speed=Math.min(in.speed,model==GroundModel.TRUCK?4:model.car()?6:8);
                else if(car.z<19 || car.z>=162 && car.z<205)check(in.speed<=base+.001,"sped off road "+car.z);
                top=Math.max(top,in.speed);
            }
            car.tick(in);
            if(car.z>=320){
                check(!jam || diverted && resumed,"partial recovery");
                check(car.collisions==0 && car.unknownEntries==0,"collision");
                if(cruise)check(top>=model.roadSpeed()-.1,"did not reach cruise "+top);
                System.out.printf("limit %.1f / %.1f, jam %s, 320m %.2fs%n",top,model.maxSpeed(),jam,tick*.05);
                return tick;
            }
        }
        throw new AssertionError("stopped "+car.z+" "+p.lastEvent+" "+p.mode);
    }
    int rolling(boolean fast){
        GroundRoadGraph g=new GroundRoadGraph();
        g.addVertex(.5,.5);g.addVertex(.5,400.5);
        double[] line=new double[102];
        for(int i=0;i<=50;i++){line[i*2]=.5;line[i*2+1]=.5+i*8;}
        g.addEdge(0,1,line);
        MarchPath path=new MarchPath(g,.5,.5,new RegionGoal(0,400,-1,-1),0);
        terrain.fill(-12,-48,13,410,GroundCell.ROAD);
        terrain.computeHardDist();
        GroundModel model=GroundModel.T72;
        GroundNavRules rules=new GroundNavRules(model);
        GroundNavBudget b=new GroundNavBudget();
        GroundNavMap map=new GroundNavMap(this,rules);
        GroundNavPilot p=new GroundNavPilot(0,model,map,new GroundReservations(8));
        SimTank car=new SimTank(model,rules,terrain,.5,.5,0);
        p.roadBase=fast?5:Double.NaN;
        RegionGoal old=null;
        GroundContact[] none=new GroundContact[0];
        int changes=0;
        for(int tick=0;tick<3000;tick++){
            b.beginTick();
            if(tick%5==0){
                RegionGoal leg=fast?path.driveLeg(car.x,car.z,tick):path.leg(car.x,car.z,tick);
                if(!leg.equals(old)){
                    if(fast)check(leg.z()+.5>car.z,"waypoint behind "+car.x+","+car.z+" to "+leg+" fast="+fast);
                    p.goTo(leg.x()+.5,leg.z()+.5);old=leg;changes++;
                }
            }
            var in=p.tick(car.state,none,0,b);
            if(!fast && in.mode==GroundDriveIntent.DRIVE)in.speed=Math.min(8,in.speed);
            car.tick(in);
            if(car.z>=320){
                System.out.printf("rolling: fast=%s, changes=%d, 320m %.2fs%n",fast,changes,tick*.05);
                return tick;
            }
        }
        throw new AssertionError("rolling "+car.z);
    }

    void cityTurn(){
        // Simulate a paved street that is absent from the highway cruise graph.
        terrain.fill(-30,-19,30,18,GroundCell.ROAD);
        terrain.computeHardDist();
        var model=GroundModel.T72;
        var map=new GroundNavMap(this,new GroundNavRules(model));
        var budget=new GroundNavBudget();
        var pilot=new GroundNavPilot(0,model,map,new GroundReservations(4));
        var state=new GroundNavState();
        state.set(.5,.5,64,Math.PI/2,0,0);
        for(int i=0;i<40;i++){
            budget.beginTick();
            map.ensureDerivedAround(.5,.5,1,budget);
        }
        GroundRoadTrip trip=new GroundRoadTrip(45.5,20.5);
        pilot.goTo(trip.x,trip.z);
        pilot.mode=GroundNavPilot.FOLLOWING;
        boolean switched=false;
        for(int i=0;i<=40;i++){
            state.yawRate=i/8%2==0?.3:-.3;
            boolean change=trip.update(pilot,state,i,false);
            check(!change || !switched && i>=24,"switch chatter");
            if(change)switched=true;
        }
        check(switched && pilot.goalX>8 && pilot.goalX<22 && Math.abs(pilot.goalZ)<4,"no forward street leg");
        state.x=pilot.goalX;state.z=pilot.goalZ;
        check(trip.update(pilot,state,42,false) && pilot.goalX==trip.x && pilot.goalZ==trip.z,"lost original goal");
        pilot.mode=GroundNavPilot.FOLLOWING;
        state.yawRate=-.4;
        for(int i=43;i<120;i++)check(!trip.update(pilot,state,i,false),"normal U-turn interrupted");
        pilot.mode=GroundNavPilot.FAILED;
        check(trip.update(pilot,state,120,false),"blocked retry");
        check(pilot.goalX!=trip.x || pilot.goalZ!=trip.z,"same failed destination");
        pilot.mode=GroundNavPilot.FAILED;
        check(!trip.update(pilot,state,123,false),"immediate retry");
        boolean direct=false;
        for(double d:new double[]{55.9,56.2,55,60,65}){
            direct=MarchPath.directApproach(d,true,direct);
            check(direct,"boundary chatter");
        }
        check(!MarchPath.directApproach(69,true,true) && !MarchPath.directApproach(45,false,true),"lost load guard");
        System.out.println("PASS street recovery, handoff, cooldown and ordinary turn");
    }

    public static void main(String[] args){
        new RoadTripChecks().cityTurn();
        int slow=new RoadTripChecks().rolling(false);
        check(new RoadTripChecks().rolling(true)<slow*.8,"rolling speed");
        for(var m:new GroundModel[]{GroundModel.T72,GroundModel.TRUCK,GroundModel.IFV8,GroundModel.IFV_W}){
            int old=new RoadTripChecks().run(m,false,false);
            int fast=new RoadTripChecks().run(m,true,false);
            check(fast<old,"no speed gain");
        }
        new RoadTripChecks().run(GroundModel.T72,true,true);
    }
}
