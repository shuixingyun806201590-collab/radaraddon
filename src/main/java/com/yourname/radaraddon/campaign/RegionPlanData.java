package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import net.minecraft.nbt.*;

import java.util.UUID;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/** Durable intent only. Runtime IDs, world references, waiting clocks and assignments never cross a load. */
final class RegionPlanData {
    private RegionPlanData() {}

    static CompoundTag point(RegionGoal g) {
        CompoundTag tag=new CompoundTag();
        tag.putInt("x",g.x()); tag.putInt("z",g.z());
        if(g.fast())tag.putUUID("fastBatch",g.batch());
        if(g.building())tag.putBoolean("house",true);
        if(g.line()){tag.putInt("sx",g.stepX());tag.putInt("sz",g.stepZ());}
        tag.putInt("town",g.town()); tag.putInt("sector",g.sector());
        return tag;
    }

    static RegionGoal point(CompoundTag tag) {
        return new RegionGoal(tag.getInt("x"),tag.getInt("z"),tag.getInt("town"),tag.getInt("sector"),tag.getInt("sx"),tag.getInt("sz"),
            tag.hasUUID("fastBatch")?tag.getUUID("fastBatch"):null,tag.getBoolean("house"));
    }

    static CompoundTag describe(RegionTask t) {
        CompoundTag tag=point(t.goal);
        tag.putUUID("id",t.id);
        tag.putUUID("leader",t.leader);
        tag.putInt("order",t.order); tag.putLong("version",t.version);
        tag.putInt("priority",t.priority); tag.putInt("mask",t.mask);
        tag.putInt("stage",t.stage); tag.putString("phase",t.phase);
        tag.putInt("size",t.active.size()); tag.putInt("players",t.joined.size());
        ListTag queue=new ListTag();
        var modes=t.modes.iterator();
        for(RegionGoal g:t.queue){
            CompoundTag node=point(g);
            node.putInt("order",modes.hasNext()?modes.next():t.order);
            queue.add(node);
        }
        tag.put("queue",queue);
        return tag;
    }

    static ListTag save(Map<UUID,RegionTask> plans) {
        ListTag list=new ListTag();
        for(RegionTask t:plans.values()) {
            CompoundTag tag=describe(t);
            if(t.completedAdvance)tag.putBoolean("completedAdvance",true);
            tag.putString("team",t.team); tag.putInt("iff",t.iff);
            tag.putLong("round",t.round);
            tag.putIntArray("recent",t.recent.stream().mapToInt(i->i).toArray());
            // Explicit runtime selections cannot safely be mapped to different units after a restart.
            tag.putBoolean("reselect",t.reselect || !t.selected.isEmpty() || !t.routes.isEmpty());
            ListTag joined=new ListTag();
            for(UUID id:t.joined)joined.add(NbtUtils.createUUID(id));
            tag.put("joined",joined);
            list.add(tag);
        }
        return list;
    }

    static void load(ListTag list,Map<UUID,RegionTask> plans) {
        Set<UUID> owners=new HashSet<>();
        for(Tag row:list) {
            CompoundTag tag=(CompoundTag)row;
            if(!tag.hasUUID("id") || !tag.hasUUID("leader") || tag.getString("team").isBlank())continue;
            UUID leader=tag.getUUID("leader");
            if(plans.containsKey(tag.getUUID("id")) || !owners.add(leader))continue;
            RegionTask t=new RegionTask(tag.getUUID("id"),leader,tag.getString("team"),point(tag),
                Math.max(0,Math.min(3,tag.getInt("order"))));
            t.completedAdvance=t.order==RegionTask.HOLD && tag.getBoolean("completedAdvance");
            t.version=tag.getLong("version")+1; t.iff=tag.getInt("iff");
            t.priority=Math.max(0,Math.min(2,tag.getInt("priority")));
            t.mask=tag.getInt("mask") & Participant.ALL;
            t.stage=tag.getInt("stage"); t.round=tag.getLong("round");
            t.reselect=tag.getBoolean("reselect");
            for(int i:tag.getIntArray("recent"))if(t.recent.size()<3)t.recent.add(i);
            for(Tag entry:tag.getList("joined",Tag.TAG_INT_ARRAY)) {
                if(((IntArrayTag)entry).size()!=4 || t.joined.size()>=16)continue;
                UUID id=NbtUtils.loadUUID(entry);
                if(owners.add(id))t.joined.add(id);
            }
            for(Tag g:tag.getList("queue",Tag.TAG_COMPOUND))
                if(t.queue.size()<RegionTask.MAX_QUEUE)t.queue.add(point((CompoundTag)g));
            plans.put(t.id,t);
        }
    }
}
