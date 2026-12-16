package com.yourname.radaraddon.campaign;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.level.LevelEvent;
public final class ConstructionChecks {
 static int checks;
 static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void tick(ServerLevel l,boolean complete)throws Exception {
  l.server.tick++; CampaignConstruction.onTick(new TickEvent.ServerTickEvent());
  Thread.sleep(2); if(complete)l.cache.finish();
 }
 static void reset(){CampaignConstruction.stopped(new ServerStoppedEvent());CampaignSavedData.INSTANCE.paused=false;}
 static void waitIssued(ServerLevel l,int n)throws Exception {long until=System.nanoTime()+2_000_000_000L;while(l.cache.issued<n&&System.nanoTime()<until)Thread.sleep(1);ok(l.cache.issued>=n,"async dispatcher issued");}
 public static void main(String[] args)throws Exception {
  ServerLevel l=new ServerLevel();UUID a=UUID.randomUUID(),b=UUID.randomUUID(),child=UUID.randomUUID();boolean ready=false;
  ok(MainlandBudget.buildSlice(20_000_000L,25_000_000L)==16_000_000L
     && MainlandBudget.buildSlice(20_000_000L,30_000_000L)==12_000_000L
     && MainlandBudget.buildSlice(20_000_000L,38_000_000L)==8_000_000L
     && MainlandBudget.buildSlice(6_000_000L,35_000_000L)==6_000_000L,"post-write headroom");
  ok(MainlandBudget.continuation(33,22_000_000L,33_000_000L,false,false)==2_500_000L,"bounded continuation");
  for(double avg : new double[]{0,32,32.1,34,35,36,Double.NaN})
   for(long elapsed:new long[]{1,30_000_000,32_000_000,38_000_000})
    for(long prev:new long[]{0,31_000_000,37_950_000,38_000_000,50_000_000}) {
     long extra=MainlandBudget.continuation(avg,elapsed,prev,false,false);
     ok(extra>=0 && extra<=2_500_000 && (extra==0 || avg>32 && avg<=35 && elapsed<32_000_000 && prev>0 && prev+extra<=38_000_000),"tick reserve");
     ok(MainlandBudget.continuation(avg,elapsed,prev,true,false)==0 && MainlandBudget.continuation(avg,elapsed,prev,false,true)==0,"pressure/focus always veto continuation");
    }
  ok(MainlandBudget.roadBlocks(160,true)==1600 && MainlandBudget.roadBlocks(160,false)==160,"road spare only");
  for(int i=1;i<=4000;i++) if(i!=160) ok(MainlandBudget.roadBlocks(i,true)==i,"custom road cap");
  ok(MainlandBudget.shapeSteps(true)==64 && MainlandBudget.shapeSteps(false)==16,"shape slices");
  ok(MainlandBudget.blocks(128,true)==40000 && MainlandBudget.blocks(128,false)==128,"idle throughput");
  ok(MainlandBudget.blocks(64,true)==64 && MainlandBudget.blocks(4000,true)==4000,"custom budget");
  ok(MainlandBudget.cityNanos(10,false,false)==20000000L && MainlandBudget.cityNanos(24,false,false)==14000000L,"headroom");
  ok(MainlandBudget.cityNanos(33,false,false)==0 && MainlandBudget.cityNanos(Double.NaN,false,false)==0,"slow ticks");
  ok(MainlandBudget.cityNanos(5,true,false)==0 && MainlandBudget.cityNanos(5,false,true)==0,"flight and focus");
  ok(!CampaignConstruction.beginCities(l,false),"legacy region");
  ok(CampaignConstruction.beginCities(l,true) && CampaignConstruction.cityWork(l),"active slice");
  Thread.sleep(25);
  ok(!CampaignConstruction.cityWork(l) && !CampaignConstruction.cityTurn(l,true),"shared deadline");
  CampaignConstruction.endCities();
  ok(!CampaignConstruction.moreCityWork(),"closed slice");
  for(int i=0;i<100&&!ready;i++){ready=CampaignConstruction.prepareBounds(l,a,-32,-32,63,63);CampaignConstruction.prepare(l,b,ChunkPos.asLong(100,100));tick(l,true);}
  ok(ready,"36-chunk footprint completes without player chunk");ok(l.cache.peak<=64,"bounded ready footprint");ok(!l.cache.loaded.contains(ChunkPos.asLong(100,100)),"second task waits fairly");
  long shared=ChunkPos.asLong(-2,-2),dependency=ChunkPos.asLong(5,5);
  for(int i=0;i<8;i++){CampaignConstruction.prepareBounds(l,a,-32,-32,63,63);CampaignConstruction.prepare(l,b,ChunkPos.asLong(100,100));CampaignConstruction.family(child,a);CampaignConstruction.prepare(l,child,shared);CampaignConstruction.prepare(l,child,dependency);tick(l,true);}
  ok(CampaignConstruction.prepare(l,child,dependency),"nested city dependency joins active family");
  CampaignConstruction.release(l,child);
  for(int n=0;n<300;n++){UUID temporary=UUID.randomUUID();CampaignConstruction.family(temporary,a);CampaignConstruction.prepare(l,temporary,shared);CampaignConstruction.release(l,temporary,shared);}
  java.lang.reflect.Field familyField=CampaignConstruction.class.getDeclaredField("FAMILIES");familyField.setAccessible(true);
  ok(((java.util.Map<?,?>)familyField.get(null)).isEmpty(),"completed dependency owners do not exhaust family capacity");
  ok(CampaignConstruction.prepare(l,a,shared),"child release preserves parent shared lease");
  CampaignConstruction.release(l,a);ready=false;for(int i=0;i<8&&!ready;i++){ready=CampaignConstruction.prepare(l,b,ChunkPos.asLong(100,100));tick(l,true);}ok(ready,"queued task advances after release");
  CampaignConstruction.release(l,b);tick(l,true);ok(l.cache.tickets.isEmpty(),"all tickets released");
  ok(!CampaignConstruction.prepareBounds(l,a,0,0,1023,1023),"oversized footprint rejected");ok(!CampaignConstruction.prepare(l,a,ChunkPos.asLong(999,0)),"shipyard rejected");l.live=false;ok(!CampaignConstruction.prepare(l,a,0),"fake world rejected");l.live=true;
  reset();l=new ServerLevel();l.server.mspt=40;for(int i=0;i<6;i++){CampaignConstruction.prepare(l,a,0);tick(l,false);}ok(l.cache.issued==0,"pressure forbids new generation");
  l.server.mspt=10;CampaignConstruction.prepare(l,a,0);tick(l,false);waitIssued(l,1);
  CampaignConstruction.release(l,a);CampaignConstruction.prepare(l,b,ChunkPos.asLong(1,0));tick(l,false);ok(l.cache.issued==1,"cancelled subscriber retains physical permit");
  l.cache.finish();for(int i=0;i<5;i++){CampaignConstruction.prepare(l,b,ChunkPos.asLong(1,0));tick(l,true);}ok(l.cache.issued==2,"physical completion frees permit");
  CampaignSavedData.INSTANCE.paused=true;tick(l,true);ok(l.cache.tickets.isEmpty(),"pause releases tickets");
  reset();l=new ServerLevel();CampaignConstruction.prepare(l,a,0);tick(l,false);waitIssued(l,1);CampaignConstruction.unload(new LevelEvent.Unload(l));ok(l.cache.tickets.isEmpty(),"unload releases in-flight tickets");l.cache.finish();
  reset();l=new ServerLevel();for(int i=0;i<5;i++){CampaignConstruction.prepare(l,a,0);tick(l,true);}for(int i=0;i<45;i++)tick(l,true);ok(l.cache.tickets.isEmpty(),"owner expiry");
  reset();l=new ServerLevel();ready=false;
  for(int i=0;i<160&&!ready;i++){ready=CampaignConstruction.prepareBounds(l,a,-64,-64,63,63);tick(l,true);}
  ok(ready&&l.cache.peak==64,"full 64-chunk footprint progresses with one physical request");
  ok(!CampaignConstruction.prepare(l,a,ChunkPos.asLong(99,99)),"65th chunk denied");
  CampaignConstruction.release(l,a);tick(l,true);ok(l.cache.tickets.isEmpty(),"full footprint releases");
  reset();l=new ServerLevel();l.server.mspt=30;
  ok(!CampaignConstruction.hasBudget(l),"normal budget remains conservative");
  CampaignConstruction.focus(l,1,0,0,100,0);
  ok(CampaignConstruction.hasBudget(l),"convoy makes progress at 30 ms");
  for(int x=0;x<4;x++)for(int z=0;z<4;z++)l.cache.loaded.add(ChunkPos.asLong(x,z));
  ok(CampaignConstruction.prepareRoad(l,a,0,0,63,63)&&l.cache.issued==0,"resident road requires no generation");
  l.cache.loaded.remove(ChunkPos.asLong(2,3));
  for(int i=0;i<12;i++){CampaignConstruction.prepareRoad(l,a,0,0,63,63);tick(l,true);}
  ok(l.cache.issued==1&&l.cache.tickets.size()==1,"only missing road chunk leased");
  l.server.mspt=40;ok(!CampaignConstruction.hasBudget(l),"convoy respects overload");
  reset();l=new ServerLevel();CampaignConstruction.focus(l,1,0,0,100,0);
  int available=0;
  for(int i=0;i<10;i++){l.server.tick=i;if(CampaignConstruction.localTurn(l))available++;}
  ok(available==8,"local sections use both road slots, leave two city slots");
  l.server.mspt=41;l.server.tick=12;ok(CampaignConstruction.localTurn(l),"short pressure recovery");
  l.server.tick=13;ok(!CampaignConstruction.localTurn(l),"recovery is rate limited");
  l.server.mspt=50;l.server.tick=15;ok(!CampaignConstruction.localTurn(l),"no local writes on overloaded server");
  l.server.mspt=15;l.server.tick=16;CampaignSavedData.INSTANCE.paused=true;
  ok(!CampaignConstruction.localTurn(l),"local sections cannot bypass pause");
  reset();l=new ServerLevel();l.server.mspt=30;
  for(int i=0;i<24;i++){CampaignConstruction.prepare(l,a,0);tick(l,true);}
  ok(l.cache.issued==1&&CampaignConstruction.prepare(l,a,0),"mainland city progresses under moderate load");
  CampaignConstruction.release(l,a);tick(l,true);
  ok(l.cache.tickets.isEmpty(),"recovery lease released");
  l.server.mspt=12;l.server.tick=60;
  ok(CampaignConstruction.cityTurn(l,true),"spare city time on road tick");
  CampaignConstruction.focus(l,1,0,0,100,0);
  l.server.tick=61;
  ok(!CampaignConstruction.cityTurn(l,true),"convoy keeps its road turns");
  reset();l=new ServerLevel();
  l.server.mspt=30;
  ok(CampaignConstruction.beginCities(l,true) && CampaignConstruction.cityAdmitted(l),"moderate slack");
  CampaignConstruction.endCities();
  ok(!CampaignConstruction.hasBudget(l),"moderate slice does not relax road budget");
  ok(MainlandBudget.cityNanos(25,false,false)==6000000L && MainlandBudget.cityNanos(32,false,false)==4000000L,"bounded recovery");
  l.server.mspt=10;
  ok(MainlandBudget.remaining(20000000,37000000,0)==1000000,"only actual slack");
  ok(MainlandBudget.remaining(20000000,41000000,0)==0,"late tick");
  ok(MainlandBudget.remaining(20000000,0,51000000)==2000000,"after hitch");
  ok(MainlandBudget.width(8,0,0,true)==1&&MainlandBudget.width(18,0,0,false)==2,"pressure and moderate");
  ok(MainlandBudget.width(8,31000000,0,false)==1&&MainlandBudget.width(8,0,40000000,false)==1,"backoff");
  CampaignConstruction.beginCities(l,true);
  for(int i=0;i<8;i++) CampaignConstruction.prepare(l,a,ChunkPos.asLong(i,0));
  CampaignConstruction.endCities();
  tick(l,false);waitIssued(l,4);ok(l.cache.issued==4,"city pipeline");
  tick(l,false);ok(l.cache.issued==4,"physical cap");
  CampaignConstruction.release(l,a);
  CampaignConstruction.prepare(l,b,ChunkPos.asLong(20,20));
  tick(l,false);ok(l.cache.issued==4,"withdrawal still counted");
  l.cache.finish();tick(l,false);waitIssued(l,5);
  ok(l.cache.issued==5,"resume single request");l.cache.finish();
  CampaignConstruction.release(l,b);tick(l,true);
  ok(l.cache.tickets.isEmpty(),"pipeline releases all");
  reset();System.out.println("PASS construction checks="+checks+"; actual scheduler/backend/queue, controlled asynchronous boundary; not live Forge");
 }
}
