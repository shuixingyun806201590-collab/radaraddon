package com.yourname.radaraddon.radionet;

import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Frozen on successful hull removal; retained through a delayed roster acknowledgement. */
record AirSupportDebt(Map<String,Integer> ammo, boolean repair, long paidUntil) {
    CompoundTag save(AirSupportSortie s){
        var t=new CompoundTag();
        t.putUUID("owner",s.owner);t.putUUID("unit",s.logisticsUnit);t.putString("model",s.logisticsModel);
        t.putLong("ship",s.shipId);t.putLong("sortie",s.id);
        t.putBoolean("unconfirmed",s.state==AirSupportSortie.SPAWNING && s.replacementTick==0);
        t.putBoolean("repair",repair);t.putLong("paid",paidUntil);
        var a=new CompoundTag();ammo.forEach(a::putInt);t.put("ammo",a);
        return t;
    }
    static AirSupportSortie pending(ServerLevel l,CompoundTag t){
        var a=t.getCompound("ammo");
        var cost=new java.util.HashMap<String,Integer>();
        for(String key:a.getAllKeys())if(a.getInt(key)>0)cost.put(key,a.getInt(key));
        var s=new AirSupportSortie(t.getLong("sortie"),t.getUUID("owner"),"",l.dimension(),0,
                "debt","","",Vec3.ZERO,0,0,0);
        s.logisticsModel=t.getString("model");s.logisticsUnit=t.getUUID("unit");s.shipId=t.getLong("ship");
        s.purged=s.suspending=true;
        s.state=t.getBoolean("unconfirmed")?AirSupportSortie.SPAWNING:AirSupportSortie.RTB;
        s.debt=new AirSupportDebt(Map.copyOf(cost),t.getBoolean("repair"),t.getLong("paid"));
        return s;
    }
}
