package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.gun.GiantArc;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public final class CorpsHeavyCheck {
    private static int checks;
    static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);checks++;}
    static CampaignUnit unit(CampaignSavedData d,String name,CampaignKind kind){
        var u=new CampaignUnit(UUID.randomUUID(),d.allocate(),0,0,kind,Vec3.ZERO);
        u.blueprint=name;d.add(u);return u;
    }
    public static void main(String[] args){
        for(var pair:CityDefense.values()){
            var p=new CityRoadPatrol(0,22,UUID.randomUUID(),false,0,0);
            p.assign(pair);
            System.out.printf("%s %s/%d %s/%d%n",pair,p.model(0),p.soldiers(0),p.model(1),p.soldiers(1));
            check(p.soldiers(0)==pair.first.template().size(),"first");
            check(p.soldiers(1)==pair.second.template().size(),"second");
            check(p.end(0)==p.start(1),"split");
            check(!pair.has(CityCorps.AIR_ASSAULT)||p.parked[1]==null,"air must not buy armor");
            check(!pair.has(CityCorps.MECHANIZED)||"n1000".equals(p.model(pair.first==CityCorps.MECHANIZED?0:1)),"guards");
            check(pair!=CityDefense.HUNTER||p.soldiers(0)==13&&p.soldiers(1)==5&&"s50".equals(p.model(1)),"hunter");
            p.roster.lost(p.end(0)-1,10);
            p.roster.lost(p.start(1),20);
            var copy=CityRoadPatrol.load(p.save(50),50);
            check(copy.strength()==p.strength() && copy.pair==pair,"pair reload");
            check(copy.soldiers(0)==pair.first.template().size()-1 && copy.soldiers(1)==pair.second.template().size()-1,"losses");
        }
        var old=new CityRoadPatrol(0,1,UUID.randomUUID(),false,0,0);
        old.bionic=true;
        old.roster.lost(0,3);old.roster.lost(10,5);
        var oldS50=old.parked[0].token;
        old.assign(CityDefense.HUNTER);
        check(old.parked[1].token.equals(oldS50) && old.soldiers(0)==12 && old.soldiers(1)==4,"legacy hunter");
        var d=new CampaignSavedData();
        check(CityHeavy.DELAY==14400 && MotorRoster.DELAY==3600,"respawn timing");
        var p=new CityRoadPatrol(2,1,UUID.randomUUID(),false,0,0);
        d.patrols.rows[2]=p;p.assign(CityDefense.HUNTER);
        p.tanks[1]=new FrontTank(p.parked[1].token,false,UUID.randomUUID(),"gv_ground");
        p.tanks[1].model="s50";
        check(!d.heavy.free(d,1,"s50"),"assembling patrol");
        p.tanks[1].death=1;
        d.clock=100;p.casualty(d,1,p.tanks[1]);d.clock++;p.casualty(d,1,p.tanks[1]);
        var restore=CityRoadPatrol.load(p.save(d.clock),d.clock);
        check(restore.due[1]==14500 && restore.parked[1]==null && restore.tanks[1]==null,"death before next patrol update");
        p.tanks[1]=null;d=new CampaignSavedData();
        var u=unit(d,CityDefense.N1000,CampaignKind.ARMOR);
        u.group=SiegeTankPlan.group(0);
        check(!d.heavy.free(d,1,"n1000"),"virtual defender");
        u.destroyed=true;d.clock=23;d.heavy.casualty(d,u);
        d.clock=40;d.heavy.casualty(d,u);
        check(d.heavy.due(0,"n1000")==14423 && d.heavy.free(d,1,"s50"),"independent death clocks");
        var tag=new CompoundTag();d.heavy.save(tag);
        d=new CampaignSavedData();d.heavy.load(tag);
        d.clock=14422;check(!d.heavy.free(d,1,"n1000"),"early");
        d.clock++;check(d.heavy.free(d,1,"n1000"),"ready");
        check(HeavySite.level(42,43)&& !HeavySite.level(42,45),"slope");
        check(!HeavySite.outside(208,0,200)&&HeavySite.outside(223,0,200),"perimeter");
        System.out.println("S50 / N1000 shared limit 1 deadline 14400");
        d.clock=50;
        var runway=new AirBase(1,17,2000,72,0,1,0,200);
        for(int i=0;i<4;i++){
            var patrol=new CityRoadPatrol(i,i,UUID.randomUUID(),false,0,0);
            patrol.assign(CityDefense.MOBILE);
            d.patrols.rows[i]=patrol;
            var jet=PatrolAir.launch(d,patrol,runway,new CampaignNode(),AirCorps.JETS.get(i),UUID.randomUUID(),72);
            check((jet!=null)==(i<3),"dispatch "+i);
            if(jet==null)continue;
            check(!PatrolAir.room(d,i) && jet.supportUntil==d.clock+12000,"same town");
            d.clock=runway.nextLaunch;
            jet.representation=i==0?"LIVE":i==1?"MATERIALIZING":"VIRTUAL";
            jet.shipId=i==0?119:0;
        }
        check(PatrolAir.count(d)==3,"fourth denied");
        var jet=d.units.values().iterator().next();
        jet.ammo=0;jet.task="ENGAGE";
        for(String mode:new String[]{"VIRTUAL","MATERIALIZING","LIVE","VIRTUAL"}){
            jet.representation=mode;jet=CampaignUnit.load(jet.save());
            check(jet.supportTown==0&&jet.supportUntil==12050&&jet.armed(),"transfer "+mode);
        }
        check(!PatrolAir.expired(jet,12049)&&PatrolAir.expired(jet,12050),"fuel");
        var air=new CityRoadPatrol(0,17,UUID.randomUUID(),false,0,0);
        air.assign(CityDefense.MOBILE);
        for(int now=50;now<12050;now++){
            jet.ammo=0;
            if(now%300==0)jet=CampaignUnit.load(jet.save());
            check(!PatrolAir.recall(jet,air,now)&&jet.ammo>0&&jet.armed()&&!"RETURN".equals(jet.task)
                    && Math.abs(jet.fuel-(12050-now)*.05)<.001,"sustained attack");
        }
        check(PatrolAir.recall(jet,air,12050)&&"RETURN".equals(jet.task)&&jet.fuel==0,"automatic RTB");
        jet.pos=new Vec3(400,170,100);
        double before=jet.pos.distanceTo(jet.home);
        PatrolAir.move(null,jet,12051);
        check(jet.pos.distanceTo(jet.home)<before,"virtual return");
        check(PatrolAir.blocked(d,"default:jh17-nuke")&&!PatrolAir.blocked(d,"default:noxes-FOX2"),"other formations");
        d.clock=12051;jet.shipId=0;d.units.put(jet.id,jet);
        for(int i=0;i<1500 && jet.pos.distanceTo(jet.home)>=180;i++)PatrolAir.move(null,jet,d.clock++);
        check(PatrolAir.finish(d,jet,air,runway)&&air.nextAir==d.clock+PatrolAir.SERVICE,"capital service");
        check(PatrolAir.room(d,3)&&PatrolAir.count(d)==2,"released global quota");
        runway.state=AirRules.CLOSED;
        check(PatrolAir.launch(d,air,runway,new CampaignNode(),AirCorps.JETS.get(0),UUID.randomUUID(),72)==null,"closed runway");
        System.out.println("four requests, three jets, ammo=0, deadline 12050 at launch 50, return");
        double[] dir=new double[3],zero=new double[3];
        for(int x=180;x<=500;x+=5){
            double t=GiantArc.solve(new double[]{x,0,0},zero,zero,dir);
            check(t>135 && dir[1]>4,"high root "+x);
            double px=0,y=0,vx=dir[0],vy=dir[1];
            for(int j=0;j<t;j++){
                double dt=Math.min(1,t-j);
                px+=vx*.995*dt;y+=(vy*.995-.025)*dt;
                vx*=.99;vy=vy*.99-.05;
            }
            check(Math.hypot(x-px,y)<.012,"native arc endpoint "+x);
            double early=GiantArc.solve(new double[]{x,0,0},zero,zero,dir,false);
            double k=.995*GiantArc.sum(early);
            check(early>0 && early<t && Math.hypot(dir[0]*k-x,dir[1]*k-GiantArc.drop(early))<.001,"alternate arc "+x);
        }
        check(GiantArc.solve(new double[]{70,0,0},zero,zero,dir)==0,"near");
        check(GiantArc.solve(new double[]{570,0,0},zero,zero,dir)==0,"beyond reach");
        System.out.println("native linear drag trajectory 180..500, checks="+checks);
    }
}
