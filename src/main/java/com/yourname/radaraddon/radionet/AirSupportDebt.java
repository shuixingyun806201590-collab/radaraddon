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
    static CompoundTag review(AirSupportSortie s){
        var t=(s.reviewCost==null?new AirSupportDebt(Map.of(),false,0):s.reviewCost).save(s);
        t.putBoolean("snapshot",s.reviewCost!=null);
        t.putString("team",s.team);t.putString("key",s.key);t.putString("blueprint",s.blueprint);
        t.putInt("driver",s.driver);t.putInt("iff",s.iff);
        t.putLong("previous",s.previousShip);t.putBoolean("crew",s.crewAtSave);
        if(s.proof!=null){t.putUUID("proof",s.proof);t.putLong("at",s.proofPos);}
        return t;
    }
    static AirSupportSortie review(ServerLevel l,CompoundTag t){
        var held=pending(l,t);
        var s=new AirSupportSortie(held.id,t.getInt("driver"),held.owner,"",l.dimension(),t.getInt("iff"),
                t.getString("blueprint"),t.getString("key"),t.getString("team"),Vec3.ZERO,0,0,0);
        s.logisticsUnit=held.logisticsUnit;s.logisticsModel=held.logisticsModel;s.shipId=held.shipId;
        s.recovering=s.suspending=true;s.state=held.state;
        s.reviewCost=t.getBoolean("snapshot")?held.debt:null;
        s.previousShip=t.getLong("previous");s.crewAtSave=t.getBoolean("crew");
        if(t.hasUUID("proof")){s.proof=t.getUUID("proof");s.proofPos=t.getLong("at");}
        return s;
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
