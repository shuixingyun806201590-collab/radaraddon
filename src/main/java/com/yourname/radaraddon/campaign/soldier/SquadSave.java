package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Redundant member copies allow chunks to load in any order. Radio orders never enter this tag. */
final class SquadSave {
    static void store(FriendlySoldier s,CompoundTag tag){
        if(s.owner==null || s.postGroup!=null)return;
        if(s.squadData==null){
            if(id(s)!=null)tag.put("SquadLife",s.savedMind.copy());
            return;
        }
        var mind=s.squadData.mind;
        var t=new CompoundTag();
        long now=s.level().getGameTime();
        mind.stress.tick(now);
        t.putUUID("Id",mind.identity);
        t.putUUID("Owner",s.owner);
        t.putBoolean("Para",s.paratrooper());
        t.putInt("Slot",s.member);
        t.putString("Profile",mind.profile.name());
        t.putLong("At",now);
        t.putLongArray("Stress",mind.stress.save());
        tag.put("SquadLife",t);
    }
    static UUID id(FriendlySoldier s){
        CompoundTag t=s.savedMind;
        if(t==null || s.postGroup!=null || !t.hasUUID("Id") || !t.hasUUID("Owner")
                || !t.getUUID("Owner").equals(s.owner) || s.paratrooper()!=t.getBoolean("Para"))return null;
        return t.getUUID("Id");
    }
    static int slot(FriendlySoldier s,FriendlySoldier[] row,int fallback){
        if(id(s)==null || !s.savedMind.contains("Slot"))return fallback;
        int i=s.savedMind.getInt("Slot");
        return i>=0 && i<row.length && row[i]==null?i:fallback;
    }
    static void apply(FriendlySoldier s,SquadMind m){
        UUID key=id(s);
        if(key==null)return;
        var t=s.savedMind;
        long at=t.getLong("At"),now=s.level().getGameTime();
        if(m.restoredAt==Long.MIN_VALUE)m.identity=key;
        if(at<0 || at>now || at<=m.restoredAt || at<m.stress.lastEvent())return;
        m.restoredAt=at;
        m.profile=SquadProfile.seeded(key);
        for(var p:SquadProfile.values())if(p.name().equals(t.getString("Profile")))m.profile=p;
        m.stress.restore(t.getLongArray("Stress"),now);
    }
}
