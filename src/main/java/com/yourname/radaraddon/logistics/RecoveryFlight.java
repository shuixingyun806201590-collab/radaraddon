package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LogisticRoads;
import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.logistics.lift.FreightKind;
import com.yourname.radaraddon.logistics.lift.FreightLift;
import com.yourname.radaraddon.logistics.lift.FreightStep;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** CH-53 freight with a reverse pickup. An assisting airfield gets its aircraft back after delivery. */
final class RecoveryFlight {
    private RecoveryFlight(){}
    private static final int PICKUP=0, DELIVERY=1, HOME=2;

    static boolean request(ServerLevel l,SupplyBook b,SupplyPost dest,SupplyUnit squad,CompoundTag ticket){
        Vec3 pickup=LogisticsRoster.position(ticket);
        if(pickup==null||!Double.isFinite(pickup.lengthSqr()))return false;
        var src=dest;
        var heli=DispatchRoutes.idle(src,"ch53",null);
        if(heli==null){
            double nearest=Double.POSITIVE_INFINITY;
            for(var post:b.posts.values()){
                if(post==dest||!post.owner.equals(dest.owner)||!post.airfield())continue;
                var free=DispatchRoutes.idle(post,"ch53",null);
                if(free==null)continue;
                var pad=PostSites.servicePad(l,post);
                if(pad==null)continue;
                double d=pad.distanceToSqr(pickup);
                if(d<nearest){src=post;heli=free;nearest=d;}
            }
        }
        if(heli==null||!RadioStock.available(heli,"ch53"))return false;
        Vec3 start=PostSites.servicePad(l,src);
        if(start==null||src.pool.get(heli.id)!=heli)return false;
        var o=new FreightOrder(UUID.randomUUID(),dest.owner,src.id,dest.id,"ch53",start);
        o.rescue=new CompoundTag();
        o.rescue.putUUID("unit",squad.id);
        o.rescue.putUUID("sortie",ticket.getUUID("sortie"));
        LogisticsRoster.position(o.rescue,pickup);
        o.carrier=heli;
        ticket.putUUID("flight",o.id);
        ticket.remove("stalledFlight");
        o.rescue.putLong("launched",l.getGameTime());
        ticket.putString("hint","CH-53 正在飞往集合点");
        src.pool.remove(heli.id);
        b.jobs.put(o.id,o);
        b.setDirty();
        return true;
    }

    static SupplyUnit payload(SupplyPost p,FreightOrder o){
        if(p==null||!p.id.equals(o.to)||!p.owner.equals(o.owner)
                ||!o.rescue.hasUUID("unit")||!o.rescue.hasUUID("sortie"))return null;
        var u=p.pool.get(o.rescue.getUUID("unit"));
        if(u==null||!FootRecovery.owned(p,u)||!"RECALL".equals(u.state))return null;
        var t=u.roster.getCompound(FootRecovery.KEY);
        return FootRecovery.virtual(t,u)&&o.rescue.getUUID("sortie").equals(t.getUUID("sortie"))
                &&t.hasUUID("flight")&&o.id.equals(t.getUUID("flight"))?u:null;
    }

    static void next(FreightOrder o,int phase){
        var previous=o.motion;
        o.motion=new CompoundTag();
        if(previous.contains("structureHp"))o.motion.putFloat("structureHp",previous.getFloat("structureHp"));
        o.leg=UUID.randomUUID();
        o.rescue.putInt("phase",phase);
        o.returning=phase!=PICKUP;
        o.broken=false;
        o.rescue.remove("paused");
    }

    static boolean canRelease(FreightOrder o,long now){
        if(o.motion.contains("structureHp") && !(o.motion.getFloat("structureHp")>0))return false;
        return o.rescue.contains("paused") && now-o.rescue.getLong("paused")>=FootRecovery.STALLED
                || now-o.rescue.getLong("launched")>=FootRecovery.TIMEOUT;
    }
    private static void failed(SupplyBook b,SupplyPost dest,SupplyUnit u,FreightOrder o,long now){
        if(u==null)return;
        if(o.rescue.getInt("phase")==DELIVERY){
            dest.pool.remove(u.id,u);
            b.loss(o.owner,o.position,now,u.model,dest.id);
        }else{
            var t=u.roster.getCompound(FootRecovery.KEY);
            t.remove("flight");
            t.putString("hint","接运中断 · 等待其他 CH-53");
        }
    }

