package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Separate additive save; unknown/bad records are preserved, never replaced by healthy trucks. */
public final class CampaignConvoyData extends SavedData {
    public final List<CampaignConvoy> convoys=new ArrayList<>();
    private final ListTag unread=new ListTag();
    private CompoundTag foreign;
    public boolean readOnly(){return foreign!=null;}
    public static CampaignConvoyData get(ServerLevel l){return l.getDataStorage().computeIfAbsent(CampaignConvoyData::load,CampaignConvoyData::new,"radaraddon_campaign_convoys");}
    @Override public CompoundTag save(CompoundTag t){if(foreign!=null)return foreign.copy();t.putInt("schema",1);ListTag list=unread.copy();for(var c:convoys)list.add(c.save());t.put("convoys",list);return t;}
    public static CampaignConvoyData load(CompoundTag t){
        CampaignConvoyData d=new CampaignConvoyData();
        if(t.getInt("schema")!=1){d.foreign=t.copy();return d;}
        for(Tag a:t.getList("convoys",10))try{if(t.getInt("schema")!=1||d.convoys.size()>=2)throw new IllegalArgumentException("Unsupported convoy save");d.convoys.add(CampaignConvoy.load((CompoundTag)a));}
        catch(RuntimeException e){d.unread.add(a.copy());com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Convoy record preserved without spawning: {}",e.toString());}
        return d;
    }
}
