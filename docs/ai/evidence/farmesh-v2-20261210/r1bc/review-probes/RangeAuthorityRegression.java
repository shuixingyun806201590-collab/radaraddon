package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;
public final class RangeAuthorityRegression {
 static final Class<?> R=RetirementV2Checks.class,C=DhGroundObjectClient.class,L=DhGroundObjectCoarse.class;
 static Object r(String n,Class<?>[]t,Object...v)throws Exception{return LifecycleV2Checks.invoke(R,n,t,v);}
 static <T>T get(Class<?>c,String n)throws Exception{return LifecycleV2Checks.get(c,n);}
 static void finishFine(long g)throws Exception{r("finishFine",new Class[]{DhGroundObjectBuilt.class},r("buildFine",new Class[]{long.class},g));}
 static void finishCoarse(long p)throws Exception{r("finishCoarse",new Class[]{DhGroundObjectBuilt.class},r("buildCoarse",new Class[]{long.class},p));}
 static void accept(long rev,boolean server)throws Exception{r("accept",new Class[]{DhGroundObjectChunk.class,boolean.class},LifecycleV2Checks.flat(0,0,rev),server);}
 public static void main(String[]args)throws Exception{
  r("reset",new Class[]{});
  accept(20,true);finishFine(0);finishCoarse(0);
  Map<Long,DhGroundObjectLive> fine=get(C,"LIVE"),coarse=get(L,"LIVE");
  DhGroundObjectLive parent=coarse.get(0L),oldFine=fine.remove(0L);
  if(!DhGroundObjectCoarse.committedReplacement(0,oldFine.proof,Vec3.ZERO))throw new AssertionError("fixture has replacement proof");
  LifecycleV2Checks.invoke(C,"retire",new Class[]{DhGroundObjectLive.class},oldFine);
  r("evictCpu",new Class[]{int.class,int.class},0,0);
  Map<Long,DhGroundObjectCoarseChunk> cache=get(L,"CACHE");DhGroundObjectCoarseChunk lost=cache.remove(0L);
  ((Set<Long>)get(L,"EXPANDED")).remove(0L);
  long bytes=get(L,"cpuBytes");LifecycleV2Checks.set(L,"cpuBytes",bytes-lost.bytes);
  Vec3 outside=new Vec3(-DhGroundConfig.meshObjectsRadius()-1,0,0);
  LifecycleV2Checks.tick(outside);
  accept(9000,false);finishFine(0);
  DhGroundObjectLive admitted=fine.get(0L);
  System.out.println("just outside draw radius: fine DH9000 admitted="+(admitted!=null)+", server20 parent retained="+(coarse.get(0L)==parent));
  if(coarse.get(0L)!=parent)throw new AssertionError("retained server LIVE must survive the range transition");
  Vec3 inside=new Vec3(-DhGroundConfig.meshObjectsRadius()+1,0,0);
  LifecycleV2Checks.tick(inside);
  int n=DhGroundObjectClient.prepareCoverage(inside),fineCount=DhGroundObjectClient.fineCoverageCount();
  int[] boxes=new int[n*3];DhGroundObjectClient.copyCoverage(boxes,0);
  DhGroundDhCoverageAtlas atlas=new DhGroundDhCoverageAtlas();
  atlas.update(boxes,n,4096,0,0,fineCount,DhGroundObjectCoarse.surfaceCoverage());
  int owners=atlas.owners(0,0);
  boolean valid=admitted==null || admitted.proof.replaces(parent.proof,0);
  System.out.println("camera moves 2 blocks inside: owners="+owners+", fineCount="+fineCount+", fine supersedes retained server parent="+valid);
  if((owners&8)==0)throw new AssertionError("retained server parent must return to actual prepared coverage");
  DhGroundObjectClient.forget();
  if((owners&4)!=0&&!valid)throw new AssertionError("range-gated admission lets DH fine mask stronger retained server LIVE after camera movement");
 }
}

