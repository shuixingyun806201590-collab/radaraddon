package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Exercise the same survivor transition used by park, including partial casualties. */
public final class RadioSurvivorCheck {
    public static void main(String[] args) {
        var state=new CompoundTag();
        var lease=UUID.randomUUID();
        state.putUUID("lease",lease);
        state.putUUID("radioInfantryLease",lease);
        var people=new ListTag();
        var survivor=new CompoundTag();
        var id=UUID.randomUUID();
        survivor.putUUID("UUID",id);
        survivor.putInt("role74",7);
        survivor.putFloat("Health",4F);
        people.add(survivor);
        LogisticsRosterFoot.storeMembers(state,people,false);
        if(state.getList("resting",10).getCompound(0).getFloat("Health")!=4F)throw new AssertionError("free healing");
        LogisticsRosterFoot.storeMembers(state,people,true);
        var returned=state.copy().getList("resting",10);
        var only=returned.getCompound(0);
        if(returned.size()!=1||!id.equals(only.getUUID("UUID"))||only.getInt("role74")!=7
                ||only.getFloat("Health")!=20F)throw new AssertionError("radio survivor replaced");
        state.putUUID("lease",UUID.randomUUID());
        LogisticsRosterFoot.storeMembers(state,people,true);
        if(state.contains("resting"))throw new AssertionError("unrelated service changed");
        var shore=new CompoundTag();
        shore.putUUID("lease",state.getUUID("lease"));
        state.put("seaPickup",shore);
        survivor.putFloat("Health",3F);
        LogisticsRosterFoot.storeMembers(state,people,true);
        var landing=state.getList("resting",10);
        if(landing.size()!=1||!id.equals(landing.getCompound(0).getUUID("UUID"))
                ||landing.getCompound(0).getFloat("Health")!=20F)throw new AssertionError("shore survivor replaced");
        System.out.println("RadioSurvivorCheck 4 passed");
    }
}
