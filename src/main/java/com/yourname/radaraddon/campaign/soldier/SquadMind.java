package com.yourname.radaraddon.campaign.soldier;

import java.util.*;

/** One object per logical squad. No world, navigation or entity references. */
public final class SquadMind {
    public UUID identity;
    public SquadProfile profile;
    public final SquadStress stress=new SquadStress();
    public long restoredAt=Long.MIN_VALUE;
    public void retainMembers(java.util.Set<UUID> members){stress.retainMembers(members);}
    public long observationAt=-1000000;
    public double observedX,observedZ;
    public UUID observer;
    public SquadMind(UUID id){identity=id;profile=SquadProfile.seeded(id);}
    public void recompose(List<SquadMind> sources,long now){
        Map<UUID,Integer> counts=new TreeMap<>();
        for(var s:sources)counts.merge(s.identity,1,Integer::sum);
        UUID winner=null;int best=0;
        for(var e:counts.entrySet())if(e.getValue()>best){winner=e.getKey();best=e.getValue();}
        for(var s:sources)if(s.identity.equals(winner)){profile=s.profile;break;}
        stress.inherit(sources,now);
    }
    public void observe(UUID member,double x,double z,long tick){
        if(tick<=observationAt)return;
        observer=member;observationAt=tick;observedX=x;observedZ=z;
    }
    public boolean shared(UUID id,long now){
        return observer!=null && !id.equals(observer) && now>observationAt && now-observationAt<80;
    }
}
