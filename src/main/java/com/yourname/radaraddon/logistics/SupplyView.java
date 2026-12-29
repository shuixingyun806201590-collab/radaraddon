package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** Owner-filtered, bounded copies. The factory channel owns all screens and network IDs. */
final class SupplyView {
    static CompoundTag base(ServerLevel l,SupplyPost p){
        CompoundTag t=new CompoundTag();
        t.putString("id",p.id.toString());t.putString("name",p.name());t.putLong("pos",p.anchor().asLong());
        Vec3 at=p.world(l);
        if(at!=null){t.putDouble("y",at.y);t.putInt("x",(int)Math.floor(at.x));t.putInt("z",(int)Math.floor(at.z));}
        boolean ready=at!=null&&PostSites.ready(l,p);
        boolean barracks=PostSites.hasBarracks(l,p);
        t.putBoolean("ready",ready);t.putBoolean("sea",p.sea());t.putBoolean("field",p.field);
        t.putBoolean("barracks",barracks);t.putBoolean("airport",p.airport!=null);
        t.putInt("materials",p.get(MATERIALS));t.putInt("fuel",p.get(FUEL));
        t.putString("reason",ready?"":at==null?"航母暂不可用":p.hp<=0?"核心受损":"请确认军营或机场区域");
        return t;
    }
    static CompoundTag bases(ServerPlayer player){
        CompoundTag t=new CompoundTag();ListTag bases=new ListTag();
        var l=player.serverLevel();
        if(PostSites.live(l))for(var p:SupplyBook.get(l).posts.values()){
            if(!p.field&&p.owner.equals(player.getUUID()))bases.add(base(l,p));
            if(bases.size()>=48)break;
        }
        t.put("bases",bases);return t;
    }
    static CompoundTag scope(ServerLevel l,SupplyPost p){
        CompoundTag t=new CompoundTag();Vec3 pt=p.world(l);
        if(pt==null)return t;
        t.putLong("core",p.anchor().asLong());t.putInt("radius",p.field?RADIUS:AIRFIELD);t.putBoolean("airport",p.airport!=null);
        t.putLong("anchor",p.anchor().asLong());t.putInt("zoneMask",ZonePlanner.mask(p));
        if(p.barracks!=null)t.putLong("camp",p.barracks.asLong());
        t.putDouble("worldX",pt.x);t.putDouble("worldZ",pt.z);t.put("areas",p.areas());return t;
    }
    static CompoundTag terminal(ServerLevel l,SupplyPost p,BlockPos pos){
        SupplyBook book=SupplyBook.get(l);CompoundTag t=base(l,p);
        t.merge(scope(l,p));t.putLong("core",pos.asLong());
        boolean road=p.road;
        if(!p.field)for(var out:book.posts.values())if(p.id.equals(out.rear)&&out.road){road=true;break;}
        t.putBoolean("road",road);t.putInt("hp",p.hp);t.putBoolean("lift",PostSites.liftReady(l,p));
        t.putInt("ammo",p.ammo());t.putInt("ammoMax",256);t.putInt("fuelMax",64);
        t.putInt("threshold",p.threshold);t.putBoolean("active",t.getBoolean("ready"));
        t.putString("vehicle",p.offer());t.putInt("vehiclePrice",price(p.offer()));
        t.putString("infantry",SquadTemplate.common(p.squadLot()).title);t.putInt("infantryPrice",2000);
        t.putInt("infantryCd",Supplies.remaining(l,p,false));t.putInt("vehicleCd",Supplies.remaining(l,p,true));
        var clock=FastCd.get(l);
        t.putBoolean("fastcd",clock.enabled());
        var rear=p.field?book.posts.get(p.rear):p;
        t.putBoolean("auto",rear!=null&&rear.auto);
        var pool=new ListTag();int trucks=0,helis=0,planes=0;
        if(rear!=null){
            for(var u:rear.pool.values())if(u.parked()&&!u.mercenary){
                if(u.model.equals("truck"))trucks++;
                if(u.model.equals("ch53"))helis++;
                if(u.model.equals("il76"))planes++;
            }
            t.putInt("needTruck",rear.deficits.getOrDefault("truck",0));t.putInt("needHeli",rear.deficits.getOrDefault("ch53",0));
        }
        t.putInt("truckPrice",price("truck"));t.putInt("heliPrice",price("ch53"));
        t.putInt("trucks",trucks);t.putInt("helis",helis);t.putInt("planes",planes);
        for(var u:p.pool.values()){
            var row=new CompoundTag();row.putString("id",u.id.toString());row.putString("model",u.model);
            String label=u.type()==0?SquadTemplate.common(u.roster.getInt("squadLot")).title:u.model;
            row.putString("name",label+(u.mercenary?" · 雇佣":""));
            row.putBoolean("deployed","ACTIVE".equals(u.state)||"RECALL".equals(u.state));
            row.putBoolean("home",u.parked());row.putString("state",u.state);row.putBoolean("mercenary",u.mercenary);
            long due=Supplies.airPending(u,p.id)?clock.deadline(u.roster.getLong("paidUntil"),REARM):u.readyAt(clock);
            row.putInt("remaining",(int)Math.max(0,(due-l.getGameTime()+19)/20));row.putInt("count",1);
            if("RECALL".equals(u.state)&&u.type()==0)FootRecovery.describe(l,p,u,row);
            if(p.sea())row.putBoolean("canLand",SeaLanding.available(p,u));
            UnitReadout.append(l,p,u,row);
            pool.add(row);
        }
        if(p.sea())t.putString("landingHint",SeaLanding.readiness(l,p));
        DepotOrders.manifest(book,p,t);
        t.put("pool",pool);ListTag targets=new ListTag(),cargo=new ListTag();
        Vec3 origin=p.world(l);
        for(var other:book.posts.values()){
            if(other!=p&&other.owner.equals(p.owner)){
                var target=base(l,other);
                if(!target.contains("x"))continue;
                if(!p.field&&origin!=null&&t.getBoolean("ready")&&target.getBoolean("ready")){
                    Vec3 dest=other.world(l);
                    target.putBoolean("direct",dest!=null&&direct(p.sea(),other.sea(),origin.distanceToSqr(dest)));
                    target.putBoolean("capacity",book.jobs.size()<MAX_JOBS);
                    target.putBoolean("air",p.lift()&&other.lift());
                }
                targets.add(target);
            }
            if(targets.size()>=MAX_SITES)break;
        }
        var keys=new java.util.LinkedHashSet<String>();
        keys.add(FUEL);keys.add(MATERIALS);keys.addAll(p.stock.keySet());
        for(var unit:p.pool.values())if("WAIT_STOCK".equals(unit.state))keys.addAll(unit.roster.getCompound("returnCost").getAllKeys());
        for(String k:keys){
            int v=p.get(k);
            var row=new CompoundTag();row.putString("id",k);row.putString("name",k.substring(k.indexOf(':')+1));row.putInt("count",v);
            row.putInt("nominal",nominal(k));row.putInt("storageCap",STOCK);
            row.putInt("max",STOCK);row.putInt("free",p.free(k));
            cargo.add(row);
        }
        t.put("targets",targets);t.put("cargo",cargo);return t;
    }
    static CompoundTag map(ServerPlayer player){
        var t=new CompoundTag();ServerLevel l=player.serverLevel();if(!PostSites.live(l))return t;
        var book=SupplyBook.get(l);ListTag zones=new ListTag(),routes=new ListTag(),fobs=new ListTag(),losses=new ListTag();
        for(FrontRegion region:LogisticFront.regions(l)){
            var row=new CompoundTag();row.putInt("x",region.x());row.putInt("z",region.z());
            row.putInt("supply",region.supply());row.putInt("radius",600);row.putInt("reserve",region.reserve());
            row.putInt("advance",region.advance());row.putInt("suppressed",region.suppressedSeconds());zones.add(row);
        }
        for(var p:book.posts.values()){
            if(!p.owner.equals(player.getUUID())||p.world(l)==null)continue;
            var row=base(l,p);row.putInt("radius",p.sea()?300:p.field?600:128);
            row.putInt("supply",row.getBoolean("ready")?p.health():0);row.putBoolean("road",p.road);fobs.add(row);
            if(p.field&&p.commissioned&&!p.road&&routes.size()<32){
                var source=book.posts.get(p.rear);
                if(source!=null&&source.world(l)!=null)routes.add(route(source.world(l),p.world(l),null,0,false,true));
            }
            if(fobs.size()>=64)break;
        }
        for(var o:book.jobs.values()){
            if(!player.getUUID().equals(o.owner))continue;
            var a=book.posts.get(o.from);var b=book.posts.get(o.to);
            if(a==null||a.world(l)==null)continue;
            var target=b==null?null:b.world(l);
            int n=o.returning?Math.max(0,Math.min(o.index+1,o.path.length)):o.path.length;
            var row=route(a.world(l),o.returning||target==null?o.position:target,o.path,n,
                o.mode.equals("ch53")||o.mode.equals("il76"),o.broken);
            row.putInt("x",(int)o.position.x);row.putInt("z",(int)o.position.z);
            row.putString("mode",o.mode);row.putBoolean("returning",o.returning);routes.add(row);
            if(routes.size()>=64)break;
        }
        for(var hit:book.losses)if(player.getUUID().equals(hit.getUUID("owner")))losses.add(hit.copy());
        t.put("zones",zones);t.put("routes",routes);t.put("fobs",fobs);t.put("losses",losses);return t;
    }
    private static CompoundTag route(Vec3 a,Vec3 b,long[] path,int length,boolean air,boolean broken){
        int n=Math.min(32,length);
        int[] points=new int[4+2*n];points[0]=(int)a.x;points[1]=(int)a.z;
        for(int i=0;i<n;i++){
            BlockPos p=BlockPos.of(path[i*(length-1)/Math.max(1,n-1)]);
            points[2+2*i]=p.getX();points[3+2*i]=p.getZ();
        }
        points[2+2*n]=(int)b.x;points[3+2*n]=(int)b.z;
        var t=new CompoundTag();t.putIntArray("points",points);t.putBoolean("air",air);t.putBoolean("broken",broken);return t;
    }
    private SupplyView(){}
}
