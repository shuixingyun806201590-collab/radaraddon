package com.yourname.radaraddon.ai.coordination;

import java.util.*;

/** Deterministic, bounded group selection and progress barriers. No world or pathfinder calls. */
public final class TeamPlanner {
    private TeamPlanner() {}
    private static final int LIMIT=48;
    private static double score(RegionTask t,Participant u) {
        double eta=t.goal.distance(u.x(),u.z())/u.speed();
        return (u.real()?2:1) + Math.min(6,u.size())*.22 + 4/(1+eta/45)
            + (t.active.containsKey(u.key())?6:0);
    }

    public static void form(RegionTask t, Collection<Participant> pool, Set<String> busy, long now) {
        List<Participant> choices=new ArrayList<>();
        t.blocked.entrySet().removeIf(e->e.getValue()<=now);
        for(Participant u:pool) {
            if(!u.available() || !t.permits(u) || busy.contains(u.key()) || t.blocked.containsKey(u.key())) continue;
            choices.add(u);
        }
        choices.sort(Comparator.<Participant>comparingDouble(u->-score(t,u)).thenComparing(Participant::key));
        // Retain incumbents and at least one candidate per enabled category across the search cap.
        int all=0;
        List<Participant> candidates=new ArrayList<>();
        for(Participant u:choices) {
            if((all&u.type())==0 || t.active.containsKey(u.key()) || t.selected.contains(u.key()))candidates.add(u);
            all|=u.type();
        }
        for(Participant u:choices) {
            if(candidates.size()>=LIMIT)break;
            if(!candidates.contains(u))candidates.add(u);
        }
        choices=candidates;
        Set<String> pick=new LinkedHashSet<>();
        int kinds=0;
        for(Participant u:choices) if(t.active.containsKey(u.key()) || t.selected.contains(u.key())) {
            int needed=Integer.bitCount(all & ~(kinds|u.type()));
            if(pick.size()+needed>=RegionTask.MAX_GROUPS)continue;
            pick.add(u.key()); kinds|=u.type();
        }
        if(!choices.isEmpty() && pick.size()<RegionTask.MAX_GROUPS) {
            Random random=new Random(t.id.getMostSignificantBits() ^ t.id.getLeastSignificantBits() ^ t.round++);
            // Six alternatives. Keep at least one representative of each available type before filling spare slots.
            double best=-1;
            Set<String> winning=pick;
            for(int attempt=0;attempt<6;attempt++) {
                int present=kinds;
                Set<String> group=new LinkedHashSet<>(pick);
                double utility=0;
                int minimum=group.size()+Integer.bitCount(all & ~kinds);
                int target=Math.min(RegionTask.MAX_GROUPS,minimum+random.nextInt(4));
                while(group.size()<target) {
                    Participant winner=null;
                    double high=-1;
                    for(Participant u:choices) {
                        if(group.contains(u.key()))continue;
                        double value=score(t,u)+random.nextDouble()*5+((present&u.type())==0?18:0);
                        if(value>high){winner=u;high=value;}
                    }
                    if(winner==null)break;
                    present|=winner.type(); group.add(winner.key()); utility+=score(t,winner);
                }
                int signature=group.hashCode();
                double value=(utility/Math.max(1,group.size()-pick.size())+random.nextDouble()*5)
                    *(t.recent.contains(signature)?.57:1);
                if(value>best){best=value;winning=group;}
            }
            pick=winning;
        }
        for(String key:List.copyOf(t.active.keySet()))if(!pick.contains(key))t.release(key,"变更编组");
        t.exits.keySet().removeAll(pick);
        for(String key:pick)t.active.putIfAbsent(key,new Assignment(t.goal,false,"接令"));
        if(!pick.isEmpty() && !Objects.equals(t.recent.peekLast(),pick.hashCode())) {
            t.recent.addLast(pick.hashCode());
            if(t.recent.size()>3)t.recent.removeFirst();
        }
        t.dirty=false;
    }

