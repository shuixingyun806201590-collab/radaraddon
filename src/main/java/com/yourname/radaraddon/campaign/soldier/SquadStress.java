package com.yourname.radaraddon.campaign.soldier;

import java.util.*;

/** Pure server clock. Pending reports commit on the next tick, regardless of entity iteration order. */
public final class SquadStress {
    private static final long NEVER=-1000000;
    private long clock=NEVER, changed=NEVER, last=NEVER, lowAt=NEVER;
    private int fifths;
    private SquadMood state=SquadMood.CALM;
    // A short burst of reports is one incident, charged at its highest severity.
    private long pending=NEVER, epoch=NEVER;
    private int peak, charged;
    private boolean solo;
    private final Map<UUID,Long> witnesses=new HashMap<>();
    private final ArrayDeque<Long> times=new ArrayDeque<>();

    void retainMembers(Set<UUID> members){witnesses.keySet().retainAll(members);}
    public SquadMood mood(){return state;}
    public int pressure(){return (fifths+2)/5;}
    void resumeRemote(double pressure,long now){
        if(!Double.isFinite(pressure))return;
        fifths=(int)Math.round(5*Math.max(0,Math.min(100,pressure)));clock=last=now;
        change(fifths>=325?SquadMood.PINNED:fifths>=150?SquadMood.NERVOUS:SquadMood.CALM,now);
    }
    public long since(){return changed;}
    public long lastEvent(){return last;}
    public void report(long now,UUID who,int weight,boolean alone){
        tick(now);
        if(weight<=0)return;
        pending=now;
        peak=Math.max(peak,Math.min(35,weight));
        solo=alone;
        witnesses.put(who,now);
    }
    private void change(SquadMood next,long now){
        if(state==next)return;
        state=next;changed=now;
        lowAt=NEVER;
    }
    private void commit(){
        long at=pending;
        if(at-epoch>=10){
            epoch=at;charged=0;
            times.addLast(at);
        }
        times.removeIf(t->at-t>=60);
        witnesses.values().removeIf(t->at-t>=60);
        if(peak>charged){
            fifths=Math.min(500,fifths+5*(peak-charged));
            charged=peak;last=at;
        }
        if(fifths>=325 && times.size()>=2 && (solo || witnesses.size()>=2))change(SquadMood.PINNED,at);
        else if(fifths>=150 && state==SquadMood.CALM)change(SquadMood.NERVOUS,at);
        if(fifths>=75)lowAt=NEVER;
        pending=NEVER;peak=0;
    }
    public void tick(long now){
        if(now<=clock)return;
        if(pending!=NEVER)commit();
        long from=Math.max(clock,last+20);
        // Simulate only the short active interval; a long unload never incurs a catch-up loop.
        if(state!=SquadMood.CALM || fifths>0){
            long end=Math.min(now,clock+400);
            for(long t=clock+1;t<=end;t++){
                if(t>from)fifths=Math.max(0,fifths-2);
                if(state==SquadMood.PINNED && t-changed>=20 && (fifths<225 || t-last>=60))
                    change(SquadMood.NERVOUS,t);
                if(state==SquadMood.NERVOUS && fifths<75){
                    if(lowAt==NEVER)lowAt=t;
                    if(t-lowAt>=40)change(SquadMood.CALM,t);
                }
                if(fifths==0 && state==SquadMood.CALM)break;
            }
        }
        clock=now;
    }
    public long[] save(){
        // Include the last tick of input in the saved copy only.
        SquadStress copy=new SquadStress();
        copy.copy(this);
        if(copy.pending!=NEVER)copy.commit();
        long[] data={clock,copy.fifths,copy.state.ordinal(),copy.changed,copy.last,copy.lowAt,copy.epoch,copy.charged};
        if(clock-copy.last>=60)return data;
        int n=Math.min(16,copy.witnesses.size());
        long[] recent=Arrays.copyOf(data,9+copy.times.size()+3*n);
        int i=8;
        recent[i++]=copy.times.size();
        for(long when:copy.times)recent[i++]=when;
        for(var e:copy.witnesses.entrySet()){
            if(n--==0)break;
            recent[i++]=e.getKey().getMostSignificantBits();recent[i++]=e.getKey().getLeastSignificantBits();
            recent[i++]=e.getValue();
        }
        return recent;
    }
    public void restore(long[] data,long now){
        if(data.length<8 || data.length>64 || data[0]>now || data[0]<0 || data[1]<0 || data[1]>500 || data[2]<0 || data[2]>2)return;
        clock=data[0];fifths=(int)data[1];state=SquadMood.values()[(int)data[2]];
        changed=Math.min(clock,data[3]);last=Math.min(clock,data[4]);lowAt=Math.min(clock,data[5]);
        epoch=Math.min(clock,data[6]);charged=(int)Math.min(35,Math.max(0,data[7]));
        pending=NEVER;peak=0;times.clear();witnesses.clear();
        if(data.length>8 && data[8]>=0 && data[8]<=6 && data[8]+9<=data.length){
            int i=9;
            for(;i<data[8]+9;i++)if(data[i]<=clock && clock-data[i]<60)times.add(data[i]);
            for(;i+2<data.length;i+=3)if(data[i+2]<=clock && clock-data[i+2]<60)
                witnesses.put(new UUID(data[i],data[i+1]),data[i+2]);
        }
        if(times.isEmpty() && clock-epoch<60)times.add(epoch);
        tick(now);
    }
    private void copy(SquadStress s){
        clock=s.clock;fifths=s.fifths;state=s.state;changed=s.changed;last=s.last;lowAt=s.lowAt;
        epoch=s.epoch;charged=s.charged;pending=s.pending;peak=s.peak;solo=s.solo;
        times.addAll(s.times);witnesses.putAll(s.witnesses);
    }
    void inherit(List<SquadMind> sources,long now){
        var first=sources.get(0).stress;
        if(sources.stream().allMatch(s->s.stress==first)){
            copy(first);tick(now);return;
        }
        long sum=0;
        clock=now;
        TreeSet<Long> recent=new TreeSet<>();
        for(SquadMind source:sources){
            var s=source.stress;
            s.tick(now);
            var data=s.save();
            sum+=data[1];last=Math.max(last,data[4]);
            if(data[6]>epoch){epoch=data[6];charged=(int)data[7];}
            else if(data[6]==epoch)charged=Math.max(charged,(int)data[7]);
            for(long t:s.times)if(now-t<60)recent.add(t);
            s.witnesses.forEach((id,t)->{if(now-t<60)witnesses.merge(id,t,Math::max);});
            if(data[2]==2 && now-data[3]<20){state=SquadMood.PINNED;changed=Math.max(changed,data[3]);}
        }
        for(long t:recent)if(times.isEmpty() || t-times.getLast()>=10)times.add(t);
        fifths=(int)(sum/sources.size());
        if(state==SquadMood.CALM && fifths>=150)change(SquadMood.NERVOUS,now);
    }
}
