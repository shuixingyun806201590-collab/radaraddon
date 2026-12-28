package com.yourname.radaraddon.logistics;

import java.util.Map;
import java.util.UUID;

/** A flight receipt can reach a new host before landing, or while no base exists.
 * This view has no inventory and never makes a destroyed post available for dispatch. */
record AirSlot(UUID id, Map<UUID,SupplyUnit> pool) {
    AirSlot(SupplyPost p){this(p.id,p.pool);}

    static AirSlot find(SupplyBook book,UUID owner,UUID unit){
        for(var p:book.posts.values())
            if(owner.equals(p.owner)&&p.pool.containsKey(unit))return new AirSlot(p);
        var u=book.stranded.get(unit);
        if(!valid(u)||!owner.equals(u.roster.getUUID("owner")))return null;
        return new AirSlot(u.roster.getUUID("lostPad"),book.stranded);
    }
    static SupplyUnit match(SupplyBook b,UUID owner,UUID unit,long sortie,long ship,String model){
        if(b.locked()||owner==null||unit==null||sortie<=0||ship<=0||model==null)return null;
        var slot=find(b,owner,unit);
        var u=slot==null?null:slot.pool.get(unit);
        if(!AirReceipts.flying(u)||!unit.equals(u.id)||!u.model.equals(model))return null;
        return u.roster.getLong("sortie")==sortie&&u.roster.getLong("airHull")==ship?u:null;
    }
    static boolean replace(SupplyBook b,UUID owner,UUID unit,long sortie,long oldShip,long newShip,String model){
        if(oldShip<=0||newShip<=0||oldShip==newShip)return false;
        SupplyUnit u=match(b,owner,unit,sortie,oldShip,model);
        if(u==null){
            var retry=match(b,owner,unit,sortie,newShip,model);
            return retry!=null&&retry.roster.getLong("priorHull")==oldShip;
        }
        u.roster.putLong("priorHull",oldShip);
        u.roster.putLong("airHull",newShip);
        b.setDirty();
        return true;
    }
    static boolean valid(SupplyUnit u){
        if(u==null||u.type()!=2||!u.roster.hasUUID("owner")||!u.roster.hasUUID("lostPad")
                ||!u.roster.hasUUID("airUnit")||!u.id.equals(u.roster.getUUID("airUnit"))
                ||u.roster.getLong("sortie")<=0||u.roster.getLong("sortie")!=u.roster.getLong("diversion"))return false;
        return AirReceipts.flying(u)||u.state.equals("WAIT_STOCK")||u.state.equals("REARM")||u.parked();
    }
    static void evacuate(SupplyBook b,SupplyPost from,SupplyUnit u){
        if(!AirReceipts.flying(u)||from.pool.get(u.id)!=u)return;
        var t=u.roster;
        if(!valid(u)){
            t.putUUID("lostPad",from.id);
            t.putLong("diversion",t.getLong("sortie"));
            t.putUUID("owner",from.owner);
            t.putUUID("airUnit",u.id);
        }
        Supplies.airDenied(u);
        u.stay=true;
        b.stranded.put(u.id,u);
        b.setDirty();
    }
    static void adopt(SupplyPost dest,SupplyUnit u){
        if(u.state.equals("WAIT_STOCK"))u.roster.putUUID("returnBase",dest.id);
        dest.pool.put(u.id,u);
    }
    boolean accepts(SupplyBook b,SupplyUnit u,UUID base){
        if(pool.get(u.id)!=u)return false;
        if(base==null||id.equals(base))return true;
        return !b.posts.containsKey(base)&&valid(u)&&base.equals(u.roster.getUUID("lostPad"));
    }
    static void clear(SupplyUnit u){
        u.roster.remove("priorHull");
        u.roster.remove("lostPad");u.roster.remove("diversion");
        u.roster.remove("owner");u.roster.remove("airUnit");
    }
}
