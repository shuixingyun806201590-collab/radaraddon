package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.radionet.AirSupportOps;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Only the flight controller can confirm destruction or an unmanned, purged hull.
 * The physical hull may change mid-service. Its debit belongs to the permanent unit. */
final class AirReceipts {
    private AirReceipts(){}

    static boolean flying(SupplyUnit u){
        return u!=null && u.type()==2 && (u.state.equals("ACTIVE") || u.state.equals("RECALL"));
    }
    static AirSlot verified(ServerLevel l,UUID owner,UUID unit,long shipId){
        if(!PostSites.live(l)||!l.getServer().isSameThread()||owner==null||unit==null||shipId<=0)return null;
        var book=SupplyBook.get(l);
        if(book.locked()||AirSupportOps.hull(l,owner,unit)!=shipId)return null;
        AirSlot slot=AirSlot.find(book,owner,unit);
        if(slot==null)return null;
        long bound=slot.pool().get(unit).roster.getLong("airHull");
        // A live controller can still close a pre-upgrade sortie. Recovery from disk
        // requires the exact stored hull and never takes this compatibility path.
        return bound==0||bound==shipId?slot:null;
    }
    static boolean accept(AirSlot post,SupplyUnit u,long ship,String model,boolean pending,long until,Map<String,Integer> due){
        if(u==null||!u.model.equals(model)||ship<=0||until<0||due==null||post.pool().get(u.id)!=u)return false;
        // A crash may save the roster before the flight ledger drops its handoff.
        // Acknowledge the already settled receipt without restoring the old debt.
        var previous=u.roster.getCompound("handoff");
        var ticket=new CompoundTag();
        ticket.putLong("ship",ship);
        ticket.putLong("sortie",u.roster.getLong("sortie"));
        ticket.putLong("until",until);
        ticket.putBoolean("pending",pending);
        var cost=new CompoundTag();
        due.forEach(cost::putInt);
        ticket.put("cost",cost);
        if(!flying(u))return previous.equals(ticket);
        if(!suspend(post,u,pending,until,due))return false;
        u.roster.put("handoff",ticket);
        return true;
    }
    static boolean unfulfilled(SupplyUnit u,long pending){
        if(!flying(u)||pending<=0)return false;
        var receipt=u.roster.getCompound("lastReceipt");
        return receipt.getLong("until")>0&&pending>=receipt.getLong("until")
                &&receipt.getLong("sortie")==u.roster.getLong("sortie");
    }
    static void record(SupplyUnit unit,UUID order,UUID destination,long until,Map<String,Integer> charged){
        var receipt=new CompoundTag();
        receipt.putUUID("order",order);
        receipt.putUUID("destination",destination);
        receipt.putLong("sortie",unit.roster.getLong("sortie"));
        receipt.putLong("until",until);
        var paid=new CompoundTag();
        charged.forEach(paid::putInt);
        receipt.put("charged",paid);
        unit.roster.put("lastReceipt",receipt);
    }
    static boolean suspend(AirSlot post,SupplyUnit u,boolean pending,long until,Map<String,Integer> due){
        if(!flying(u)||post.pool().get(u.id)!=u||until<0)return false;
        boolean prepaid=until>0;
        int fuel=due.getOrDefault(SupplyRules.FUEL,0);
        if(pending&&(prepaid||!due.isEmpty()))return false;
        if(!pending&&fuel!=(prepaid?0:1))return false;
        if(prepaid){
            var receipt=u.roster.getCompound("lastReceipt");
            long paid=receipt.getLong("until");
            if(paid==0)paid=u.roster.getLong("paidUntil");
            if(paid<=0||receipt.getLong("sortie")!=u.roster.getLong("sortie")&&!receipt.isEmpty())return false;
            until=Math.max(until,paid);
        }
        u.stay=true;
        u.ready(until,SupplyRules.REARM);
        u.roster.remove("paidBase");
        u.roster.remove("paidUntil");
        u.roster.remove("absent");
        u.roster.remove("returnBase");
        u.roster.remove("returnCost");
        u.roster.remove("returnPrepaid");
        if(pending)u.state="PARK";
        else if(due.isEmpty())u.state="REARM";
        else{
            var debt=new CompoundTag();
            due.forEach(debt::putInt);
            u.roster.put("returnCost",debt);
            u.roster.putUUID("returnBase",post.id());
            u.roster.putBoolean("returnPrepaid",prepaid);
            u.state="WAIT_STOCK";
        }
        return true;
    }
}
