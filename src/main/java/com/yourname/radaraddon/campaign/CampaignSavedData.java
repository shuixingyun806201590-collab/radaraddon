package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

public final class CampaignSavedData extends SavedData {
    public static final long PREFIX=0x4341000000000000L;
    public boolean enabled=true,paused,initialized;
    public long clock,nextId=1,nextSpawn;
    public final CampaignConfig config=new CampaignConfig();
    public final List<CampaignRegion> regions=new ArrayList<>();
    public final Map<Integer,CampaignNode> nodes=new LinkedHashMap<>();
    public final Map<UUID,CampaignUnit> units=new LinkedHashMap<>();
    public final Map<Long,CampaignUnit> contacts=new HashMap<>();
    public final Map<UUID,CompoundTag> rewards=new LinkedHashMap<>();
    public final Map<UUID,Map<Long,CompoundTag>> intel=new HashMap<>();
    public final Map<UUID,Long> impacts=new HashMap<>();
    public final Map<UUID,CompoundTag> shots=new LinkedHashMap<>();
    public final ListTag unread=new ListTag();
    public CampaignSavedData(){}
    public static CampaignSavedData get(ServerLevel l){return l.getDataStorage().computeIfAbsent(CampaignSavedData::load,CampaignSavedData::new,"radaraddon_campaign");}
    public long allocate(){if(nextId>=0x0000ffffffffffffL)throw new IllegalStateException("Campaign identities exhausted");return PREFIX|nextId++;}
    public void add(CampaignUnit u){if(!contactId(u.contact))throw new IllegalArgumentException("Invalid campaign identity");nextId=Math.max(nextId,(u.contact&0x0000ffffffffffffL)+1);units.put(u.id,u);contacts.put(u.contact,u);setDirty();}
    public static boolean contactId(long id){return (id&0xffff000000000000L)==PREFIX;}
    @Override public CompoundTag save(CompoundTag t){t.putInt("schema",1);t.putBoolean("enabled",enabled);t.putBoolean("paused",paused);t.putBoolean("initialized",initialized);t.putLong("clock",clock);t.putLong("nextId",nextId);t.putLong("nextSpawn",nextSpawn);t.put("config",config.save());
        ListTag rs=new ListTag();regions.forEach(r->rs.add(r.save()));t.put("regions",rs);ListTag ns=new ListTag();nodes.values().forEach(n->ns.add(n.save()));t.put("nodes",ns);
        ListTag us=new ListTag();units.values().forEach(u->us.add(u.save()));t.put("units",us);ListTag ws=new ListTag();rewards.forEach((id,value)->{CompoundTag w=value.copy();w.putUUID("id",id);ws.add(w);});t.put("rewards",ws);ListTag ss=new ListTag();shots.values().forEach(s->ss.add(s.copy()));t.put("shots",ss);ListTag intelligence=new ListTag();intel.forEach((player,known)->{CompoundTag record=new CompoundTag();record.putUUID("player",player);ListTag list=new ListTag();known.values().forEach(c->list.add(c.copy()));record.put("contacts",list);intelligence.add(record);});t.put("intel",intelligence);ListTag hitList=new ListTag();impacts.forEach((id,time)->{CompoundTag a=new CompoundTag();a.putUUID("id",id);a.putLong("time",time);hitList.add(a);});t.put("impacts",hitList);t.put("unread",unread.copy());return t;}
    public static CampaignSavedData load(CompoundTag t){CampaignSavedData d=new CampaignSavedData();if(t.getInt("schema")!=1){d.enabled=false;d.unread.add(t.copy());return d;}
        d.enabled=t.getBoolean("enabled");d.paused=t.getBoolean("paused");d.initialized=t.getBoolean("initialized");d.clock=t.getLong("clock");d.nextId=Math.max(1,t.getLong("nextId"));d.nextSpawn=t.getLong("nextSpawn");d.config.load(t.getCompound("config"));
        for(Tag a:t.getList("regions",Tag.TAG_COMPOUND))d.regions.add(CampaignRegion.load((CompoundTag)a));for(Tag a:t.getList("nodes",Tag.TAG_COMPOUND)){try{CampaignNode n=CampaignNode.load((CompoundTag)a);if(d.nodes.putIfAbsent(n.id,n)!=null)throw new IllegalArgumentException("duplicate node");}catch(RuntimeException bad){d.unread.add(a.copy());d.enabled=false;}}
        for(Tag a:t.getList("units",Tag.TAG_COMPOUND)){try{CampaignUnit u=CampaignUnit.load((CompoundTag)a);if(d.units.containsKey(u.id)||d.contacts.containsKey(u.contact))throw new IllegalArgumentException("duplicate");d.add(u);}catch(RuntimeException bad){d.unread.add(a.copy());}}
        for(Tag a:t.getList("rewards",Tag.TAG_COMPOUND)){CompoundTag w=(CompoundTag)a;if(w.hasUUID("id")&&w.hasUUID("player")&&w.getInt("money")>=0&&w.getInt("rp")>=0)d.rewards.putIfAbsent(w.getUUID("id"),w.copy());else{d.unread.add(w.copy());d.enabled=false;}}for(Tag a:t.getList("shots",Tag.TAG_COMPOUND)){CompoundTag s=(CompoundTag)a;if(s.hasUUID("id"))d.shots.putIfAbsent(s.getUUID("id"),s.copy());}for(Tag a:t.getList("intel",Tag.TAG_COMPOUND)){CompoundTag v=(CompoundTag)a;if(!v.hasUUID("player"))continue;Map<Long,CompoundTag> known=new LinkedHashMap<>();for(Tag c:v.getList("contacts",Tag.TAG_COMPOUND)){CompoundTag row=(CompoundTag)c;if(known.size()<1024)known.put(row.getLong("id"),row.copy());}d.intel.put(v.getUUID("player"),known);}
        for(Tag a:t.getList("impacts",Tag.TAG_COMPOUND)){CompoundTag v=(CompoundTag)a;if(v.hasUUID("id"))d.impacts.put(v.getUUID("id"),v.getLong("time"));}
        d.unread.addAll(t.getList("unread",Tag.TAG_COMPOUND));if(d.initialized&&d.regions.size()!=4)d.enabled=false;return d;}
}
