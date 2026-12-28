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
        for(int i=5;i<=50;i+=5)b.update(i,3,0,2,false,false,true,false,15,15);
        check(b.phase()==GroundPush.SUPPRESS && b.role(0)==GroundBoundRole.BOUND && b.role(1)==GroundBoundRole.OVERWATCH,"split pair");
        b.update(55,3,0,2,false,true,true,false,15,15);
        check(b.phase()==GroundPush.ASSAULT && b.swaps==0,"smoke, no premature swap");
        b.update(60,3,1,2,false,false,true,false,15,15);
        check(b.role(1)==GroundBoundRole.BOUND && b.swaps==1,"stable handoff");
        b.update(65,3,0,4,false,false,true,false,15,15);
        check(b.phase()==GroundPush.DEFEND,"overmatch fallback");
        for(int i=70;i<=300;i+=5)b.update(i,2,0,1,true,true,true,false,15,15);
        check(b.phase()==GroundPush.DEFEND,"no solo charge");
        for(int k=0;k<3;k++){
            b.clear();
            for(int i=5;i<=710;i+=5)b.update(i,7,i%100==0?7:0,k==0?1:3,k==1,false,true,false,15,15);
            check(b.phase()==GroundPush.ASSAULT,"advantage, kill or prolonged contact "+k);
        }
        b.clear();
        for(int i=5;i<=710;i+=5)b.update(i,3,0,2,false,false,true,false,15,0);
        check(b.phase()==GroundPush.ASSAULT && b.role(0)!=GroundBoundRole.BOUND,"short range keeps pressure clock");
        for(int i=715;i<=725;i+=5)b.update(i,3,0,2,false,false,true,false,15,2);
        check(b.role(1)==GroundBoundRole.BOUND,"route blocked, send alternate vehicle");
        b.clear();
        for(int i=5;i<=50;i+=5)b.update(i,3,0,2,false,false,true,false,1,3);
        check(b.role(0)==GroundBoundRole.OVERWATCH && b.role(1)==GroundBoundRole.BOUND,"only usable gun covers");
        var e=new com.yourname.radaraddon.campaign.road.RoadEdge();
        var line=new com.yourname.radaraddon.campaign.road.RoadLine();
        line.n=160;
        line.x=java.util.stream.IntStream.range(0,160).toArray();
        line.z=new int[160];
        line.kind=new byte[160];
        java.util.Arrays.fill(line.kind,com.yourname.radaraddon.campaign.road.RoadKind.GROUND);
        for (int section:new int[]{0,1,2,3,6,7,8,9})CampaignRoadBuilder.setDone(e,section);
        var out=CityRoadPatrol.paved(e,line,true);
        var back=CityRoadPatrol.paved(e,line,false);
        check(out[0]==0 && out[out.length-2]<64 && back[0]==159 && back[back.length-2]>=96,"never bridge unbuilt road");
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
        var rowLease=new CityRoadPatrol(2,512,UUID.randomUUID(),true,0,0);
        var waiting=new FrontTank(rowLease.parked[0].token,true,UUID.randomUUID(),"test");
        waiting.patrol=waiting.fielded=true;
        waiting.id=14;
        waiting.service.hit(.3);
        waiting.service.rebind(.1);
        rowLease.parked[0].service.copy(waiting.service);
        waiting.parked=rowLease.parked[0];
        rowLease.parked[0]=null;
        rowLease.tanks[0]=waiting;
        rowLease.retiring=true;
        rowLease=CityRoadPatrol.load(rowLease.save(150),150);
        check(rowLease.retiring && rowLease.tanks[0].id==14 && rowLease.tanks[0].parked!=null && rowLease.parked[0]==null,"pending release has only one lease");
        check(Math.abs(rowLease.tanks[0].parked.service.loss()-.3)<.0001,"pending parking retains measured loss");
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
