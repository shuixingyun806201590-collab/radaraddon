package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Offline checks using the actual campaign ledger, NBT, spawn callback and timing gates. */
public final class CampaignSpawnChecks {
    private static int checks;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    public static void main(String[] args) {
        defenders();
        reinforcements();
        pacing();
        System.out.println("CampaignSpawnChecks OK " + checks);
    }

    private static void defenders(){
        var town=new SiegeTankTown(1,SiegeSectors.cut(List.of(new SiegeZone(0,"",0,0,64)),Set.of(0L)));
        var s=new CampaignSiegeSpawner();
        s.d=new CampaignSavedData();
        s.d.nodes.put(0,new CampaignNode());
        s.tankReady=true;
        s.activeTown=1;
        check(!s.spawn(town,0,0),"no defense");
        s.defense=CityDefense.MOBILE;
        s.activeTown=2;
        check(!s.spawn(town,0,0)&&s.tankReady,"wrong town");
        s.activeTown=1;
        s.tankReady=false;
        check(!s.spawn(town,0,0)&&s.live==0&&s.d.units.isEmpty()&&s.d.nextId==1,"null key spends no slot or id");
        s.tankReady=true;
        check(s.spawn(town,0,0)&&s.live==1&&s.d.units.size()==1,"spawn");
        var u=s.d.units.values().iterator().next();
        check(u.kind==CampaignKind.ARMOR&&CityDefense.N54.equals(u.blueprint)&&CampaignSiegeTanks.siege(u),"active defender");
        check(!s.tankReady&&!s.spawn(town,0,0)&&s.d.units.size()==1,"no fallback on exhausted readiness");
        s.ifvReady=true;
        long nextId=s.d.nextId;
        check(!s.spawn(town,0,0)&&s.live==1&&s.ifvReady&&s.d.units.size()==1&&s.d.nextId==nextId,
                "same town refuses a second defender without spending the IFV or id");
        var other=new SiegeTankTown(2,town.sectors);
        s.activeTown=other.zone;
        s.live=0;
        check(s.spawn(other,0,0)&&s.live==1&&!s.ifvReady&&s.d.units.size()==2,"empty second town admits IFV");
        var ifv=s.d.units.values().stream().filter(v->CityDefense.IFV.equals(v.blueprint)).findFirst().orElseThrow();
        check(ifv.kind==CampaignKind.ARMOR&&!ifv.awaitingLift&&"ifv8".equals(CampaignGroundTanks.hullModel(ifv)),"IFV chassis");
        check(SiegeTankPlan.zoneOf(u.group)==town.zone&&SiegeTankPlan.zoneOf(ifv.group)==other.zone,"distinct town bindings");
        check(u.kind.ordinal()==14&&CampaignKind.SMERCH.ordinal()==15&&CampaignKind.TRUCK.ordinal()==16,"packet ids");
        var t=u.save();
        var loaded=CampaignUnit.load(t);
        check(loaded.kind==u.kind&&loaded.blueprint.equals(u.blueprint)&&!u.awaitingLift&&!loaded.awaitingLift,"active ground save reload");
        t.putBoolean("awaitingLift",true);
        check(CampaignUnit.load(t).awaitingLift,"legacy pending N54 save reload");
        check("ARMOR".equals(t.getString("kind")),"new save");
        t.putString("kind","T72");
        for(String key:List.of(CityDefense.N54,CityDefense.N90,CityDefense.Z90,CityDefense.S50,CityDefense.N1000,CityDefense.IFV)){
            t.putString("blueprint",key);
            var old=CampaignUnit.load(t);
            check(old.kind==CampaignKind.ARMOR&&key.equals(old.blueprint)&&CampaignSiegeTanks.siege(old)
                    &&key.equals("radaraddon:"+CampaignGroundTanks.hullModel(old)),"legacy "+key);
        }
        t.putBoolean("awaitingLift",false);
        t.remove("blueprint");
        check("n90m".equals(CampaignGroundTanks.hullModel(CampaignUnit.load(t))),"no legacy virtual hull");
        t.putDouble("hp",0);
        check(CampaignGroundTanks.usesLegacyWreck(CampaignUnit.load(t)),"existing wreck still recognized");
    }

