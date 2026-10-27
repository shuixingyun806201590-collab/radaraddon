package com.yourname.radaraddon.client.observer.replay;

import java.util.*;

/** Bounded rolling trail cache; recompute on a sampled frame/seek, not every render frame. */
public final class ReplayTrailWindow {
    public static final int MAX_SEGMENTS=8192, MAX_VISITS=250_000;
    /** bodyId of a decoy's trail segment (OBS-05; a munition's is 0): the player hides them with its decoy toggle. */
    public static final long DECOY=-1;
    private static final int[] PALETTE={0x62C8F5,0xFFA36B,0xB29BFF,0x80D9B0,0xED99C2,0xE4CA78};
    private List<ReplayTrailSegment> segments=List.of();
    private int cachedFrame=-2,cachedSeconds;private boolean capped;
    private ReplayClip cachedClip;
    public List<ReplayTrailSegment> update(ReplayClip clip,long time,int seconds) {
        int frame=clip.floorFrame(time);seconds=ReplayTrailFade.vehicleSeconds(seconds);
        if(frame>=0&&clip.frames().get(frame).timeMillis()>time)frame=-1;
        if(clip==cachedClip&&frame==cachedFrame&&seconds==cachedSeconds)return segments;
        cachedClip=clip;cachedFrame=frame;cachedSeconds=seconds;capped=false;
        List<ReplayTrailSegment> result=new ArrayList<>();
        Map<Long,ReplayVec3> nextBodies=new HashMap<>();Map<UUID,ReplayVec3> nextShots=new HashMap<>();
        long nextTime=-1,bodyOldest=time-seconds*1000L,shotOldest=time-ReplayTrailFade.PROJECTILE_SECONDS*1000L;
        long oldest=Math.min(bodyOldest,shotOldest);int visits=0;
        for(int i=frame;i>=0;i--) {
            ReplayFrame f=clip.frames().get(i);if(f.timeMillis()>time)continue;
            // Keep the observation immediately before the window: its segment may end inside it.
            if(nextTime>=0&&nextTime<=oldest)break;
            Map<Long,ReplayVec3> bodies=new HashMap<>();Map<UUID,ReplayVec3> shots=new HashMap<>();
            boolean adjacent=nextTime>=0&&nextTime-f.timeMillis()<=250;
            for(ReplayPose p:f.poses()) {
                if(++visits>MAX_VISITS||result.size()>=MAX_SEGMENTS){capped=true;break;}
                ReplayVec3 next=nextBodies.get(p.id());
                if(seconds>0&&nextTime>bodyOldest&&adjacent&&continuous(p.position(),next))result.add(new ReplayTrailSegment(p.position(),next,nextTime,p.id(),false,color(p.id())));
                bodies.put(p.id(),p.position());
            }
            if(capped)break;
            for(ReplayProjectile p:f.projectiles()) {
                if(++visits>MAX_VISITS||result.size()>=MAX_SEGMENTS){capped=true;break;}
                ReplayVec3 next=nextShots.get(p.id());
                if(nextTime>shotOldest&&adjacent&&continuous(p.position(),next))result.add(new ReplayTrailSegment(p.position(),next,nextTime,ReplayDecoys.is(p.kind())?DECOY:0,true,ReplayDecoys.color(p.kind())));
                shots.put(p.id(),p.position());
            }
            if(capped)break;
            nextBodies=bodies;nextShots=shots;nextTime=f.timeMillis();
        }
        segments=List.copyOf(result);return segments;
    }
    public boolean capped(){return capped;}
    public static int color(long id){return PALETTE[Math.floorMod(Long.hashCode(id),PALETTE.length)];}
    public static double distance(ReplayVec3 a,ReplayVec3 b){return Math.hypot(Math.hypot(a.x()-b.x(),a.y()-b.y()),a.z()-b.z());}
    public static boolean continuous(ReplayVec3 a,ReplayVec3 b){return a!=null&&b!=null&&distance(a,b)<=512;}
    public static double speed(ReplayClip clip,int frame,long id) {
        if(frame<=0||frame>=clip.frames().size())return Double.NaN;
        ReplayFrame a=clip.frames().get(frame-1),b=clip.frames().get(frame);
        long dt=b.timeMillis()-a.timeMillis();if(dt<=0||dt>250)return Double.NaN;
        ReplayVec3 pa=null,pb=null;
        for(ReplayPose p:a.poses())if(p.id()==id){pa=p.position();break;}
        for(ReplayPose p:b.poses())if(p.id()==id){pb=p.position();break;}
        return continuous(pa,pb)?distance(pa,pb)*1000/dt:Double.NaN;
    }
}
