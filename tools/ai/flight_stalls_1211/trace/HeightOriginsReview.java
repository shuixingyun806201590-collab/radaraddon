package flightperf.trace;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

/** Independent fixture: real instrumentation bodies, counted game operations. */
public final class HeightOriginsReview {
 static int checks;
 static void check(boolean v,String label){checks++;if(!v)throw new AssertionError(label);}
 static Object invoke(String cls,String name,Object... args)throws Throwable{
  for(Method m:Class.forName("flightperf.trace.mixin."+cls).getDeclaredMethods())if(m.getName().equals(name)){
   m.setAccessible(true);try{return m.invoke(null,args);}catch(InvocationTargetException e){throw e.getCause();}
  }throw new AssertionError(name);
 }
 static long field(String name)throws Exception{Field f=FlightHeightTrace.class.getDeclaredField(name);f.setAccessible(true);return ((Number)f.get(null)).longValue();}
 static String health(Path p)throws Exception{return Files.readString(p.resolve("height-health.txt"));}
 public static void main(String[] args)throws Throwable{
  Path out=Path.of(args[1]);Files.createDirectories(out);FlightHeightTrace.phase(160);
  if(args[0].equals("off")){
   check(FlightHeightTrace.beginRequest(1,4,3)==null,"disabled request");
   Object job=new Object();FlightHeightTrace.offering(job);FlightHeightTrace.offered(job,true);
   check(FlightHeightTrace.beginWork(job)==null,"disabled worker");check(field("offers")==0,"disabled counters");
  }else if(args[0].equals("limits")){
   for(int i=0;i<4100;i++)FlightHeightTrace.offering(new Object());
   check(field("tagDrops")==4,"bounded tags");
   for(int i=0;i<20004;i++){Object j=new Object();FlightHeightTrace.endWork(FlightHeightTrace.beginWork(j),1);}
   check(field("rowDrops")==4,"bounded completed rows");check(field("active")==0,"worker exits balanced");
  }else if(args[0].equals("offerCutoff")){
   Object job=new Object();var queue=new LinkedBlockingDeque<Object>();
   Operation<Boolean> cutoff=a->{FlightHeightTrace.endWork(FlightHeightTrace.beginWork(job),1);try{FlightHeightTrace.finish(out);}catch(Exception e){throw new RuntimeException(e);}return true;};
   check((Boolean)invoke("HeightQueueMixin","traceLast",queue,job,cutoff),"cutoff does not alter offer");
   check(health(out).contains("openOffersAtFinish=1"),"mid-offer snapshot disclosed despite completed worker");
  }else if(args[0].equals("normal")){
   var level=new net.minecraft.server.level.ServerLevel();var pos=new net.minecraft.world.phys.Vec3(0,0,0);var velocity=new net.minecraft.world.phys.Vec3(3,0,4);
   int[] calls={0};RuntimeException sentinel=new RuntimeException("original failure");
   Operation<Integer> accepted=a->{calls[0]++;check(a[0]==level&&a[1]==pos&&a[2]==velocity,"arguments retained");return 7;};
   check((Integer)invoke("HeightCampaignMixin","traceExplicit",level,pos,velocity,accepted)==7&&calls[0]==1,"explicit exact once/return");
   Operation<Integer> failed=a->{calls[0]++;throw sentinel;};
   try{invoke("HeightProviderMixin","traceRequest",level,pos,velocity,failed);throw new AssertionError("exception swallowed");}catch(RuntimeException e){check(e==sentinel,"original exception identity");}
   check(calls[0]==2,"failed original once");
   Operation<com.yourname.radaraddon.munition.terrain.TerrainResult> query=a->{check(FlightHeightTrace.querySource()==2,"main context set");throw sentinel;};
   try{invoke("HeightCampaignMixin","traceMain",level,pos,velocity,9L,true,null,query);}catch(RuntimeException e){check(e==sentinel,"main original exception");}
   check(FlightHeightTrace.querySource()==3,"main context cleared by finally");
   boolean old=FlightHeightTrace.enterMain();try{invoke("HeightCampaignMixin","traceMain",level,pos,velocity,9L,true,null,query);}catch(RuntimeException e){check(FlightHeightTrace.querySource()==2,"nested main restored");}finally{FlightHeightTrace.exitMain(old);}
   Object job=new Object();var req=FlightHeightTrace.beginRequest(2,12,16);var queue=new LinkedBlockingDeque<Object>();
   Operation<Boolean> racing=a->{check(a[0]==queue&&a[1]==job,"queue receiver and job retained");
    Thread worker=new Thread(()->FlightHeightTrace.endWork(FlightHeightTrace.beginWork(job),1));worker.start();try{worker.join();}catch(InterruptedException e){throw new RuntimeException(e);}return true;};
   check((Boolean)invoke("HeightQueueMixin","traceLast",queue,job,racing),"accepted offer return");
   FlightHeightTrace.enqueueResult(1);FlightHeightTrace.enqueueResult(0);FlightHeightTrace.enqueueResult(-1);
   FlightHeightTrace.requestResult(req,1);FlightHeightTrace.endRequest(req);
   check(field("missingTags")==0,"tag exists before worker can race");check(field("offers")==1,"successful offer counted once");
   check(!(Boolean)invoke("HeightQueueMixin","traceFirst",queue,new Object(),(Operation<Boolean>)a->false),"failed offer return");
   try{invoke("HeightQueueMixin","traceLast",queue,new Object(),(Operation<Boolean>)a->{throw sentinel;});}catch(RuntimeException e){check(e==sentinel,"offer throws original");}
   check(field("offerFailed")==2,"false and throw counted");
   var actualJob=new com.yourname.radaraddon.munition.terrain.AmmoHeightJob();FlightHeightTrace.offering(actualJob);FlightHeightTrace.offered(actualJob,true);
   Operation<com.yourname.radaraddon.munition.terrain.AmmoHeightSample> sample=a->{check(a.length==1&&a[0]==actualJob,"static sample has no receiver argument");return new com.yourname.radaraddon.munition.terrain.AmmoHeightSample(55);};
   check(((com.yourname.radaraddon.munition.terrain.AmmoHeightSample)invoke("HeightWorkerMixin","traceWork",actualJob,sample)).maxHeight()==55,"worker return retained");
   FlightHeightTrace.beginRequest(1,1,0);FlightHeightTrace.beginWork(new Object()); // intentionally incomplete at cutoff
  }
  FlightHeightTrace.finish(out);
  if(args[0].equals("normal")){
   String h=health(out);check(h.contains("activeAtFinish=1"),"unfinished worker disclosed");
   check(h.contains("openRequestsAtFinish=1"),"unfinished request disclosed");
   String before=Files.readString(out.resolve("height-jobs.csv"));FlightHeightTrace.phase(200);check(FlightHeightTrace.beginRequest(1,1,0)==null,"finish never reactivates");
   FlightHeightTrace.finish(out);check(before.equals(Files.readString(out.resolve("height-jobs.csv"))),"finish idempotent preserving completed rows");
  }
  System.out.println("PASS height origin "+args[0]+" checks="+checks);
 }
}
