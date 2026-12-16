package com.yourname.radaraddon.campaign;

import java.util.*;

/** The runner injects the real lease selection methods from CampaignCityFarWork. The queue and world
 * are deterministic test doubles. No claims about Minecraft generation times are made here. */
final class ReadyChecks {
    static class ServerLevel {
        final Set<Long> loaded = new HashSet<>();
    }
    static class CampaignConstruction {
        static boolean room, idle;
        static boolean moreCityWork(){ return room; }
        static boolean spareConstruction(ServerLevel l){ return idle; }
    }
    static class Lease {
        final Set<Long> keys = new HashSet<>();
        int high;
        boolean any(){return !keys.isEmpty();}
        boolean holds(long key){return keys.contains(key);}
        boolean prepare(ServerLevel l, long key){
            keys.add(key);
            high = Math.max(high,keys.size());
            if (high > 4) throw new AssertionError("missed release " + keys);
            return l.loaded.contains(key);
        }
        // PRODUCTION_RETAIN
        void release(long key){keys.remove(key);}
    }
    final Lease lease = new Lease();
    boolean construction = true, remoteLease;
    long held = Long.MIN_VALUE;
    static boolean resident(ServerLevel l,long key){return l.loaded.contains(key);}
    void release(ServerLevel level){lease.keys.clear(); remoteLease=false; held=Long.MIN_VALUE;}
    boolean claim(ServerLevel level,long key){
        if(held!=key){release(level); held=key;}
        if(construction && !lease.holds(key) && resident(level,key)) return true;
        remoteLease=true;
        return lease.prepare(level,key);
    }

    // PRODUCTION_SELECTION

    static int checks;
    static void check(boolean ok){if (!ok) throw new AssertionError("check "+checks);checks++;}
    void exercise(int seed){
        ServerLevel level = new ServerLevel();
        Random rnd = new Random(seed);
        List<Long> order = new ArrayList<>();
        Set<Long> done = new HashSet<>();
        for(long i=0;i<300;i++)order.add(i);
        level.loaded.add(190L);
        CampaignConstruction.room=CampaignConstruction.idle=true;
        check(claimWrite(level,order,0,done)==-1);
        check(claimWrite(level,order,0,done)==-1);
        int pick=claimWrite(level,order,0,done);
        check(pick==190 && lease.keys.contains(0L));
        incomplete(order,pick);
        level.loaded.add(0L);
        check(claimWrite(level,order,0,done)==190);
        Collections.shuffle(order,rnd); reordered(order);
        check(order.get(claimWrite(level,order,0,done))==190L);
        level.loaded.remove(190L);
        int pos=claimWrite(level,order,0,done);
        check(pos==-1 && order.get(0)==190L);
        check(claimWrite(level,order,0,done)==-1);
        level.loaded.add(190L);
        int head=0;
        for(int tick=0;tick<2500 && done.size()<300;tick++){
            if (tick%20==0){order.removeIf(done::contains); Collections.shuffle(order,rnd);reordered(order);head=0;}
            while(head<order.size() && done.contains(order.get(head)))head++;
            if(head>=order.size())break;
            if(tick%3==0)level.loaded.add(order.get(head));
            if(tick>500)level.loaded.addAll(order);
            CampaignConstruction.idle=rnd.nextBoolean();
            CampaignConstruction.room=tick%4!=0;
            pick=claimWrite(level,order,head,done);
            if(pick<0) continue;
            long key=order.get(pick);
            check(level.loaded.contains(key) && !done.contains(key));
            if(partial!=Long.MIN_VALUE)check(key==partial);
            if(rnd.nextInt(4)==0){incomplete(order,pick);continue;}
            done.add(key);
            wrote(level,order,head,pick);
        }
        release(level);
        check(done.size()==300 && lease.keys.isEmpty());
    }
    public static void main(String[] args){
        for(int i=0;i<128;i++)new ReadyChecks().exercise(i);
        var w=new ReadyChecks(); var l=new ServerLevel();
        l.loaded.add(2L);
        CampaignConstruction.idle=false; CampaignConstruction.room=true;
        check(w.claimWrite(l,List.of(1L,2L),0,Set.of())==-1);
        CampaignConstruction.idle=true; CampaignConstruction.room=false;
        check(w.claimWrite(l,List.of(1L,2L),0,Set.of())==-1);
        w.release(l); w.construction=false; CampaignConstruction.room=true;
        check(w.claimWrite(l,List.of(1L,2L),0,Set.of())==-1);
        check(w.lease.keys.equals(Set.of(1L)));
        System.out.println("PASS ready schedule checks="+checks+" seeds=128 chunks=38400");
    }
}
