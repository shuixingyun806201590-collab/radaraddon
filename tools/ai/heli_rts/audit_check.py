"""Run production roster selection, debt persistence and remote-fire code with small world doubles."""
from pathlib import Path
import tempfile,subprocess
root=Path(__file__).resolve().parents[3]
src=root/"src/main/java/com/yourname/radaraddon"
r=src/"radionet"
def code(p):return p.read_text(encoding='utf8')
def extract(file,start,end):
    s=code(file)
    return s[s.index(start):s.index(end,s.index(start))]

with tempfile.TemporaryDirectory() as d:
    tmp=Path(d)
    def add(name,text):(tmp/(name+'.java')).write_text(text,encoding='utf8')
    add('Level','package net.minecraft.world.level; public class Level {}')
    add('ResourceKey','package net.minecraft.resources; public class ResourceKey<T> {}')
    add("Vec3","package net.minecraft.world.phys; public class Vec3 {public static Vec3 ZERO=new Vec3();}")
    add("ServerLevel",'''package net.minecraft.server.level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
public class ServerLevel {
    public final ResourceKey<Level> key=new ResourceKey<>();
    public ResourceKey<Level> dimension(){return key;}
}''')
    add('Tag','package net.minecraft.nbt; public interface Tag {int TAG_COMPOUND=10;}')
    add('ListTag','package net.minecraft.nbt; public class ListTag extends java.util.ArrayList<CompoundTag> {public CompoundTag getCompound(int i){return get(i);}}')
    add('CompoundTag','''package net.minecraft.nbt;import java.util.*;
public class CompoundTag extends HashMap<String,Object>{
    public void putInt(String k,int v){put(k,v);} public int getInt(String k){return (int)getOrDefault(k,0);}
    public void putLong(String k,long v){put(k,v);} public long getLong(String k){return (long)getOrDefault(k,0L);}
    public void putBoolean(String k,boolean v){put(k,v);} public boolean getBoolean(String k){return (boolean)getOrDefault(k,false);}
    public void putUUID(String k,UUID v){put(k,v);} public UUID getUUID(String k){return (UUID)get(k);}
    public boolean hasUUID(String k){return get(k) instanceof UUID;}
    public void putString(String k,String v){put(k,v);} public String getString(String k){return (String)get(k);}
    public CompoundTag getCompound(String k){return (CompoundTag)get(k);}
    public Set<String> getAllKeys(){return keySet();}
    public ListTag getList(String k,int i){return (ListTag)getOrDefault(k,new ListTag());}
    public CompoundTag copy(){var c=new CompoundTag();c.putAll(this);return c;}
}''')
    add('SavedData','''package net.minecraft.world.level.saveddata;
public abstract class SavedData { public void setDirty(){} public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t); }''')
    ledger=r/'AirSupportLedger.java'
    add('AirSupportLedger',code(ledger).replace(extract(ledger,'    public static AirSupportLedger get','    public static AirSupportLedger load'),''))
    lookup=extract(r/'AirSupportOps.java','    public static AirSupportSortie ownedBy','    // -----').replace('@Nullable','').replace('com.yourname.radaraddon.campaign.AirTaxi.aboard(player,s)','player.cabin==s')
    debit=extract(src/'ai/tac/HeliPilot.java','    public boolean remoteReady','    public boolean needsRepair')
    add('AuditChecks','''package com.yourname.radaraddon.radionet;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import com.yourname.radaraddon.campaign.soldier.RemoteBattle;

class HeliPlanner {static final int KIND_AGM=1,KIND_TV=2,KIND_KH=3,KIND_RK=4;}
class HeliMission {static final int STATION=0;}
class HeliRack {int side=1,type=1;}
class Pilot {
    Pilot stores=this,support=this,mission=this,combat=this;
    boolean dead,setup,hold,initialized=true,lift;
    int state,gun=8,side,rockets,shotsAgm,gunRounds,agm=1;
    long shipId=1;Object body=this,focus,target,tracked;
    boolean transport(){return lift;}boolean canStrike(){return true;}
    int rounds(int t){return 0;}
    HeliRack next(int t,int s,long id){return t==1 && agm>0?new HeliRack():null;}
    boolean consume(HeliRack r){return agm-->0;}
''' +debit+'''
}
class ServerPlayer {
    UUID id=UUID.randomUUID();ServerLevel level=new ServerLevel();AirSupportSortie cabin;
    UUID getUUID(){return id;}ServerLevel serverLevel(){return level;}
}
public class AuditChecks {
    static Map<Long,AirSupportSortie> SORTIES=new LinkedHashMap<>();
    static ServerPlayer p=new ServerPlayer();
''' +lookup+'''
    static AirSupportSortie add(String model,boolean roster){
        long id=SORTIES.size()+1;
        var s=new AirSupportSortie(id,p.id,"",p.level.key,18,model,"","",null,0,0,800);
        s.shipId=2020+id;s.state=AirSupportSortie.LOITER;
        if(roster){s.logisticsModel=model;s.logisticsUnit=UUID.randomUUID();}
        SORTIES.put(id,s);return s;
    }
    static void volley(Pilot p,int type,boolean expect,boolean live){
        var z=new int[0];
        var blue=new RemoteBattle("R1",UUID.randomUUID(),RemoteBattle.HELI,true,0,0,0,true,0,z,z)
            .flightStore(t->p.remoteShot(t.type!=RemoteBattle.FOOT));
        var red=new RemoteBattle("S2",null,type,live,0,0,122,false,0,z,z);
        blue.objective(0,122);
        RemoteBattle.resolve(List.of(blue,red));
        assert blue.fired==expect && (red.loss>0)==expect && (!red.credit.isEmpty())==expect;
    }
    public static void main(String[] args){
        var gun=add("rseji",true);var lift=add("ch53-lift",true);
        assert ownedBy(p.id)==null && transport(p)==lift && activeOnNet(p.level.key,18)==0;
        var radio=add("ch53-lift",false);
        assert transport(p)==radio && ownedBy(p.id)==radio && activeOnNet(p.level.key,18)==1;
        p.cabin=lift;assert transport(p)==lift && ownedBy(p.id)==radio;
        System.out.println("PASS roster order, radio capacity and cabin priority");
        for(int mode=0;mode<3;mode++){
            gun.state=mode;
            var d=new AirSupportDebt(Map.of("round",12),true,4163);
            var book=new AirSupportLedger();book.handoffs.put(gun.logisticsUnit,d.save(gun));
            var loaded=AirSupportLedger.load(book.save(new CompoundTag()));loaded.restartSweep();
            var recovered=AirSupportDebt.pending(p.level,loaded.handoffs.get(gun.logisticsUnit));
            assert recovered.purged && recovered.suspending && recovered.owner.equals(p.id);
            assert recovered.shipId==gun.shipId && recovered.debt.equals(d) && recovered.logisticsUnit.equals(gun.logisticsUnit);
            assert (recovered.state==AirSupportSortie.SPAWNING)==(mode==0);
        }
        System.out.println("PASS ammunition, repair, paid tick and identity survive restart sweep");
        gun.state=1;
        assert gun.launchRetry("rseji")==gun.id && gun.launchRetry("ch53")==0 && !gun.receiptOnly();
        gun.proof=UUID.randomUUID();gun.proofPos=101;gun.crewAtSave=true;
        gun.reviewCost=new AirSupportDebt(Map.of("rocket",9),true,4200);
        var book=new AirSupportLedger();
        for(int retry=0;retry<4;retry++){
            book.reviews.put(gun.logisticsUnit,AirSupportDebt.review(gun));
            book=AirSupportLedger.load(book.save(new CompoundTag()));book.restartSweep();
            var review=AirSupportDebt.review(p.level,book.reviews.get(gun.logisticsUnit));
            assert book.reviews.size()==1 && book.handoffs.isEmpty();
            assert !review.receiptOnly() && review.launchRetry("rseji")==0;
            assert review.crewAtSave && review.proof.equals(gun.proof) && review.proofPos==101;
            assert review.suspending && review.recovering && !review.purged && review.debt==null;
            assert review.reviewCost.equals(gun.reviewCost) && review.owner.equals(gun.owner);
            assert review.shipId==gun.shipId && review.id==gun.id && review.logisticsUnit.equals(gun.logisticsUnit);
            gun=review;
        }
        book.handoffs.put(gun.logisticsUnit,gun.reviewCost.save(gun));
        book=AirSupportLedger.load(book.save(new CompoundTag()));book.restartSweep();
        assert book.reviews.isEmpty() && book.handoffs.size()==1;
        var receipt=AirSupportDebt.pending(p.level,book.handoffs.get(gun.logisticsUnit));
        assert receipt.receiptOnly() && receipt.launchRetry("rseji")==0;
        receipt.purged=false;
        assert !receipt.receiptOnly();
        System.out.println("PASS unremoved occupancy, four reloads, duplicate suppression, receipt precedence");
        var h=new Pilot();
        for(int i=1;i<=4;i++){h.state=i;volley(h,1,false,false);}
        h.state=0;h.hold=true;volley(h,1,false,false);
        h.hold=false;h.focus=h;volley(h,1,false,false);h.focus=null;
        h.lift=true;volley(h,1,false,false);h.lift=false;
        volley(h,1,false,true);
        assert h.gun==8 && h.agm==1;
        volley(h,0,true,false);assert h.gun==0 && h.gunRounds==8;
        volley(h,0,false,false);assert h.agm==1;
        volley(h,1,true,false);assert h.agm==0 && h.shotsAgm==1;
        volley(h,1,false,false);
        System.out.println("PASS live exclusion, hold, service, transport, focus, gun, armor and exhaustion");
    }
}''')
    files=[r/(n+'.java') for n in ['AirSupportSortie','AirSupportFuel','AirSupportDebt','AirSupportLedgerEntry']]
    files+=[src/'campaign/soldier'/(n+'.java') for n in ['RemoteBattle','RemoteRules','SoldierKind','SoldierPose']]
    subprocess.run(['javac','-J-Xmx128m','-J-XX:ActiveProcessorCount=1','-proc:none','-encoding','UTF-8','-d',tmp,*files,*tmp.glob('*.java')],check=True)
    subprocess.run(['java','-Xmx64m','-XX:ActiveProcessorCount=1','-ea','-cp',tmp,'com.yourname.radaraddon.radionet.AuditChecks'],check=True)
