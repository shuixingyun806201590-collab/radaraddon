package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import net.minecraft.nbt.*;
import java.util.*;

public final class RegionSaveChecks {
    public static void main(String[] args) {
        UUID owner=UUID.randomUUID(),guest=UUID.randomUUID();
        RegionTask task=new RegionTask(UUID.randomUUID(),owner,"team",new RegionGoal(50,-61,1,3),0);
        task.joined.add(guest); task.mask=5; task.priority=2; task.stage=7; task.round=431; task.iff=999;
        task.recent.add(17); task.recent.add(21); task.selected.add("F1");
        task.active.put("F1",new Assignment(task.goal,true,"wait"));
        task.queue.add(new RegionGoal(11,27,-1,-1));
        task.queue.add(new RegionGoal(-90,212,-1,-1).enter());
        task.queue.add(new RegionGoal(751,20,-1,-1).rapid(UUID.randomUUID()));
        ListTag list=RegionPlanData.save(Map.of(task.id,task));
        Map<UUID,RegionTask> loaded=new LinkedHashMap<>();
        list.add(list.getCompound(0).copy());
        RegionPlanData.load(list,loaded);
        RegionTask t=loaded.get(task.id);
        if(loaded.size()!=1 || t==null || !t.goal.equals(task.goal) || !t.team.equals("team") ||
           t.mask!=5 || t.priority!=2 || t.iff!=999 || t.stage!=7 || t.round!=431 || !t.leader.equals(owner) ||
           !t.joined.equals(task.joined) || !List.copyOf(t.recent).equals(List.of(17,21)) ||
           !List.copyOf(t.queue).equals(List.copyOf(task.queue)) || !t.reselect || !t.selected.isEmpty() ||
           !t.active.isEmpty() || t.version<=task.version)throw new AssertionError("saved plans");
        System.out.println("PASS real NBT round trip, consent, selection lock, stale revision, deduplication");
    }
}
