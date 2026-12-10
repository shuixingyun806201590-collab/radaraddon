package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;
public final class WaitingWakeCheck {
 static final Class<?> R=RetirementV2Checks.class,C=DhGroundObjectClient.class,L=DhGroundObjectCoarse.class;
 static Object r(String n,Class<?>[]t,Object...v)throws Exception{return LifecycleV2Checks.invoke(R,n,t,v);}
 static <T>T get(Class<?>c,String n)throws Exception{return LifecycleV2Checks.get(c,n);}
 public static void main(String[]args)throws Exception{
  r("reset",new Class[]{});
  r("accept",new Class[]{DhGroundObjectChunk.class,boolean.class},LifecycleV2Checks.flat(0,0,20),true);
  r("finishFine",new Class[]{DhGroundObjectBuilt.class},r("buildFine",new Class[]{long.class},0L));
  Map<Long,DhGroundObjectLive> fine=get(C,"LIVE");DhGroundObjectLive before=fine.get(0L);
  r("evictCpu",new Class[]{int.class,int.class},0,0);
  r("finishFine",new Class[]{DhGroundObjectBuilt.class},r("buildFine",new Class[]{long.class},0L));
  Set<Long> waiting=get(C,"WAITING_ROOM"),dirty=get(C,"DIRTY");
  if(!waiting.contains(0L)||fine.get(0L)!=before)throw new AssertionError("fixture: LIVE-only group deferred");
  System.out.println("all CPU members evicted: WAITING="+waiting.contains(0L)+", DIRTY="+dirty.contains(0L));
  DhGroundDhCoverageAtlas external=new DhGroundDhCoverageAtlas();
  external.update(new int[]{1024,0,16},1,4096,0,1);
  DhGroundObjectClient.priorityCoverage(external,Vec3.ZERO,0,8);
  System.out.println("unrelated external coverage change: WAITING="+waiting.contains(0L)+", DIRTY="+dirty.contains(0L));
  r("finishCoarse",new Class[]{DhGroundObjectBuilt.class},r("buildCoarse",new Class[]{long.class},0L));
  boolean woken=dirty.contains(0L);
  System.out.println("actual parent commit: WAITING="+waiting.contains(0L)+", DIRTY="+woken+", fine still retained="+(fine.get(0L)==before));
  DhGroundObjectClient.forget();
  if(!woken)throw new AssertionError("external coverage wake discarded LIVE-only blocked group before real parent commit");
 }
}

