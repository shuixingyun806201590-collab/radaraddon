package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

final class SupplyPost {
    final UUID id,owner;
    final boolean field;
    BlockPos barracks,airport,core;
    long ship;
    final Set<Long> containers=new LinkedHashSet<>();
    final SupplyZone[] zone=new SupplyZone[5];
    final Map<String,Integer> stock=new LinkedHashMap<>();
    final Map<UUID,SupplyUnit> pool=new LinkedHashMap<>();
    int hp=100,threshold=40;
    boolean auto,commissioned,road;
    long nextOffer, nextInfantry;
    int infantryCycle, automatic;
    long nextLanding;
    int landingAttempt;
    int cycle;
    final Map<String,Integer> deficits=new HashMap<>();
    UUID rear;
    long nextScan;
    SupplyPost(UUID id,UUID owner,boolean field){
        this.id=id;this.owner=owner;this.field=field;
    }
    boolean sea(){return ship>0;}
    BlockPos anchor(){return field?core:airport!=null?airport:barracks;}
    boolean contains(BlockPos pos){return pos.equals(core)||pos.equals(airport)||pos.equals(barracks);}
    boolean rearReady(){
        return SupplyRules.accept(field,sea(),barracks!=null,airport!=null,zone[4]!=null);
    }
    boolean built(){
        for(int i=0;i<4;i++)if(zone[i]==null)return false;
        return true;
    }
    boolean online(){return hp>0 && (field?core!=null:rearReady());}
    boolean airfield(){return online() && (field?zone[0]!=null:airport!=null&&zone[4]!=null);}
    boolean lift(){return online() && (airfield()||zone[0]!=null);}
    Vec3 liftPad(){return airfield()?pad():zone[0].landing();}
    Vec3 pad(){return zone[field?0:4].landing();}
    Vec3 point(int kind){
        if(kind==2&&airfield())return pad();
        if(kind<2&&zone[kind==0?3:2]!=null)return zone[kind==0?3:2].landing();
        if(field)return Vec3.atBottomCenterOf(core.above(2));
        return Vec3.atBottomCenterOf((barracks!=null?barracks:airport).above());
    }
    Vec3 world(ServerLevel l,Vec3 p){
        if(!sea())return p;
        Object s=VsPhysics.shipById(l,ship);
        return s==null?null:VsPhysics.pointToWorld(s,p,false);
    }
    Vec3 world(ServerLevel l){return world(l,Vec3.atCenterOf(anchor()));}
    String name(){return (field?"前线 FOB ":sea()?(barracks!=null?"航母军营 ":"航母机场 "):(barracks!=null?"陆基军营 ":"陆基机场 "))+id.toString().substring(0,6);}
    String offer(){
        return OFFERS[lot(airfield()?OFFERS.length:OFFERS.length-1,id.getMostSignificantBits(),cycle)];
    }
    int squadLot(){return lot(8,id.getLeastSignificantBits(),infantryCycle);}
    private int lot(int count,long seed,int cycle){
        // Deterministic shuffled lots survive reconnects, restarts and multiple viewers.
        var random=new Random(seed ^ Math.floorDiv(cycle,count)*0x9E3779B97F4A7C15L);
        int[] draw=new int[count];
        for(int i=0;i<count;i++){
            int swap=random.nextInt(i+1);
            draw[i]=draw[swap];draw[swap]=i;
        }
        return draw[Math.floorMod(cycle,count)];
    }
    int get(String item){return stock.getOrDefault(item,0);}
    int ammo(){
        int count=0;
        for(var e:stock.entrySet())if(!e.getKey().equals(MATERIALS)&&!e.getKey().equals(FUEL))count+=e.getValue();
        return count;
    }
    int health(){
        int fuel=Math.min(100,get(FUEL)*100/64);
        int munitions=Math.min(100,ammo()*100/256);
        return Math.min(hp,(fuel+munitions)/2);
    }
    int free(String key){return stock.size()>=MAX_CARGO&&!stock.containsKey(key)?0:STOCK-get(key);}
    boolean add(String item,int n){
        if(n<=0||free(item)<n)return false;
        stock.merge(item,n,Integer::sum);return true;
    }
    boolean pay(Map<String,Integer> cost){
        if(cost.entrySet().stream().anyMatch(e->e.getValue()<=0||get(e.getKey())<e.getValue()))return false;
        cost.forEach((k,v)->{int remain=get(k)-v;if(remain==0)stock.remove(k);else stock.put(k,remain);});
        return true;
    }
    int count(int group){
        int used=0;for(var u:pool.values())if(u.type()==group)used++;return used;
    }
    ListTag areas(){
        ListTag list=new ListTag();
        for(int i=0;i<5;i++)if(zone[i]!=null){ var area=zone[i].tag(i);area.putBoolean("automatic",(automatic&(1<<i))!=0);list.add(area); }
        return list;
    }
    CompoundTag save(){
        CompoundTag t=new CompoundTag();t.putUUID("id",id);t.putUUID("owner",owner);t.putBoolean("field",field);
        if(barracks!=null)t.putLong("barracks",barracks.asLong());
        if(airport!=null)t.putLong("airport",airport.asLong());
        if(core!=null)t.putLong("core",core.asLong());
        t.putLongArray("containers",containers.stream().mapToLong(Long::longValue).toArray());
        t.putLong("ship",ship);t.put("areas",areas());t.putInt("hp",hp);t.putInt("threshold",threshold);
        t.putBoolean("auto",auto);t.putBoolean("commissioned",commissioned);
        if(rear!=null)t.putUUID("rear",rear);
        t.putLong("offer",nextOffer);t.putLong("infantryOffer",nextInfantry);
        t.putInt("infantryCycle",infantryCycle);t.putInt("automatic",automatic);t.putInt("cycle",cycle);
        if(nextLanding>0)t.putLong("nextLanding",nextLanding);
        var cargo=new CompoundTag();stock.forEach(cargo::putInt);t.put("cargo",cargo);
        var need=new CompoundTag();deficits.forEach(need::putInt);t.put("deficits",need);
        var units=new ListTag();pool.values().forEach(u->units.add(u.save()));t.put("units",units);
        return t;
    }
    static SupplyPost load(CompoundTag t){
        SupplyPost p=new SupplyPost(t.getUUID("id"),t.getUUID("owner"),t.getBoolean("field"));
        if(t.contains("barracks"))p.barracks=BlockPos.of(t.getLong("barracks"));
        if(t.contains("airport"))p.airport=BlockPos.of(t.getLong("airport"));
        if(t.contains("core"))p.core=BlockPos.of(t.getLong("core"));
        for(long key:t.getLongArray("containers"))if(p.containers.size()<32)p.containers.add(key);
        p.ship=t.getLong("ship");p.hp=Math.max(0,Math.min(100,t.getInt("hp")));
        p.threshold=Math.max(0,Math.min(100,t.getInt("threshold")));
        p.auto=t.getBoolean("auto");p.commissioned=t.getBoolean("commissioned");p.nextOffer=t.getLong("offer");
        p.nextInfantry=t.getLong("infantryOffer");p.automatic=t.getInt("automatic")&31;
        if(!t.contains("infantryOffer")){
            // A legacy shared deadline may be eight hours away. Never lengthen the old wait.
            long now=System.currentTimeMillis();
            p.nextInfantry=Math.min(p.nextOffer,now+INFANTRY_SECONDS*1000L);
            p.nextOffer=Math.min(p.nextOffer,now+VEHICLE_SECONDS*1000L);
        }
        p.infantryCycle=t.getInt(t.contains("infantryCycle")?"infantryCycle":"cycle");
        if(t.contains("nextLanding"))p.nextLanding=Math.max(0L,t.getLong("nextLanding"));
        if(t.hasUUID("rear"))p.rear=t.getUUID("rear");p.cycle=t.getInt("cycle");
        for(Tag e:t.getList("areas",Tag.TAG_COMPOUND)){
            CompoundTag a=(CompoundTag)e;int i=a.getInt("type");
            if(i<0||i>=5)continue;
            var zone=SupplyZone.of(BlockPos.of(a.getLong("a")),BlockPos.of(a.getLong("b")));
            if(zone.fits(i))p.zone[i]=zone;
        }
        CompoundTag cargo=t.getCompound("cargo");
        for(String item:cargo.getAllKeys())p.add(item,cargo.getInt(item));
        CompoundTag need=t.getCompound("deficits");
        for(String item:need.getAllKeys())if(need.getInt(item)>0)p.deficits.put(item,need.getInt(item));
        for(Tag tag:t.getList("units",Tag.TAG_COMPOUND)){
            var u=new SupplyUnit((CompoundTag)tag);p.pool.put(u.id,u);
        }
        return p;
    }
}
