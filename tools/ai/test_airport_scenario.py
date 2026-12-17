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
class ServerLevel {
    Random random=new Random(17);
    List<ServerPlayer> people=new ArrayList<>();
    ServerLevel getServer(){return this;}
    ServerLevel getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){for(var p:people)if(p.id.equals(id))return p;return null;}
    ServerLevel getChunkSource(){return this;}
    net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return null;}
    List<ServerPlayer> players(){return people;}
    <T> List<T> getEntitiesOfClass(Class<T> c, net.minecraft.world.phys.AABB b,java.util.function.Predicate<T> p){return List.of();}
}
class ServerPlayer {
    UUID id=UUID.randomUUID(); ServerLevel level; Vec3 pos; boolean visible,dead,onFoot;long vehicle=1;
    ServerPlayer(ServerLevel l,int x){pos=new Vec3(x,200,100);level=l;l.people.add(this);}
    ServerLevel serverLevel(){return level;} boolean isAlive(){return !dead;} UUID getUUID(){return id;}
}
class CampaignIntel {
    static boolean exempt(CampaignSavedData d,ServerPlayer p){return false;}
    static long playerShip(ServerPlayer p){return p.onFoot?0:p.vehicle;}
    static boolean airborne(ServerLevel l,ServerPlayer p){return !p.onFoot;}
    static boolean enemySees(ServerLevel l,CampaignUnit u,ServerPlayer p,double r){return p.visible;}
    static Vec3 playerPos(ServerPlayer p){return p.pos;}
}
class CampaignCityData {
    static CampaignCityData instance=new CampaignCityData();
    int[] state={4},radius={500,0,0,0,120};long[] seed={1};
    static final int BUILT=4,BUILDING=3,UNDONE=5;
    static CampaignCityData get(ServerLevel l){return instance;}
    static int zoneOf(int town){return 0;}
}
class CampaignCityBuild {
    static boolean covered;
    static boolean background(CampaignCityData cd,int slot){return cd.state[slot]==3&&covered;}
    static CompletableFuture<CityPlan> replan(CampaignCityData d,int town){throw new AssertionError("unexpected plan");} }
class CampaignCitySiege {
    static boolean air,won;
    static boolean taken(ServerLevel l,int t){return won;}
    static SiegeSectors sectorsOf(int t){return null;}
    static int holder(int t,int s){return SiegeCapture.OURS;}
    static boolean airborne(ServerLevel l,int t){return air;}
    static boolean besieged(int t){return !won;}
    static boolean running(ServerLevel l,CampaignSavedData d,int t){return !won;}
}
class CampaignFront {
    static void vanish(ServerLevel l,CampaignSavedData d,CampaignUnit u){u.retired=true;}
    static void egress(CampaignUnit u){u.task="EGRESS";}
    static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
}
class CampaignRuntime {
    static CampaignUnit newUnit(CampaignSavedData d,CampaignNode n,CampaignKind k,Vec3 p){
        var u=new CampaignUnit(UUID.randomUUID(),d.allocate(),n.id,0,k,p);d.add(u);return u;
    }
    static double near(ServerLevel l,Vec3 p){return 4000;}
    static final String BOMBER_RAID="default:il-28bomb";
}
class AirDisplay {static void alert(ServerLevel l,CampaignSavedData d){}}
public class RunAirport {
    static CampaignSavedData d;static ServerLevel l;static CampaignNode pac;static AirBase base;
    static void setup(){
        d=new CampaignSavedData();l=new ServerLevel();d.clock=400;
        var r=new CampaignRegion();
        r.x=new double[]{-5000,5000,5000,-5000};r.z=new double[]{-5000,-5000,5000,5000};d.regions.add(r);
        pac=new CampaignNode();pac.id=2;pac.zone=0;pac.type="PAC";pac.pos=Vec3.ZERO;
        d.nodes.put(2,pac);base=new AirBase(0,1,-1000,70,1000,1,0,1000);
        d.air.record(d,base);
        CampaignCitySiege.won=false;
    }
    static void tick(){d.clock+=20;d.air.tick(l,d);}
    static int alive(){return (int)d.units.values().stream().filter(CampaignUnit::alive).count();}
    public static void main(String[]args){
        setup();
        var p=new ServerPlayer(l,100);
        tick();assert alive()==0;
        p.onFoot=true;pac.pacEmptyAt=d.clock;tick();assert alive()==0;
        p.onFoot=false;tick();assert alive()==2;
        for(int i=0;i<29;i++)new ServerPlayer(l,120+i);
        for(int i=0;i<60;i++)tick();
        assert alive()==2;
        var lead=d.units.values().iterator().next();
        lead.air.airborneAt=d.clock;
        lead.pos=new Vec3(500,200,300);
        AirRoute.scan(l,d,lead);assert lead.hostile==null;
        pac.pacEmptyAt=-1;p.pos=new Vec3(700,200,300);
        d.air.report(l,d,pac,p,p.pos);assert lead.hostile==null&&lead.air.area.equals(AirCommand.coarse(p.pos));
        p.visible=true;AirRoute.scan(l,d,lead);assert p.id.equals(lead.hostile);
        p.visible=false;p.pos=new Vec3(900,200,300);AirRoute.scan(l,d,lead);
        assert p.id.equals(lead.hostile)&&lead.lastKnown.equals(p.pos);
        p.dead=true;d.air.died(d,p.id);
        var other=l.people.get(1);other.visible=true;AirRoute.boundary(l,d,lead);
        assert other.id.equals(lead.hostile);
        other.pos=new Vec3(5100,200,300);AirRoute.boundary(l,d,lead);
        assert lead.task.equals("RETURN")&&lead.hostile==null;
        var wing=d.units.values().stream().filter(v->v!=lead).findFirst().orElseThrow();
        wing.air.airborneAt=d.clock;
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
        setup();p=new ServerPlayer(l,100);pac.pacEmptyAt=d.clock;tick();
        var retry=d.units.values().iterator().next();retry.air.airborneAt=d.clock;
        p.visible=true;AirRoute.scan(l,d,retry);assert retry.hostile!=null;
        p.onFoot=true;AirRoute.scan(l,d,retry);assert retry.hostile==null&&retry.task.equals("INVESTIGATE");
        retry.air=AirMission.read(retry.air.save());
        p.onFoot=false;d.clock+=100;AirRoute.scan(l,d,retry);assert retry.hostile!=null&&retry.air.searchUntil==0;
        p.onFoot=true;AirRoute.scan(l,d,retry);d.clock+=201;AirRoute.scan(l,d,retry);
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
            setup();CampaignCitySiege.air=airborne;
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
        var z=new SiegeZone(0,"A",400,600,65);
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
        pac.pacRepairAt=d.clock+10000;
        p=new ServerPlayer(l,100);tick();assert alive()==0;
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
        for name in ("AirMission","AirRoute","AirRules","AirBase","AirCommand"):
            text=(SRC/(name+".java")).read_text(encoding="utf8")
            (out/(name+".java")).write_text("\n".join(s for s in text.splitlines() if not s.startswith("import net.minecraft.server.level.")),encoding="utf8")
        (out/"RunAirport.java").write_text(JAVA,encoding="utf8")
        subprocess.run(["javac","-proc:none","-encoding","UTF-8","-cp",cp,"-d",td,*map(str,out.glob("*.java"))],cwd=td,check=True)
        subprocess.run(["java","-ea","-Xmx384m","-cp",td+os.pathsep+cp,"com.yourname.radaraddon.campaign.RunAirport"],cwd=td,check=True)
if __name__=="__main__":run()
