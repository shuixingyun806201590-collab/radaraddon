package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.ai.ground.tac.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

public final class GroundChecks {
    static int checks;
    static void check(boolean ok,String what) {
        if(!ok) throw new AssertionError(what);
        checks++;
    }
    public static void main(String[] args) {
        var r=new GroundTacRules();
        check(r.patrolSpeed==9 && r.marchSpeed==14.5 && r.engageSpeed==12 && r.moveFireSpeed==7 && r.reverseSpeed==6,"speed defaults");
        check(GroundPlanner.engagementSpeed(r,false,true)==12 && GroundPlanner.engagementSpeed(r,true,false)==12
                && GroundPlanner.engagementSpeed(r,true,true)==7,"late stabilization only");
        for (var model:new GroundModel[]{GroundModel.T72,GroundModel.N1000}) {
            var driver=new GroundDriver(model);
            for(int i=0;i<35;i++){
                var hull=new GroundState(0,0,0,0,12,0,0,-.25,0,0,0);
                var output=driver.step(hull,com.yourname.radaraddon.ai.ground.GroundDriveIntent.toPoint(16,-90,14.5),0,.05);
                check(output.brake()>0 && Math.max(output.left(),output.right())<=model.maxSpeed(),"downhill overspeed");
            }
        }
        check(GroundModel.T72.maxReverse()==GroundModel.T72.maxSpeed(4),"reverse gear ceiling");
        check(GroundModel.N1000.cruiseLimit(600000,false)==9,"giant governor");
        check(GroundModel.T72.cruiseLimit(70000,false)<GroundModel.T72.cruiseLimit(49000,false),"mass-aware limit");
        check(GroundPlanner.boundForward(r,GroundPush.SUPPRESS,80,40)==0
                && GroundPlanner.boundForward(r,GroundPush.ASSAULT,80,40)==44,"assault standoff");
        var b=new GroundPlatoonNet().bounds;
        for(int i=5;i<=50;i+=5)b.update(i,3,0,2,false,false,true,false,true,15);
        check(b.phase()==GroundPush.SUPPRESS && b.role(0)==GroundBoundRole.BOUND && b.role(1)==GroundBoundRole.OVERWATCH,"split pair");
        b.update(55,3,0,2,false,true,true,false,true,15);
        check(b.phase()==GroundPush.ASSAULT && b.swaps==0,"smoke, no premature swap");
        b.update(60,3,1,2,false,false,true,false,true,15);
        check(b.role(1)==GroundBoundRole.BOUND && b.swaps==1,"stable handoff");
        b.update(65,3,0,4,false,false,true,false,true,15);
        check(b.phase()==GroundPush.DEFEND,"overmatch fallback");
        for(int i=70;i<=300;i+=5)b.update(i,2,0,1,true,true,true,false,true,15);
        check(b.phase()==GroundPush.DEFEND,"no solo charge");
        for(int k=0;k<3;k++){
            b.clear();
            for(int i=5;i<=710;i+=5)b.update(i,7,i%100==0?7:0,k==0?1:3,k==1,false,true,false,true,15);
            check(b.phase()==GroundPush.ASSAULT,"advantage, kill or prolonged contact "+k);
        }
        b.clear();
        for(int i=5;i<=710;i+=5)b.update(i,3,0,2,false,false,true,false,true,0);
        check(b.phase()==GroundPush.ASSAULT && b.role(0)!=GroundBoundRole.BOUND,"short range keeps pressure clock");
        for(int i=715;i<=725;i+=5)b.update(i,3,0,2,false,false,true,false,true,2);
        check(b.role(1)==GroundBoundRole.BOUND,"route blocked, send alternate vehicle");
        var p=new CityRoadPatrol(0,512,UUID.randomUUID(),false,0,0);
        p.route=new int[]{0,0,20,0,20,30};
        p.march(36);
        check(p.x==20.5 && p.z==16.5 && p.next==2,"corner");
        p.march(20);
        check(p.dir==-1 && p.x==20.5 && p.z==24.5 && p.state==CityPatrolState.RETURNING,"return");
        p.parked[0]=null;
        p.parked[1].service.hit(.37);
        p.roster.lost(4,60);
        p.roster.lost(7,60);
        p.roster.watch.health(3,7);
        p.edge=11;
        p.signature=321;
        var loaded=CityRoadPatrol.load(p.save(80),80);
        check(loaded.id.equals(p.id) && loaded.dir==p.dir && loaded.next==p.next && loaded.edge==11 && loaded.signature==321,"persist route");
        check(loaded.parked[0]==null && Math.abs(loaded.parked[1].service.loss()-.37)<1e-5,"dead and damaged armor");
        check(loaded.soldiers(0)==4 && loaded.soldiers(1)==4 && loaded.roster.watch.health(3)==7,"squad counts and hp");
        var live=new FrontTank(loaded.parked[1].token,false,UUID.randomUUID(),"test");
        live.id=402;
        live.fielded=true;
        live.service.copy(loaded.parked[1].service);
        loaded.tanks[1]=live;
        loaded=CityRoadPatrol.load(loaded.save(100),100);
        check(loaded.tanks[1].restoring && loaded.tanks[1].id==402 && loaded.parked[1]==null && loaded.tanks[1].patrol,"one physical lease");
        loaded.tanks[1]=null;
        for(int i=0;i<10;i++)loaded.roster.lost(i,100);
        check(loaded.wiped(),"wiped");
        loaded.state=CityPatrolState.WIPED;
        loaded.supply=5000;
        var rows=new CityRoadPatrols();
        rows.rows[0]=loaded;
        var tag=rows.save(150);
        tag.add(tag.get(0).copy());
        var rejected=new net.minecraft.nbt.ListTag();
        var after=new CityRoadPatrols();
        after.load(tag,150,rejected);
        check(after.rows[0].wiped() && after.rows[0].supply==5000 && rejected.size()==1,"cooldown and duplicate rejection");
        var old=new CompoundTag();
        old.putInt("schema",1);
        var data=CampaignSavedData.load(old);
        check(data.patrols.save(10).isEmpty(),"old save");
        System.out.println("PASS GroundChecks "+checks);
    }
}
