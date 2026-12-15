package com.yourname.radaraddon.ai.coordination;

import java.util.*;

public final class RegionTask {
    public static final int ADVANCE=0, HOLD=1, GATHER=2, RETURN=3;
    public static final int MAX_QUEUE=12, MAX_GROUPS=8;
    public final UUID id, leader;
    public final String team;
    public final Set<UUID> joined = new LinkedHashSet<>();
    public final Deque<RegionGoal> queue = new ArrayDeque<>();
    public final Deque<Integer> recent = new ArrayDeque<>();
    public final Set<String> selected = new HashSet<>();
    public final Map<String,Assignment> active = new LinkedHashMap<>();
    final Map<String,Double> best = new HashMap<>();
    final Map<String,Long> progress = new HashMap<>(), waiting = new HashMap<>(), blocked = new HashMap<>();
    public final Map<String,String> flightState=new HashMap<>();
    public final Set<String> settled=new HashSet<>();
    public double flightBearing=Double.NaN;
    public RegionGoal goal;
    public int order, mask=Participant.ALL, priority=1, stage;
    public long version=1, round;
    public int rosterHash, iff;
    public final Map<String,String> exits=new LinkedHashMap<>();
    public String phase="编组";
    public boolean dirty=true, reselect;

    public RegionTask(UUID id, UUID leader, String team, RegionGoal goal, int order) {
        this.id=id; this.leader=leader; this.team=team; this.goal=goal; this.order=order;
        if(leader!=null) joined.add(leader);
    }

    public void move(RegionGoal next,int mode) {
        goal=next; order=mode; stage++; phase="转移";
        flightState.clear();settled.clear();flightBearing=Double.NaN;
        best.clear(); progress.clear(); waiting.clear(); blocked.clear();
        dirty=true; version++;
    }
    public boolean append(RegionGoal next) {
        if(order!=ADVANCE || queue.size()>=MAX_QUEUE || next.equals(queue.isEmpty()?goal:queue.peekLast()))return false;
        queue.addLast(next);
        return true;
    }

    /** Consume at most one step; the game's capture state is authoritative for towns. */
    public boolean complete(boolean arrived,boolean captured,java.util.function.Supplier<RegionGoal> adjacent) {
        if(!arrived || leader==null || order!=ADVANCE)return false;
        if(goal.sector()>=0 && !captured){phase="等待区域归属";return false;}
        RegionGoal next=queue.pollFirst();
        if(next==null && goal.sector()>=0)next=adjacent.get();
        if(next==null){order=HOLD;version++;phase="驻留";}
        else move(next,ADVANCE);
        return true;
    }

    public boolean needsUpdate(long now) {
        return dirty || blocked.values().stream().anyMatch(expiry -> expiry<=now);
    }
    public void release(String k, String reason) {
        exits.put(k,reason);
        if(exits.size()>MAX_GROUPS)exits.remove(exits.keySet().iterator().next());
        release(k);
    }
    public void release(String k) {
        flightState.remove(k);settled.remove(k);active.remove(k); best.remove(k); progress.remove(k); waiting.remove(k); dirty=true;
    }
    public boolean permits(Participant u) {
        return !reselect && (mask & u.type())!=0 && (selected.isEmpty() || selected.contains(u.key()))
            && (leader==null ? u.owner()==null && goal.town()==u.town() : joined.contains(u.owner()));
    }
}
