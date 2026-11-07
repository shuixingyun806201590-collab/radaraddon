package com.yourname.radaraddon.observer;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-thread facts shared by operator recording and the permission-checked observer feed. */
public final class ReplayCombatEvents {
    private static final Map<ServerLevel,ReplayCombatJournal> worlds=new WeakHashMap<>();
    private ReplayCombatEvents(){}
    public static boolean observing(ServerLevel level){
        return level!=null && com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)
                && (com.yourname.radaraddon.observer.record.ReplayRecordServer.recording() || ObserverServer.recordingIn(level));
    }
    private static ReplayCombatJournal journal(ServerLevel world){return worlds.computeIfAbsent(world,k->new ReplayCombatJournal());}
    private static long now(ServerLevel world){return Integer.toUnsignedLong(world.getServer().getTickCount())*50;}
    public static void lock(ServerLevel level,String sensorKey,long sourceShip,long targetShip,Vec3 origin,Vec3 target,int validTicks) {
        if(level==null || !point(origin) || !point(target) || targetShip<=0 || sensorKey==null || sensorKey.isEmpty()
                || sensorKey.length()>ReplayCombatEvent.MAX_SENSOR || validTicks<=0)return;
        long time=now(level);
        journal(level).lock(new ReplayCombatEvent(time,ReplayCombatEvent.LOCK,sensorKey,Math.max(0,sourceShip),targetShip,null,
                origin.x,origin.y,origin.z,target.x,target.y,target.z),time+validTicks*50L);
    }
    public static void unlock(ServerLevel level,String sensorKey) {
        ReplayCombatJournal state=worlds.get(level);if(state!=null)state.unlock(sensorKey,now(level));
    }
    public static void hit(ServerLevel level,long sourceShip,long targetShip,UUID munition,Vec3 at){
        if(munition!=null)terminal(level,sourceShip,targetShip,munition,at,ReplayCombatEvent.HIT);
    }
    public static void destroyed(ServerLevel level,long sourceShip,long targetShip,UUID munition,Vec3 at){
        terminal(level,sourceShip,targetShip,munition,at,ReplayCombatEvent.DESTROYED);
    }
    private static void terminal(ServerLevel level,long sourceShip,long targetShip,UUID shot,Vec3 at,int kind){
        if(level==null||targetShip<=0||!point(at))return;
        journal(level).terminal(new ReplayCombatEvent(now(level),kind,"",Math.max(0,sourceShip),targetShip,shot,
                at.x,at.y,at.z,at.x,at.y,at.z));
    }
    private static boolean point(Vec3 p){return p!=null&&Math.abs(p.x)<=30_000_000&&Math.abs(p.y)<=30_000_000&&Math.abs(p.z)<=30_000_000;}
    public static ReplayCombatBatch capture(ServerLevel level,long cursor,Vec3 anchor,double range){
        return journal(level).capture(cursor,now(level),anchor==null?0:anchor.x,anchor==null?0:anchor.y,
                anchor==null?0:anchor.z,anchor==null?Double.POSITIVE_INFINITY:range);
    }
    public static void clear(){worlds.clear();}
}
