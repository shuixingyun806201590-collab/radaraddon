package flightperf.trace;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.*;

/** Bounded standalone scheduling fixture for the actual diagnostic gate. */
public final class PlanningGateReview {
 static int checks;static AtomicInteger continued=new AtomicInteger();static AtomicBoolean interrupted=new AtomicBoolean();
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static Object field(String key)throws Exception{Field f=FlightPlanningGate.class.getDeclaredField(key);f.setAccessible(true);return f.get(null);}
 static long counter(String key)throws Exception{return ((AtomicLong)field(key)).get();}
 static long indexed(String key,int i)throws Exception{return ((AtomicLong[])field(key))[i].get();}
 static Thread call(int source,String name){Thread t=new Thread(()->{FlightPlanningGate.before(source);interrupted.set(Thread.currentThread().isInterrupted());continued.incrementAndGet();},name);t.start();return t;}
 static void join(Thread t)throws Exception{t.join(1000);if(t.isAlive()){FlightPlanningGate.release();t.interrupt();t.join(1000);throw new AssertionError("gate failed bounded release: "+t.getName());}checks++;}
 static void active(int source)throws Exception{long deadline=System.nanoTime()+1_000_000_000L;while(indexed("ACTIVE",source)==0&&System.nanoTime()<deadline)Thread.sleep(1);check(indexed("ACTIVE",source)==1,"target entered wait");}
 public static void main(String[] args)throws Exception{
  String scenario=args[0];Path out=Path.of(args[1]);Files.createDirectories(out);
  if(scenario.equals("default")||scenario.equals("run")){
   check(FlightPlanningGate.mode().equals("run"),"default run");FlightPlanningGate.phase(160);join(call(0,"radaraddon-campaign-roads"));join(call(1,"radaraddon-town-search"));
   check(indexed("CALLS",0)==0&&indexed("CALLS",1)==0,"run incurs no hold counters");
  }else{
   check(FlightPlanningGate.mode().equals("hold"),"requested hold");FlightPlanningGate.phase(159);join(call(0,"radaraddon-campaign-roads"));check(indexed("CALLS",0)==0,"before160 bypass");
   FlightPlanningGate.phase(160);
   check(((Long)field("MAX_HOLD_NS"))==45_000_000_000L,"45s bound constant");
   long initialDeadline=(Long)field("deadline");check(initialDeadline>System.nanoTime(),"deadline activated");
   for(String name:new String[]{"Server thread","Render thread","radaraddon-campaign-roads-extra","radaraddon-town-search-extra"})join(call(0,name));
   join(call(1,"radaraddon-campaign-roads"));join(call(0,"radaraddon-town-search"));join(call(2,"radaraddon-campaign-roads"));
   check(indexed("CALLS",0)==0&&indexed("CALLS",1)==0,"exact source and thread pair only");
   if(scenario.equals("phase")){
    Thread a=call(0,"radaraddon-campaign-roads"),b=call(1,"radaraddon-town-search");active(0);active(1);int before=continued.get();Thread.sleep(20);check(a.isAlive()&&b.isAlive()&&continued.get()==before,"original body deferred");
    FlightPlanningGate.phase(1000);join(a);join(b);check(continued.get()==before+2,"both original bodies resume once");check(indexed("WAIT_NS",0)>0&&indexed("WAIT_NS",1)>0,"completed waits measured");
   }else if(scenario.equals("interrupt")){
    Thread a=call(0,"radaraddon-campaign-roads");active(0);a.interrupt();join(a);check(interrupted.get(),"interrupt flag retained");check(counter("INTERRUPTS")==1,"interrupt counted");FlightPlanningGate.release();
   }else if(scenario.equals("timeout")){
    Thread a=call(0,"radaraddon-campaign-roads"),b=call(1,"radaraddon-town-search");active(0);active(1);
    Field f=FlightPlanningGate.class.getDeclaredField("deadline");f.setAccessible(true);f.setLong(null,System.nanoTime()-1);join(a);join(b);check(counter("TIMEOUTS")==1,"shared timeout expires once");
   }else if(scenario.equals("finish")){
    Thread a=call(0,"radaraddon-campaign-roads"),b=call(1,"radaraddon-town-search");active(0);active(1);FlightPlanningGate.finish(out);join(a);join(b);
    String report=Files.readString(out.resolve("planning-gate.txt"));check(report.contains("closed=true")&&report.contains("holding=false"),"finish releases before writing report");
   }else throw new AssertionError(scenario);
   check((Boolean)field("closed")&&!(Boolean)field("holding"),"permanently closed");
   long released=(Long)field("releasedNs");check(released>0,"release timestamp recorded");FlightPlanningGate.release();check((Long)field("releasedNs")==released,"release timestamp idempotent");
   FlightPlanningGate.phase(160);join(call(0,"radaraddon-campaign-roads"));check(!(Boolean)field("holding"),"later phase cannot revive");
   check(indexed("ACTIVE",0)==0&&indexed("ACTIVE",1)==0,"all waiters exited");
  }
  FlightPlanningGate.finish(out);System.out.println("PASS planning gate "+scenario+" checks="+checks);
 }
}
