package com.yourname.radaraddon.logistics;

import java.util.UUID;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.logistics.lift.FreightRoad;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

final class FreightOrder {
    final UUID id,owner,from,to;
    final String mode;
    String item="";
    int amount,index;
    long[] path=new long[0];
    SupplyUnit carrier,unit;
    CompoundTag motion=new CompoundTag();
    // A rescue points to one locked survivor record at the owning base, never a second unit copy.
    CompoundTag rescue;
    boolean broken,returning,arrived,autoDeploy;
    final FreightRoad road = new FreightRoad();
    Vec3 position;
    long nextThreat;
    UUID leg;
    FreightOrder(UUID id,UUID owner,UUID from,UUID to,String mode,Vec3 position){
        this.id=id;this.owner=owner;this.from=from;this.to=to;this.mode=mode;this.position=position;this.leg=id;
    }
    CompoundTag save(){
        CompoundTag t=new CompoundTag();
        t.putUUID("id",id);t.putUUID("owner",owner);t.putUUID("from",from);t.putUUID("to",to);t.putUUID("leg",leg);
        t.putString("mode",mode);t.putString("item",item);t.putInt("amount",amount);t.putInt("index",index);
        t.putLongArray("path",path.clone());t.putBoolean("broken",broken);t.putBoolean("returning",returning);
        t.putBoolean("autoDeploy",autoDeploy);t.putBoolean("arrived",arrived);t.putInt("roadCursor",road.cursor);t.putInt("blockedAt",road.blocked);
        if(carrier!=null)t.put("carrier",carrier.save());
        if(unit!=null)t.put("unit",unit.save());
        t.put("motion",motion.copy());t.putLong("nextThreat",nextThreat);
        if(rescue!=null)t.put("rescue",rescue.copy());
        CampaignUnit.vector(t,"p",position);return t;
    }
    static FreightOrder load(CompoundTag t){
        FreightOrder order=new FreightOrder(t.getUUID("id"),t.getUUID("owner"),t.getUUID("from"),t.getUUID("to"),t.getString("mode"),CampaignUnit.vector(t,"p"));
        order.item=t.getString("item");order.amount=t.getInt("amount");order.leg=t.getUUID("leg");
        order.path=t.getLongArray("path");order.index=Math.max(0,Math.min(t.getInt("index"),Math.max(0,order.path.length-1)));
        order.broken=t.getBoolean("broken");order.returning=t.getBoolean("returning");
        order.arrived=t.getBoolean("arrived");order.autoDeploy=t.getBoolean("autoDeploy");
        if(t.contains("roadCursor"))order.road.cursor=t.getInt("roadCursor");
        if(t.contains("blockedAt"))order.road.blocked=t.getInt("blockedAt");
        if(t.contains("carrier"))order.carrier=new SupplyUnit(t.getCompound("carrier"));
        if(t.contains("unit"))order.unit=new SupplyUnit(t.getCompound("unit"));
        if(t.contains("rescue",10))order.rescue=t.getCompound("rescue");
        order.motion=t.getCompound("motion");order.nextThreat=t.getLong("nextThreat");return order;
    }
}
