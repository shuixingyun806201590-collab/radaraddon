package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** This record follows the unit, not its spawn location or its disposable VS ship id. */
final class SupplyUnit {
    final UUID id;
    final String model;
    final boolean mercenary;
    final CompoundTag roster;
    String state="PARK";
    long readyAt;
    Vec3 target=Vec3.ZERO;
    boolean stay=true;
    SupplyUnit(String model,boolean mercenary){
        this.id=UUID.randomUUID();this.model=model;this.mercenary=mercenary;roster=new CompoundTag();
    }
    SupplyUnit(CompoundTag t){
        id=t.getUUID("id");model=t.getString("model");mercenary=t.getBoolean("merc");roster=t.getCompound("roster");
        state=t.getString("state");readyAt=t.getLong("readyAt");stay=t.getBoolean("stay");
        target=new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
    }
    int type(){return SupplyRules.group(model);}
    boolean parked(){return state.equals("PARK");}
    CompoundTag save(){
        var t=new CompoundTag();t.putUUID("id",id);t.putString("model",model);t.putBoolean("merc",mercenary);
        t.put("roster",roster.copy());t.putString("state",state);t.putLong("readyAt",readyAt);t.putBoolean("stay",stay);
        t.putDouble("x",target.x);t.putDouble("y",target.y);t.putDouble("z",target.z);return t;
    }
}
