"""Isolated JVM campaign replay. Replace world, rendering and sensor inputs only.
Usage: python tools/ai/test_airport_scenario.py <classpath file> <classes directory> ...
"""
from pathlib import Path
import os, subprocess, sys, tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT / "src/main/java/com/yourname/radaraddon/campaign"
JAVA=r"""
package com.yourname.radaraddon.campaign;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.nbt.CompoundTag;
import java.util.concurrent.CompletableFuture;
import com.yourname.radaraddon.deadlystrike.DsLoadout;
import com.yourname.radaraddon.deadlystrike.DsWeaponChannel;
import com.yourname.radaraddon.deadlystrike.DsWeaponSlot;
import net.minecraft.core.BlockPos;
class ServerLevel {
    CampaignSavedData campaign;
    final Map<Long,DsLoadout> racks=new HashMap<>();
    Random random=new Random(17);
    List<ServerPlayer> people=new ArrayList<>();
    void broadcastSystemMessage(net.minecraft.network.chat.Component text,boolean overlay){}
    ServerLevel getServer(){return this;}
    ServerLevel getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){for(var p:people)if(p.id.equals(id))return p;return null;}
    ServerLevel getChunkSource(){return this;}
    net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return null;}
    List<ServerPlayer> players(){return people;}
    <T> List<T> getEntitiesOfClass(Class<T> c, net.minecraft.world.phys.AABB b,java.util.function.Predicate<T> p){return List.of();}
}
class DsHooks {
    static DsLoadout loadout(ServerLevel l,long ship) {
        return l.racks.getOrDefault(ship,DsLoadout.empty(ship,l.campaign.clock));
    }
}
class CampaignBodies {
    static int visits;
    static void reconcileFlight(ServerLevel l,CampaignSavedData d,CampaignUnit u) {
        assert u.alive()&&u.air!=null;
        visits++;
    }
}
class ServerPlayer {
    boolean spectator;
    boolean isSpectator(){return spectator;}
    UUID id=UUID.randomUUID(); ServerLevel level; Vec3 pos; boolean visible,dead,onFoot;long vehicle=1;
    ServerPlayer(ServerLevel l,int x){pos=new Vec3(x,200,100);level=l;l.people.add(this);}
    ServerLevel serverLevel(){return level;} boolean isAlive(){return !dead;} UUID getUUID(){return id;}
}
class CampaignIntel {
    static boolean exempt(CampaignSavedData d,ServerPlayer p){return p.spectator;}
    static long playerShip(ServerPlayer p){return p.onFoot?0:p.vehicle;}
    static boolean airborne(ServerLevel l,ServerPlayer p){return !p.onFoot;}
    static boolean enemySees(ServerLevel l,CampaignUnit u,ServerPlayer p,double r){return p.visible;}
    static Vec3 playerPos(ServerPlayer p){return p.pos;}
}
class CampaignCityData {
    static CampaignCityData instance=new CampaignCityData();
    int[] state={4,4},radius={500,500,0,0,120};long[] seed={1,2};
    static final int BUILT=4,BUILDING=3,UNDONE=5;
    static CampaignCityData get(ServerLevel l){return instance;}
    static int zoneOf(int town){return town==1?1:0;}
}
class CampaignCityBuild {
    static boolean covered;
    static boolean background(CampaignCityData cd,int slot){return cd.state[slot]==3&&covered;}
    static CompletableFuture<CityPlan> replan(CampaignCityData d,int town){throw new AssertionError("unexpected plan");} }
class CampaignCitySiege {
    static boolean air,won;
    static boolean capital(CampaignCityData cd,int slot){return slot<2;}
    static boolean directedFlight(CampaignUnit u){return false;}
    static boolean taken(ServerLevel l,int t){return won;}
    static SiegeSectors sectorsOf(int t){return null;}
    static int holder(int t,int s){return SiegeCapture.OURS;}
    static boolean airborne(ServerLevel l,int t){return air;}
    static boolean besieged(int t){return !won;}
    static boolean running(ServerLevel l,CampaignSavedData d,int t){return !won;}
}
class CampaignFront {
    static boolean nukeBomber(CampaignSavedData d,CampaignUnit u){return false;}
    static void vanish(ServerLevel l,CampaignSavedData d,CampaignUnit u){u.retired=true;}
    static void egress(CampaignUnit u){u.task="EGRESS";}
    static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
}
class Inputs {
    static boolean observer(ServerLevel l,ServerPlayer p){return !p.isSpectator()&&l.getPlayer(p.id)==p;}
    static double near(ServerLevel l,Vec3 p){return 4000;}
    static boolean campaignSide(ServerLevel l,long ship){return false;}
    static Airspace assess(ServerLevel l,CampaignSavedData d,ServerPlayer p){return new Airspace(false,null);}
}
class AirDisplay {static void alert(ServerLevel l,CampaignSavedData d){}}
public class RunAirport {
    static CampaignSavedData d;static ServerLevel l;static CampaignNode pac;static AirBase base;
    static void setup(){
        d=new CampaignSavedData();l=new ServerLevel();l.campaign=d;d.clock=400;d.enabled=true;
        CampaignCityData.instance=new CampaignCityData();
        CampaignCityBuild.covered=CampaignCitySiege.air=false;
        CampaignBodies.visits=0;
        var r=new CampaignRegion();
        r.x=new double[]{-5000,5000,5000,-5000};r.z=new double[]{-5000,-5000,5000,5000};d.regions.add(r);
        pac=new CampaignNode();pac.id=2;pac.zone=0;pac.type="PAC";pac.pos=Vec3.ZERO;
        d.nodes.put(2,pac);base=new AirBase(0,1,-1000,70,1000,1,0,1000);
        d.air.record(d,base);
        d.air.record(d,new AirBase(1,2,800,70,200,1,0,1000));
        CampaignCitySiege.won=false;
    }
    // Mirror the two scheduler phases. PAC damage and sensors are explicit fixture inputs.
    static void tick(){
        d.clock++;d.air.losses.sample(l,d);
        d.clock+=19;
        for(var node:d.nodes.values())d.air.losses.observe(d,node,null);
        d.air.tick(l,d);
    }
    static int alive(){return (int)d.units.values().stream().filter(CampaignUnit::alive).count();}
    static void loadout(ServerPlayer p, int... kinds) {
        var slots=new ArrayList<DsWeaponSlot>();
        for(int k:kinds){
            // Ground weapons carry many rounds. Classification counts hardpoints only.
            slots.add(new DsWeaponSlot(DsWeaponChannel.RACK,new BlockPos(slots.size(),0,0),k,true,k==7?100:1));
        }
        slots.add(new DsWeaponSlot(DsWeaponChannel.ORDINANCE,BlockPos.ZERO,DsWeaponSlot.KIND_SMOKE,true));
        slots.add(new DsWeaponSlot(DsWeaponChannel.RACK,BlockPos.ZERO,13,true,0));
        l.racks.put(p.vehicle,new DsLoadout(p.vehicle,d.clock,true,slots));
    }
    static List<CampaignUnit> assigned(){
        return d.units.values().stream().filter(u->u.alive()&&!u.task.equals("RETURN")).toList();
    }
    static int orders(){return d.air.save().getList("nodeLost",10).size();}
    static CompoundTag order(){
        assert orders()==1;
        return d.air.save().getList("nodeLost",10).getCompound(0);
    }
    static void resume(){
        // Restore a fresh command and node, keeping the already-tested flight identities.
        var saved=d.air.save();
        var prior=d;
        d=new CampaignSavedData();l.campaign=d;d.clock=prior.clock;d.enabled=true;
        d.regions.addAll(prior.regions);d.pacTestNode=prior.pacTestNode;d.pacTestAir=prior.pacTestAir;
        for(var u:prior.units.values())d.add(u);
        pac=CampaignNode.load(pac.save());d.nodes.put(pac.id,pac);
        d.air.load(saved);base=d.air.bases.get(0);
        assert d.air.save().equals(saved);
    }
    static void losses(){
        setup();
        var pilot=new ServerPlayer(l,5300);
        var bystander=new ServerPlayer(l,10);bystander.pos=new Vec3(10,150,100);
        bystander.vehicle=3;
        loadout(pilot,13,7);
        tick();
        pac.disabled=true;pac.temporary=true;tick();assert !pac.lossSent&&orders()==0;
        pac.temporary=false;pac.type="STRIKE";tick();assert !pac.lossSent&&orders()==0;
        pac.type="RADAR";pac.disabled=false;pac.radarKiller=pilot.id;
        d.air.losses.observe(d,pac,pilot.id);
        assert orders()==0 && pilot.id.equals(CampaignNode.load(pac.save()).radarKiller);
        pac.disabled=true;d.air.losses.observe(d,pac,null);
        assert pac.radarKiller==null;
        d.air.losses.observe(d,pac,bystander.id);tick();
        assert pac.lossSent&&alive()==0&&order().getUUID("pilot").equals(pilot.id);
        assert !order().getBoolean("air"); // Equal racks remain one wave.
        var legacy=pac.save();legacy.remove("lossSent");
        assert CampaignNode.load(legacy).lossSent;
        resume();tick();assert orders()==1&&alive()==0;
        pilot.pos=new Vec3(125,210,10);
        base.missing=4095;tick();
        assert base.state==AirRules.CLOSED&&alive()==0&&orders()==1;
        assert d.air.bases.get(1).ready(d.clock); // Adjacent capital cannot take this order.
        base.missing=0;CampaignCitySiege.won=true;tick();
        assert base.state==AirRules.TAKEN&&alive()==0;
        CampaignCitySiege.won=false;tick();
        assert alive()==2&&orders()==0&&base.stock[0]==6;
        for(var u:assigned()){
            assert u.air.base==0&&u.air.role==AirMission.INTERCEPT&&u.home.equals(base.start());
            assert u.air.assigned.equals(pilot.id)&&u.hostile==null;
        }
        resume();tick();assert orders()==0&&base.stock[0]==6;
        pac.disabled=false;tick();assert !pac.lossSent;
        bystander.pos=new Vec3(10,200,100);
        pac.disabled=true;tick();assert pac.lossSent&&orders()==1;
        assert order().getUUID("pilot").equals(bystander.id); // Unattributed loss selects nearest.
        long expiry=order().getLong("expires");
        bystander.onFoot=true;d.clock=expiry-20;tick();assert orders()==0;
        assert Arrays.equals(d.air.bases.get(1).stock,AirRules.CAP);
        setup();
        pilot=new ServerPlayer(l,20);
        d.enabled=false;assert !NodeResponse.challenge(pilot,pac.id);
        d.enabled=true;d.paused=true;assert !NodeResponse.challenge(pilot,pac.id);
        d.paused=false;pilot.spectator=true;assert !NodeResponse.challenge(pilot,pac.id);
        pilot.spectator=false;pilot.onFoot=true;assert !NodeResponse.challenge(pilot,pac.id);
        pilot.onFoot=false;assert NodeResponse.challenge(pilot,-1);
        assert !NodeResponse.challenge(pilot,pac.id)&&order().getBoolean("air");
        tick();assert alive()==2&&order().getInt("wave")==2;
        System.out.println("PASS rising edge, persistence, legacy outage, attribution, home capital, expiry and challenge");
    }
    static void racks(){
        setup();
        var p=new ServerPlayer(l,10);
        loadout(p,7);
        tick(); // clock 401 sample, 420 dispatch
        loadout(p,13,14);
        for(int i=0;i<4;i++)tick();
        assert d.air.save().getList("sorties",10).getCompound(0).getInt("ground")==1;
        tick(); // clock 501 must be reachable on the 1 mod 20 sampling phase.
        var sample=d.air.save().getList("sorties",10).getCompound(0);
        assert sample.getInt("aa")==2&&sample.getInt("ground")==0;
        loadout(p,7);for(int i=0;i<5;i++)tick();
        assert d.air.save().getList("sorties",10).getCompound(0).getInt("aa")==2;
        p.vehicle=2;loadout(p,7);tick();
        sample=d.air.save().getList("sorties",10).getCompound(0);
        assert sample.getInt("aa")==0&&sample.getInt("ground")==1;
        p.vehicle=3;loadout(p,13,17,23,32,39,42,47,48);tick();
        sample=d.air.save().getList("sorties",10).getCompound(0);
        assert sample.getInt("aa")==2&&sample.getInt("ground")==6 : sample;
        p.onFoot=true;d.clock+=NodeSortie.KEEP;tick();
        assert d.air.save().getList("sorties",10).isEmpty();
        System.out.println("PASS periodic rack scan, coherent peak, change of aircraft and expiry");
    }
    static void waves(boolean ace){
        setup();
        if(!ace)base.stock[1]=0;
        d.pacTestNode=pac.id;d.pacTestAir=true; // Isolate loss orders from proactive patrols.
        l.random=new Random(){public int nextInt(int n){return 99;}};
        var p=new ServerPlayer(l,125);
        loadout(p,13,14,7);
        tick();
        var sample=d.air.save().getList("sorties",10).getCompound(0);
        assert sample.getInt("aa")==2&&sample.getInt("ground")==1;
        pac.pacRepairAt=9000;d.air.losses.observe(d,pac,p.id);tick();
        var first=assigned();
        assert first.size()==2&&order().getInt("wave")==2;
        assert order().getLong("next")==d.clock+AirRules.MINUTE;
        assert first.get(0).air.flight==first.get(1).air.flight;
        assert first.get(1).air.departure-first.get(0).air.departure==65;
        assert first.get(0).blueprint.endsWith("FOX3")&&first.get(1).blueprint.endsWith("FOX2");
        for(var u:first)u.air.airborneAt=d.clock;
        resume();
        p.vehicle=17;loadout(p,7); // Existing air order must survive a change of racks.
        d.clock=order().getLong("next")-20;tick();
        assert CampaignBodies.visits==2&&assigned().size()==2&&base.stock[0]==6;
        for(var u:first)AirRoute.recall(l,d,u);
        tick();
        d.clock+=d.config.ticks("air_respawn_grace")-40;tick();
        assert assigned().isEmpty();
        base.stock[0]=0;tick();
        assert assigned().isEmpty()&&base.stock[0]==0&&base.stock[1]==(ace?2:0);
        base.stock[0]=6;l.random=new Random(){public int nextInt(int n){return ace?0:99;}};tick();
        var second=assigned();
        int need=ace?1:2;
        assert second.size()==2&&order().getInt("wave")==3;
        assert base.stock[0]==6-need&&base.stock[1]==(ace?1:0);
        assert second.get(1).ace==ace&&second.get(0).air.flight!=first.get(0).air.flight;
        assert second.stream().filter(u->u.air.role==AirMission.INTERCEPT).count()==2;
        for(var u:second){u.air.airborneAt=d.clock;AirRoute.recall(l,d,u);}
        resume();tick();
        d.clock+=d.config.ticks("air_respawn_grace")-40;tick();assert assigned().isEmpty();
        base.stock[2]=0;tick();
        assert assigned().isEmpty()&&order().getInt("wave")==3;
        base.stock[2]=1;l.random=new Random(){public int nextInt(int n){return 99;}};
        int stock=base.stock[0];tick();
        var third=assigned();
        assert orders()==0&&third.size()==3&&base.stock[0]==stock-2&&base.stock[2]==0;
        assert third.stream().filter(u->u.air.role==AirMission.INTERCEPT).count()==2;
        var support=third.get(2);
        assert support.kind==CampaignKind.HELI&&support.blueprint.equals(CampaignSiege.TRANSPORT);
        assert support.ammo==0&&support.loadoutKnown&&!support.air.fighter();
        assert AirMission.read(support.air.save()).role==AirMission.SUPPORT;
        support.air.airborneAt=d.clock;support.pos=support.air.area;tick();
        assert support.air.endAt==d.clock+2*AirRules.MINUTE;
        d.clock=support.air.endAt-20;tick();
        assert support.task.equals("RETURN")&&orders()==0&&d.units.size()==7;
        System.out.println("PASS waves 2 / 2 / support + 2, ace="+ace+", reservations, hold and return");
    }
    static void multiple(){
        for(boolean losses:new boolean[]{false,true})for(boolean damaged:new boolean[]{false,true}){
            setup();
            base.missing=damaged?7:0;
            int gap=damaged?130:65;
            CampaignNode n2=new CampaignNode();n2.type="RADAR";n2.id=3;n2.zone=0;n2.pos=new Vec3(3100,65,0);
            d.nodes.put(3,n2);
            CampaignNode n3=new CampaignNode();n3.type="RADAR";n3.id=4;n3.zone=0;n3.pos=new Vec3(4600,65,0);
            d.nodes.put(4,n3);
            var one=new ServerPlayer(l,10);var two=new ServerPlayer(l,960);two.vehicle=2;
            var three=new ServerPlayer(l,3200);three.vehicle=3;
            for(int i=0;i<27;i++)new ServerPlayer(l,12+i).vehicle=4+i;
            if(losses){
                pac.disabled=n2.disabled=true;
                d.air.losses.observe(d,pac,one.id); d.air.losses.observe(d,n2,two.id);
            }
            tick();
            assert alive()==2&&AirCommand.free(d)==3&&d.air.readyAt(2)>d.clock;
            assert !losses||orders()==1;
            long first=d.clock;
            while(d.clock+20<first+2*gap){tick();assert alive()==2;}
            tick();
            assert alive()==4&&AirCommand.free(d)==1&&d.air.readyAt(3)>d.clock;
            assert orders()==0;
            var aircraft=assigned();
            assert aircraft.get(0).air.assigned.equals(one.id)&&aircraft.get(2).air.assigned.equals(two.id);
            for(int j=1;j<4;j++)assert aircraft.get(j).air.departure-aircraft.get(j-1).air.departure>=gap;
            for(var u:aircraft){u.air.airborneAt=d.clock;u.pos=u.home.add(0,220,0);}
            for(int i=0;i<24;i++){tick();assert alive()==4;}
            for(int i=0;i<2;i++)AirRoute.recall(l,d,aircraft.get(i));
            tick();assert alive()==4&&AirCommand.free(d)==1;
            aircraft.get(0).retired=true;tick();
            assert alive()==5&&AirCommand.free(d)==0&&d.air.readyAt(4)>d.clock;
            assert assigned().stream().anyMatch(u->three.id.equals(u.air.assigned));
            System.out.println("PASS 30 pilots losses="+losses+" interval="+gap+" remaining="+AirCommand.free(d));
        }
    }
    public static void main(String[]args){
        multiple();losses();racks();waves(true);waves(false);
        setup();
        var p=new ServerPlayer(l,100);p.pos=new Vec3(100,150,100);
        tick();assert alive()==0;
        p.onFoot=true;pac.pacEmptyAt=d.clock;tick();assert alive()==0;
        p.onFoot=false;tick();assert alive()==0; // Reloading is not a destruction event.
        p.onFoot=true;pac.pacRepairAt=9000;tick();assert alive()==0;
        p.pos=new Vec3(100,200,100);p.onFoot=false;tick();assert alive()==2;
        for(int i=0;i<29;i++)new ServerPlayer(l,120+i);
        for(int i=0;i<60;i++)tick();
        assert alive()==2;
        var lead=d.units.values().iterator().next();
        lead.air.airborneAt=d.clock;
        lead.pos=new Vec3(500,200,300);
        AirRoute.scan(l,d,lead);assert lead.hostile==null;
        pac.pacEmptyAt=pac.pacRepairAt=-1;p.pos=new Vec3(700,200,300);
        d.air.report(l,d,pac,p,p.pos);assert lead.hostile==null&&lead.air.area.equals(AirCommand.coarse(p.pos));
        p.visible=true;AirRoute.scan(l,d,lead);assert p.id.equals(lead.hostile);
        p.visible=false;p.pos=new Vec3(900,200,300);AirRoute.scan(l,d,lead);
        assert p.id.equals(lead.hostile)&&lead.lastKnown.equals(p.pos);
        p.dead=true;d.air.died(d,p.id);
        var other=l.people.get(1);other.visible=true;AirRoute.boundary(l,d,lead);
        assert lead.task.equals("RETURN")&&lead.hostile==null; // Explicit assignment ends on death.
        lead.task="INVESTIGATE";lead.air.assigned=null;lead.air.endAt=0;
        AirRoute.scan(l,d,lead);assert other.id.equals(lead.hostile);
        other.pos=new Vec3(5100,200,300);AirRoute.boundary(l,d,lead);
        assert lead.task.equals("RETURN")&&lead.hostile==null;
        var wing=d.units.values().stream().filter(v->v!=lead).findFirst().orElseThrow();
        wing.air.airborneAt=d.clock;wing.air.assigned=null;
        lead.shipId=8;wing.shipId=17;lead.representation=wing.representation="LIVE";d.shipsChanged();
        assert AirRoute.allied(d.byShip(8),d.byShip(17))&&AirRoute.allied(wing,lead);
        assert !AirRoute.allied(lead,lead)&&!AirRoute.allied(lead,null);
        var testPilot=l.people.get(2);testPilot.visible=true;testPilot.vehicle=8;
        AirRoute.scan(l,d,wing);assert wing.hostile==null;
        testPilot.vehicle=17;AirRoute.scan(l,d,wing);assert wing.hostile==null;
        testPilot.vehicle=10;AirRoute.scan(l,d,wing);assert testPilot.id.equals(wing.hostile);
        var enemy=new CampaignUnit(UUID.randomUUID(),d.allocate(),2,1,CampaignKind.FIGHTER,lead.pos);
        enemy.shipId=10;enemy.representation="LIVE";
        assert !AirRoute.allied(lead,enemy);
        lead.pos=lead.home.add(0,240,0);tick();assert lead.alive()&&!AirRoute.landing(lead);
        lead.pos=AirRoute.goal(lead);lead.vel=lead.air.runway.scale(110);
        tick();assert AirRoute.landing(lead);
        AirRoute.recall(l,d,wing);wing.pos=AirRoute.goal(wing);
        tick();assert !AirRoute.landing(wing);
        int stock=base.stock[0]+base.stock[1];
        for(int i=1;i<=AirRoute.STOP;i++){
            d.clock++;
            if(i==72||i==198)lead.air=AirMission.read(lead.air.save());
            AirRoute.land(l,d,lead);
            assert lead.alive()&&lead.vel.length()<151&&lead.pos.y>=lead.home.y-5.001;
            if(i>=AirRoute.FINAL)assert lead.pos.x>lead.home.x&&lead.pos.x<lead.home.x+base.length;
        }
        assert lead.vel.lengthSqr()==0&&base.stock[0]+base.stock[1]==stock;
        AirRoute.land(l,d,lead);assert !lead.alive()&&alive()==1;
        assert base.stock[0]+base.stock[1]==stock+1&&!AirRoute.allied(lead,wing);
        tick();assert AirRoute.landing(wing);
        setup();p=new ServerPlayer(l,100);pac.pacRepairAt=9000;tick();
        var retry=d.units.values().iterator().next();retry.air.airborneAt=d.clock;
        p.visible=true;AirRoute.scan(l,d,retry);assert retry.hostile!=null;
        retry.air.assigned=null; // Lost contact during unassigned search.
        p.onFoot=true;AirRoute.scan(l,d,retry);assert retry.hostile==null&&retry.task.equals("INVESTIGATE");
        retry.air=AirMission.read(retry.air.save());
        p.onFoot=false;d.clock+=100;AirRoute.scan(l,d,retry);assert retry.hostile!=null&&retry.air.searchUntil==0;
        retry.air.assigned=null;p.onFoot=true;AirRoute.scan(l,d,retry);d.clock+=201;AirRoute.scan(l,d,retry);
        assert retry.task.equals("RETURN")&&retry.hostile==null;
        setup();pac.pacRepairAt=9000;p=new ServerPlayer(l,10);
        base.missing=4095;tick();assert alive()==0;
        base.missing=0;tick();assert alive()==2;
        for(int dir=0;dir<8;dir++)for(int ang=0;ang<8;ang++)for(int alt:new int[]{0,115,400}){
            var test=new CampaignUnit(UUID.randomUUID(),d.allocate(),2,0,CampaignKind.FIGHTER,base.start());
            test.air=new AirMission();test.home=base.start();test.air.runway=base.axis();
            test.air.entry=test.pos=test.home.add(-460+199*Math.cos(ang*Math.PI/4),alt,199*Math.sin(ang*Math.PI/4));
            test.air.tangent=new Vec3(Math.cos(dir*Math.PI/4),0,Math.sin(dir*Math.PI/4));
            test.air.touchdown=260;test.air.landingTick=1;
            for(int i=0;i<AirRoute.STOP;i++){
                AirRoute.land(l,d,test);
                assert test.vel.length()<=150&&test.pos.y>=test.home.y-5.001;
            }
            assert test.vel.lengthSqr()==0;
        }
        System.out.println("PASS 192 runway approaches, saved descent, parking and wingman exclusion");
        for(boolean airborne:new boolean[]{false,true}){
            setup();CampaignCitySiege.air=airborne;d.config.set("bomber_cap",4);
            var zone=new SiegeZone(0,"A",400,600,65);
            d.air.take(l,d,4,0,zone);tick();int count=airborne?4:3;assert alive()==count;
            var old=d.air.save();d.air.take(l,d,4,0,zone);assert d.air.save().equals(old);
            for(var u:d.units.values()){u.air.airborneAt=d.clock;u.pos=new Vec3(400,220,600);}
            tick();for(var u:d.units.values())if(u.air.role==AirMission.BOMBS)assert u.air.approached;
            for(int i=0;i<11;i++)tick();
            assert d.units.values().stream().filter(u->u.task.equals("EGRESS")).count()==3;
            for(int i=0;i<31;i++)tick();
            assert alive()==(airborne?1:0);
            d.air.finish(l,d,4);CampaignCitySiege.won=true;tick();
            assert d.units.values().stream().noneMatch(u->u.alive()&&!u.task.equals("RETURN"));
        }
        setup();
        d.config.set("bomber_cap",4);var z=new SiegeZone(0,"A",400,600,65);
        d.air.take(l,d,4,0,z);d.air.suspend(l,d,4);tick();assert alive()==0;
        d.air.take(l,d,4,0,z);tick();assert alive()==0;
        d.air.finish(l,d,4);d.air.take(l,d,4,0,z);tick();assert alive()>=3;
        for(var u:d.units.values()){u.air.airborneAt=d.clock;u.pos=new Vec3(850,220,600);u.vel=new Vec3(-60,0,0);}
        tick();
        for(var u:d.units.values())if(u.air.role==AirMission.BOMBS){
            assert u.task.equals("RAID");u.vel=new Vec3(60,0,0);
        }
        tick();
        for(var u:d.units.values())if(u.air.role==AirMission.BOMBS)assert u.task.equals("EGRESS");
        setup();CampaignCityData.instance.state[0]=3;d.pacTestNode=pac.id;
        p=new ServerPlayer(l,100);tick();assert alive()==0;
        pac.pacRepairAt=d.clock+10000;
        d.pacTestAir=true;tick();assert alive()==0;
        d.pacTestAir=false;CampaignCityBuild.covered=true;tick();assert alive()==0;
        d.air.take(l,d,4,0,z);d.pacTestAir=true;tick();
        assert alive()==2&&base.stock[2]==6;
        assert d.units.values().stream().allMatch(u->u.air.fighter());
        assert pac.pacRepairAt>d.clock;
        System.out.println("PASS replay: 30 pilots, local outage, search, cue, retention, death, border, return, runway, city, airborne, egress");
    }
}
"""
def run():
    cp=os.pathsep.join([str(Path(i).resolve()) for i in sys.argv[2:]]+[Path(sys.argv[1]).read_text().strip()])
    with tempfile.TemporaryDirectory() as td:
        out=Path(td)
        for name in ("AirMission","AirRoute","AirRules","AirBase","AirCommand","NodeSortie","NodeResponse","CampaignNode"):
            text=(SRC/(name+".java")).read_text(encoding="utf8")
            text=text.replace("CampaignRuntime.observer(", "Inputs.observer(").replace("CampaignRuntime.near(", "Inputs.near(")
            text=text.replace("CampaignGepardGun.campaignSide(","Inputs.campaignSide(").replace("Airspace.assess(","Inputs.assess(")
            text=text.replace("d.encounters.agl(p.getUUID())", "p.pos.y")
            if name=="NodeResponse":
                # The synthetic server owns the actual CampaignSavedData; no MC DataStorage or VS world.
                text=text.replace("CampaignSavedData.get(l)", "l.campaign")
            excluded=("import net.minecraft.server.level.", "import com.yourname.radaraddon.deadlystrike.DsHooks;")
            (out/(name+".java")).write_text("\n".join(s for s in text.splitlines() if not s.startswith(excluded)),encoding="utf8")
        (out/"RunAirport.java").write_text(JAVA,encoding="utf8")
        subprocess.run(["javac","-J-XX:ActiveProcessorCount=1","-J-Xmx192m","-proc:none","-encoding","UTF-8","-cp",cp,"-d",td,*map(str,out.glob("*.java"))],cwd=td,check=True)
        subprocess.run(["java","-ea","-XX:ActiveProcessorCount=1","-Xmx256m","-cp",td+os.pathsep+cp,"com.yourname.radaraddon.campaign.RunAirport"],cwd=td,check=True)
if __name__=="__main__":run()