    private static void reinforcements(){
        var c=new CampaignConfig();
        var n=new CampaignNode();
        n.cooldownUntil=2000;
        check(c.set("reinforcement_zero",0)&&c.set("reinforcement_one",0)&&c.set("reinforcement_two",99),"weights");
        CampaignReinforcements.engage(n,100,1,c);
        CampaignReinforcements.engage(n,1999,2,c);
        check(n.reinforcementBudget==0&&!CampaignReinforcements.ready(n,1999,c),"cooldown");
        CampaignReinforcements.engage(n,2000,3,c);
        check(n.reinforcementBudget==2&&n.cooldownUntil==100&&CampaignReinforcements.ready(n,2000,c),"expiry");
        check(c.set("reinforcement_two",0)&&c.set("reinforcement_one",1),"force a different reroll");
        n.inTransit=UUID.randomUUID();
        n.dispatched=1;
        n=CampaignNode.load(n.save());
        for(int i=0;i<5;i++)CampaignReinforcements.engage(n,2000+i,4+i,c);
        check(n.reinforcementBudget==2&&!CampaignReinforcements.ready(n,99999,c),"no reroll or concurrent dispatch after load");
        CampaignReinforcements.arrived(n,2100,c);
        check(CampaignReinforcements.ready(n,n.nextReinforcement,c),"arrival + gap");
        var carried=CampaignNode.load(n.save());
        carried.battleStart=-1;
        carried.inTransit=UUID.randomUUID();
        CampaignReinforcements.engage(carried,10000,4,c);
        check(carried.reinforcementBudget==1&&!CampaignReinforcements.ready(carried,11000,c),"new battle preserves transit");
        n.dispatched=2;n.inTransit=UUID.randomUUID();
        check(c.set("reinforcement_budget",4),"raise budget");
        n.reinforcementBudget=c.reinforcementBudget(new java.util.Random(1));
        check(!CampaignReinforcements.ready(n,99999,c),"transit still blocks third wave");
        CampaignReinforcements.arrived(n,100000,c);
        check(n.reinforcementBudget==4&&CampaignReinforcements.ready(n,120000,c),"third wave permitted");
        n.dispatched=4;
        check(!CampaignReinforcements.ready(n,120000,c),"configured budget exhausted");
    }

    private static void pacing(){
        CampaignBudget.begin(true);
        check(CampaignBudget.catchingUp(),"catch-up blocks the scheduler even at starvation");
        var idle=new CampaignSpawnPace();
        idle.admit(0,"ship",true,false,false,1);
        check(idle.admit(220,"ship",true,false,false,1)==CampaignSpawnPace.WAIT_TICK,"stale wait");
        for(long ns:new long[]{250_000_000L,1_400_000_000L,9_000_000_001L,11_000_000_000L}){
            var p=new CampaignSpawnPace();
            for(int tick=0;tick<200;tick+=20)
                check(p.admit(tick,"ship",true,false,false,1)==CampaignSpawnPace.WAIT_TICK,"wait");
            check(p.admit(200,"ship",true,false,false,2)==CampaignSpawnPace.WAIT_TICK,"no inherited wait");
            for(int tick=220;tick<400;tick+=20)
                check(p.admit(tick,"ship",true,false,false,2)==CampaignSpawnPace.WAIT_TICK,"wait again");
            check(p.admit(400,"ship",true,false,false,2)==CampaignSpawnPace.OK,"starvation");
            check(p.admit(420,"ship",true,false,false,2)==CampaignSpawnPace.OK,"budget refusal preserves wait");
            int hold=p.spawned(420,"ship",ns);
            check(hold==Math.min(200,(ns+49_999_999)/50_000_000)&&p.coolUntil()==420+hold+20,"full gap");
            CampaignBudget.begin();
            CampaignBudget.spike(hold);
            for(int tick=0;tick<hold+20;tick++){
                check(p.admit(420+tick,"ship",true,true,true,3)!=CampaignSpawnPace.OK,"mate cannot bypass");
                if(tick>0)CampaignBudget.begin();
                if(tick<=hold)check(!CampaignBudget.take()&&!CampaignBudget.room(),"hold");
                if(tick==hold+1)check(CampaignBudget.take(),"resume other work");
            }
            check(p.admit(p.coolUntil(),"ship",true,false,false,3)==CampaignSpawnPace.WAIT_TICK,"no second forced wave");
            check(p.admit(p.coolUntil(),"ship",true,false,true,3)==CampaignSpawnPace.OK,"fresh at deadline");
        }
    }
}
