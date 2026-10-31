package com.yourname.radaraddon.campaign;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.registries.Registries;

/** Separate optional SavedData: no campaign/road schema change, no rebuild of destroyed scenery. */
public final class CampaignVillageData extends SavedData {
    public final Map<String,CampaignVillageSite> sites=new LinkedHashMap<>();
    public final Map<String,CampaignBatterySite> batteries=new LinkedHashMap<>();
    public final Map<Long,Integer> batteryHeadings=new LinkedHashMap<>();
    final java.util.Set<Long> owned=new java.util.HashSet<>();
    final Map<Long,net.minecraft.world.level.block.state.BlockState> paths=new java.util.HashMap<>();
    public static CampaignVillageData get(ServerLevel l){return l.getDataStorage().computeIfAbsent(t->load(l,t),CampaignVillageData::new,"radaraddon_campaign_villages");}
    static CampaignVillageData load(ServerLevel l,CompoundTag t){
        CampaignVillageData d=new CampaignVillageData();
        var blocks=l.holderLookup(Registries.BLOCK);
        for(Tag raw:t.getList("sites",Tag.TAG_COMPOUND)){
            CompoundTag s=(CompoundTag)raw;CampaignVillageSite p=new CampaignVillageSite();p.layoutRevision=Math.max(1,s.getInt("layoutRevision"));p.layoutSeed=s.getLong("layoutSeed");p.combinationKey=s.getString("combinationKey");p.clusterChosen=s.getBoolean("clusterChosen");p.clusterX=s.getInt("clusterX");p.clusterZ=s.getInt("clusterZ");p.clusterQuarter=s.getInt("clusterQuarter");p.node=s.getInt("node");p.anchor=s.getLong("anchor");p.type=s.getString("type");p.variant=s.getInt("variant");p.slot=s.getInt("slot");p.attempt=s.getInt("attempt");p.cursor=s.getInt("cursor");p.retry=s.getLong("retry");p.roadWait=s.getLong("roadWait");p.compacted=s.getBoolean("compacted");for(long pos:s.getLongArray("owned")){p.owned.add(pos);d.owned.add(pos);}
            for(Tag rr:s.getList("links",Tag.TAG_COMPOUND)){CompoundTag r=(CompoundTag)rr;p.links.add(new CampaignVillageLink(BlockPos.of(r.getLong("door")),r.getInt("facing")));}
            for(Tag rr:s.getList("writes",Tag.TAG_COMPOUND)){CompoundTag r=(CompoundTag)rr;p.writes.add(new CampaignVillageWrite(BlockPos.of(r.getLong("p")),NbtUtils.readBlockState(blocks,r.getCompound("before")),NbtUtils.readBlockState(blocks,r.getCompound("after")),r.getBoolean("path")));}
            p.cursor=Math.max(0,Math.min(p.cursor,p.writes.size()));for(int i=0;i<p.cursor;i++){CampaignVillageWrite w=p.writes.get(i);if(w.path()&&p.owned.contains(w.pos().asLong()))d.paths.put(w.pos().asLong(),w.placed());}d.sites.put(s.getString("key"),p);
        }
        for(Tag raw:t.getList("batteryHeadings",Tag.TAG_COMPOUND)){CompoundTag h=(CompoundTag)raw;int q=h.getInt("quarter");if(q>=0&&q<4)d.batteryHeadings.put(h.getLong("contact"),q);}
        for(Tag raw:t.getList("batteries",Tag.TAG_COMPOUND)){
            CompoundTag s=(CompoundTag)raw;CampaignBatterySite p=new CampaignBatterySite();p.node=s.getInt("node");p.anchor=s.getLong("anchor");p.root=s.getLong("root");p.kind=s.getString("kind");p.quarter=s.getInt("quarter");p.cursor=s.getInt("cursor");p.retry=s.getLong("retry");p.complete=s.getBoolean("complete");
            for(long pos:s.getLongArray("owned")){p.owned.add(pos);d.owned.add(pos);}
            for(Tag rr:s.getList("writes",Tag.TAG_COMPOUND)){CompoundTag r=(CompoundTag)rr;p.writes.add(new CampaignVillageWrite(BlockPos.of(r.getLong("p")),NbtUtils.readBlockState(blocks,r.getCompound("before")),NbtUtils.readBlockState(blocks,r.getCompound("after")),false));}
            p.cursor=Math.max(0,Math.min(p.cursor,p.writes.size()));d.batteries.put(s.getString("key"),p);
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t){
        t.putInt("schema",1);ListTag sitesTag=new ListTag();
        sites.forEach((key,p)->{CompoundTag s=new CompoundTag();s.putString("key",key);s.putInt("layoutRevision",p.layoutRevision);if(p.layoutRevision>=3){s.putLong("layoutSeed",p.layoutSeed);s.putString("combinationKey",p.combinationKey);s.putBoolean("clusterChosen",p.clusterChosen);s.putInt("clusterX",p.clusterX);s.putInt("clusterZ",p.clusterZ);s.putInt("clusterQuarter",p.clusterQuarter);}s.putInt("node",p.node);s.putLong("anchor",p.anchor);s.putString("type",p.type);s.putInt("variant",p.variant);s.putInt("slot",p.slot);s.putInt("attempt",p.attempt);s.putInt("cursor",p.cursor);s.putLong("retry",p.retry);s.putLong("roadWait",p.roadWait);s.putBoolean("compacted",p.compacted);s.putLongArray("owned",p.owned.stream().mapToLong(Long::longValue).toArray());ListTag writes=new ListTag();
            for(CampaignVillageWrite w:p.writes){CompoundTag r=new CompoundTag();r.putLong("p",w.pos().asLong());r.put("before",NbtUtils.writeBlockState(w.expected()));r.put("after",NbtUtils.writeBlockState(w.placed()));r.putBoolean("path",w.path());writes.add(r);}s.put("writes",writes);ListTag links=new ListTag();for(CampaignVillageLink link:p.links){CompoundTag r=new CompoundTag();r.putLong("door",link.door().asLong());r.putInt("facing",link.facing());links.add(r);}s.put("links",links);sitesTag.add(s);});t.put("sites",sitesTag);
        ListTag batteriesTag=new ListTag();batteries.forEach((key,p)->{CompoundTag s=new CompoundTag();s.putString("key",key);s.putInt("node",p.node);s.putLong("anchor",p.anchor);s.putLong("root",p.root);s.putString("kind",p.kind);s.putInt("quarter",p.quarter);s.putInt("cursor",p.cursor);s.putLong("retry",p.retry);s.putBoolean("complete",p.complete);s.putLongArray("owned",p.owned.stream().mapToLong(Long::longValue).toArray());ListTag writes=new ListTag();
            for(CampaignVillageWrite w:p.writes){CompoundTag r=new CompoundTag();r.putLong("p",w.pos().asLong());r.put("before",NbtUtils.writeBlockState(w.expected()));r.put("after",NbtUtils.writeBlockState(w.placed()));writes.add(r);}s.put("writes",writes);batteriesTag.add(s);});t.put("batteries",batteriesTag);ListTag headings=new ListTag();batteryHeadings.forEach((id,q)->{CompoundTag h=new CompoundTag();h.putLong("contact",id);h.putInt("quarter",q);headings.add(h);});t.put("batteryHeadings",headings);return t;
    }
}