    /** Same deck tracking, visibility, damage and airspeed as a standard helicopter shipment. */
    static boolean tick(ServerLevel l,SupplyBook b,FreightOrder o){
        SupplyPost src=b.posts.get(o.from),dest=b.posts.get(o.to);
        int phase=o.rescue.getInt("phase");
        var squad=phase==HOME?null:payload(dest,o);
        long now=l.getGameTime();
        if(src==null||!src.owner.equals(o.owner)||o.carrier==null||!"ch53".equals(o.carrier.model)){
            FreightLift.remove(l,o.leg);
            failed(b,dest,squad,o,now);
            b.loss(o.owner,o.position,now,o.mode,o.from);
            return true;
        }
        if(phase!=HOME&&squad==null){
            // A stale receipt can only return its own helicopter. Never match a newer deployment.
            o.rescue.putInt("phase",HOME);
            phase=HOME;
            o.returning=false;
            DispatchRoutes.recall(o,false);
        }
        if(o.arrived)return DispatchRoutes.dock(src,o);
        boolean offline=!src.airfield()||phase!=HOME && (!dest.sea()||!dest.airfield()||dest.barracks==null);
        if(phase==DELIVERY && o.rescue.getBoolean("docked")){
            if(now%20!=0)return false;
            if(!PostSites.carrierReady(l,dest,true)){
                squad.roster.getCompound(FootRecovery.KEY).putBoolean("stalledFlight",canRelease(o,now));
                return false;
            }
            return deliver(l,src,dest,squad,o);
        }
        Vec3 pickup=LogisticsRoster.position(o.rescue);
        Vec3 start=offline?o.position:phase==PICKUP?src.pad():phase==DELIVERY?pickup:
                dest!=null&&dest.airfield()?dest.pad():o.position;
        Vec3 goal=offline?o.position:phase==PICKUP?pickup:phase==DELIVERY?dest.pad():src.pad();
        FreightStep step=FreightLift.tick(l,o.leg,o.owner,FreightKind.HELICOPTER,o.motion,start,goal,true,offline?0:1.35);
        if(o.motion.contains("deckY"))o.position=step.position();
        o.broken=offline||o.motion.getBoolean("waitingForDock");
        if(step.destroyed()){
            failed(b,dest,squad,o,now);
            b.loss(o.owner,o.position,now,o.mode,src.id);
            src.deficits.merge(o.mode,1,Integer::sum);
            return true;
        }
        if(!o.broken&&!step.reached()&&!step.physical()&&o.motion.getFloat("structureHp")>0&&now>=o.nextThreat){
            o.nextThreat=now+100;
            int risk=LogisticRoads.threat(l,o.position);
            if(risk>0 && l.random.nextInt(1000)<risk*5)o.motion.putFloat("structureHp",0);
        }
        if(squad!=null && now%20==0)squad.roster.getCompound(FootRecovery.KEY).putBoolean("stalledFlight",canRelease(o,now));
        if(o.broken){
            if(!o.rescue.contains("paused"))o.rescue.putLong("paused",now);
            if(squad!=null)squad.roster.getCompound(FootRecovery.KEY).putString("hint","CH-53 等待甲板或停机坪恢复");
            return false;
        }
        o.rescue.remove("paused");
        if(!step.reached())return false;
        if(phase==PICKUP){
            var t=squad.roster.getCompound(FootRecovery.KEY);
            t.putString("hint","CH-53 已接人 · 正在回舰");
            next(o,DELIVERY);
            return false;
        }
        if(phase==DELIVERY){
            if(!PostSites.carrierReady(l,dest,true)){
                o.broken=true;
                o.rescue.putBoolean("docked",true);
                o.rescue.putLong("paused",now);
                squad.roster.getCompound(FootRecovery.KEY).putString("hint","回舰等待同舰军营");
                return false;
            }
            return deliver(l,src,dest,squad,o);
        }
        o.arrived=true;
        return DispatchRoutes.dock(src,o);
    }
    private static boolean deliver(ServerLevel l,SupplyPost src,SupplyPost dest,SupplyUnit squad,FreightOrder o){
        FootRecovery.receive(l,dest,squad,squad.roster.getCompound(FootRecovery.KEY));
        if(src!=dest){next(o,HOME);return false;}
        o.arrived=true;
        return DispatchRoutes.dock(src,o);
    }
}