    // Spread ground groups around the same map point so that their navigation endpoints do not pile up.
    // The rotation stays fixed for a whole stage. Each squad keeps its own local member spacing.
    static RegionGoal endpoint(RegionTask task,int index,int count) {
        if(count<2)return task.goal;
        double angle=Math.PI*2*(index/(double)count+((task.id.hashCode()+task.stage)&7)/8.0);
        double radius=Math.min(task.order==RegionTask.GATHER?8:11,4+count);
        return new RegionGoal(task.goal.x()+(int)Math.round(Math.cos(angle)*radius),
            task.goal.z()+(int)Math.round(Math.sin(angle)*radius),task.goal.town(),task.goal.sector());
    }

    /** Only a grounded group may complete a mixed task. No waiting for a missing type. */
    public static boolean update(RegionTask t, Map<String,Participant> units, long now, boolean loaded) {
        return update(t,units,now,loaded,false);
    }

    public static boolean update(RegionTask t, Map<String,Participant> units, long now, boolean loaded, boolean marching) {
        return update(t,units,now,loaded,marching,Set.of());
    }
    public static boolean update(RegionTask t, Map<String,Participant> units,long now,boolean loaded,boolean marching,Set<String> virtual) {
        boolean travelling=false;
        double behind=0;
        int ground=0, arrived=0, airHere=0;
        for(String k:List.copyOf(t.active.keySet())) {
            Participant u=units.get(k);
            if(u==null || !u.available() || !t.permits(u)) { t.release(k,u==null?"离队或卸载":"独立指令或权限变化"); continue; }
            double d=t.goal.distance(u.x(),u.z());
            if(!u.air()){ground++;behind=Math.max(behind,d);}
        }
        int index=0;
        for(String key:List.copyOf(t.active.keySet())) {
            Participant u=units.get(key);
            double d=t.goal.distance(u.x(),u.z());
            double radius=u.air() ? (u.type()==Participant.HELI?90:250)
                : t.order==RegionTask.GATHER?12:t.goal.sector()<0?48:16;
            boolean flying=t.flightState.containsKey(key);
            if(t.individual && !u.air())radius=t.goal.building()?36:12;
            boolean remote=virtual.contains(key);
            travelling|=remote;
            boolean here=(flying?t.settled.contains(key):d<=radius) && u.real() && (loaded || u.air() || remote);
            boolean pause=false;
            if(here) {
                t.waiting.remove(key);
                if(u.air())airHere++;else arrived++;
            } else if(loaded && u.real() && !u.air() && behind-d>24 && behind-d<96) {
                // Release the faster group after a short pause, even if the other group stays stuck.
                long since=t.waiting.computeIfAbsent(key,k->now);
                pause=now-since<50;
            } else t.waiting.remove(key);
            if(flying || (marching && !u.air() && d>56) || here || pause || !loaded || !u.real() || d<t.best.getOrDefault(key,Double.MAX_VALUE)-2) {
                t.progress.put(key,now); t.best.put(key,d);
            } else if(now-t.progress.getOrDefault(key,now)>(u.air()?600:300)) {
                t.release(key,"移动超时"); t.blocked.put(key,now+200); continue;
            }
            String state=remote?(here?"远程到位":"远程行军"):flying?t.flightState.get(key):!loaded && !u.air()?"等待区块":!u.real()?"等待实体":here?"到位":pause?"等队":"转移中";
            Assignment prior=t.active.get(key);
            boolean wait=pause || !loaded && !u.air() && !remote;
            RegionGoal endpoint=u.air()?t.goal:endpoint(t,index++,ground);
            if(!prior.goal().equals(endpoint) || wait!=prior.waiting() || !state.equals(prior.state()))
                t.active.put(key,new Assignment(endpoint,wait,state));
        }
        boolean done=ground>0 ? arrived*2>ground : airHere>0 && t.settled.containsAll(t.flightState.keySet());
        t.phase=!loaded && travelling?(done?"远程到位":"远程行军"):!loaded?(t.flightState.isEmpty()?"等待区块":"沿途预载"):t.active.isEmpty()?(t.blocked.isEmpty()?"等待成员":"等待重组"):
            done?"到位":t.active.values().stream().anyMatch(Assignment::waiting)?"等队":"转移中";
        return done;
    }
}
