"""Exercise production WorldMapEngine pressure eviction with the GPS engine IO and texture doubles."""
import test_gps_engine as gps


def main():
    root = 'com/yourname/radaraddon/'
    gps.STUBS.update({
        root+'dhground/DhGroundMemoryGuard.java': '''package com.yourname.radaraddon.dhground;
public class DhGroundMemoryGuard {public static boolean alarm; public static boolean emergency(){return alarm;}}''',
        root+'world/TerrainPacing.java': '''package com.yourname.radaraddon.world;
public class TerrainPacing {public static int recent(long now){return 0;} public static boolean streaming(long now){return false;}}''',
        root+'debug/AirCombatProbe.java': '''package com.yourname.radaraddon.debug;
public class AirCombatProbe {public static boolean enabled(){return false;} public static void mapBytes(long value){}}''',
        root+'debug/AllocationMeter.java': '''package com.yourname.radaraddon.debug;
public class AllocationMeter {public static long start(){return 0;} public static long delta(long start){return 0;}}''',
        'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
public class CompoundTag {public int getInt(String key){return 0;}public int[] getIntArray(String key){return new int[0];}}''',
    })
    mc = 'net/minecraft/client/Minecraft.java'
    gps.STUBS[mc] = gps.STUBS[mc].replace('public void release(ResourceLocation id){}',
            'public static int releases; public void release(ResourceLocation id){releases++;}')
    # Use the existing real-engine bootstrap and reflection helpers without running unrelated survey fixtures.
    gps.PROBE = gps.PROBE.split('public static void main(')[0] + CHECKS
    gps.main()


CHECKS = r'''
 @SuppressWarnings("unchecked")
 public static void main(String[] args)throws Exception {
  WorldMapEngine e=engine();
  var pages=(Map<Long,WorldMapTile>)field(e,"tiles");
  var checked=(Set<Long>)field(e,"diskChecked");
  var pending=(Set<Long>)field(e,"loading");
  var missing=(Map<Long,Long>)field(e,"unavailable");
  var folds=(Map<Long,WorldMapFoldJob>)field(e,"folds");
  long[] keys=new long[128];
  for(int i=0;i<128;i++){
   var t=new WorldMapTile(0,100+i,100);
   keys[i]=t.key();pages.put(keys[i],t);checked.add(keys[i]);
   if(i==1)t.markDiskDirty();
   if(i==3)field(e,"sampling",t);
   if(i==4)field(e,"foldSource",t);
   if(i==6){
    t.setPixel(0,0,0xff223344,81);t.clearDiskDirty();
    ok(t.ensureGpu()!=null,"texture prepared");
   }
   field(t,"lastUseMs",i==0 ? Long.MAX_VALUE : 1L); // ensureGpu touches the page.
  }
  pending.add(keys[2]);folds.put(keys[5],new WorldMapFoldJob(keys[5],0,0,2,2));
  missing.put(keys[6],1200L);
  long revision=e.revision();
  WorldMapDisk.acceptsSaves=false;
  call(e,"trimColdTile",new Class[]{});
  for(int i=0;i<6;i++)ok(pages.containsKey(keys[i]),"protected page "+i);
  ok(pages.size()==127 && !pages.containsKey(keys[6]),"one cold clean page removed");
  ok(e.revision()==revision+1 && Minecraft.TextureManager.releases==1,"invalidate and release exactly once");
  ok(!checked.contains(keys[6]) && !missing.containsKey(keys[6]),"saved page eligible for reload");
  ok(WorldMapDisk.saved.isEmpty() && pending.contains(keys[2]),"no writer or load cancellation");
  field(e,"sampling",null);field(e,"foldSource",null);folds.clear();
  // No terrain streaming. A map-specific lease or HUD still has priority over a memory alarm.
  com.yourname.radaraddon.dhground.DhGroundMemoryGuard.alarm=true;
  e.mapOpen=true;for(int i=0;i<8;i++)e.tick(mc);e.mapOpen=false;
  for(int i=0;i<8;i++){e.hudPanel=true;e.tick(mc);}
  e.noteView(view(0,0),128,128);for(int i=0;i<12;i++)e.tick(mc);
  WorldMapSurveyFocus.set(List.of(new double[]{0,0}));
  for(int i=0;i<8;i++)e.tick(mc);
  WorldMapSurveyFocus.set(List.of());
  ok(pages.size()==127,"visible or recording views do not shrink");
  ((Set<?>)field(e,"pendingOverviews")).clear();
  pending.clear();pending.add(keys[2]);
  WorldMapDisk.requested.clear();
  for(int i=0;i<320;i++){
   int before=pages.size();e.tick(mc);
   int removed=before-pages.size();
   ok(removed==0 || (removed==1 && ((long)field(e,"ticks")&3)==0),"paced idle eviction");
  }
  ok(WorldMapDisk.requested.isEmpty(),"idle survey does not refill evicted pages");
  for(int i=64;i<128;i++)ok(pages.containsKey(keys[i]),"hot tail "+i);
  ok(pages.size()==67 && pages.containsKey(keys[0]) && pages.containsKey(keys[1])
      && pages.containsKey(keys[2]),"recent, unsaved and loading pages survive in addition to hot set");
  pending.remove(keys[2]);field(pages.values().iterator().next(),"lastUseMs",1L);
  for(int i=0;i<8;i++)e.tick(mc);
  ok(pages.size()==65 && pages.containsKey(keys[1]),"remaining dirty page pinned");
  // A real request goes through even before recovery and merges its cached data.
  var t=e.getOrCreate(0,106,100);
  ok(WorldMapDisk.requested.equals(List.of("0:106:100")),"on-demand reload bypasses speculative hold");
  WorldMapDisk.ready.add(new WorldMapLoadResult(dir(e),epoch(e),0,106,100,
          data(0,106,100,0xff223344,81,4,false),""));
  e.tick(mc);ok(t.qualityAt(0,0)==4 && t.height[0]==81,"reload restored observed sample");
  WorldMapDisk.requested.clear();
  com.yourname.radaraddon.dhground.DhGroundMemoryGuard.alarm=false;
  for(int i=0;i<16;i++)e.tick(mc);
  ok(WorldMapDisk.requested.stream().anyMatch(s->s.startsWith("0:") || s.startsWith("1:0:")),
          "survey prefetch recovers");
  for(int i=pages.size();i<128;i++)ok(e.getOrCreate(0,500+i,-100)!=null,"normal capacity restored");
  ok(pages.size()==128,"normal resident limit");
  ok(Minecraft.TextureManager.releases==1,"texture never released twice");
  System.out.println("World map pressure checks: "+checks);
 }
}
'''


if __name__ == '__main__':
    main()
