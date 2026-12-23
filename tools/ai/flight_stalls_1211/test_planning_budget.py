"""Narrow actual planning budget checks; no Minecraft or whole-project build."""
from pathlib import Path
import json,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[3]
JAVA=r'''
package com.yourname.radaraddon.campaign;
import java.lang.reflect.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.LockSupport;
public class PlanningBudgetReview {
 static int checks;static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static Object active()throws Exception{Field f=CampaignPlanningBudget.class.getDeclaredField("ACTIVE");f.setAccessible(true);return ((ThreadLocal<?>)f.get(null)).get();}
 static void worked(CampaignPlanningBudget b,long ns)throws Exception{Field f=CampaignPlanningBudget.class.getDeclaredField("resumedAt");f.setAccessible(true);f.setLong(b,System.nanoTime()-ns);}
 public static void main(String[] args)throws Exception{
  check(CampaignPlanningBudget.restNanos(16_000_000L,false,true)==2_000_000L,"spare worker");
  check(CampaignPlanningBudget.restNanos(16_000_000L,false,false)==16_000_000L,"normal pacing");
  check(CampaignPlanningBudget.restNanos(16_000_000L,true,true)==64_000_000L,"flight overrides spare");
  long t=System.nanoTime();for(int i=0;i<10000;i++)CampaignPlanningBudget.checkpoint();check(System.nanoTime()-t<250_000_000,"unscoped checks do not park");check(active()==null,"no accidental scope");
  try(var b=CampaignPlanningBudget.open()){
   check(active()==b,"scope bound");AtomicReference<Throwable> failure=new AtomicReference<>();Thread child=new Thread(()->{try{check(active()==null,"scope not inherited");CampaignPlanningBudget.checkpoint();try(var own=CampaignPlanningBudget.open()){check(active()==own,"independent child scope");}check(active()==null,"child cleanup");}catch(Throwable e){failure.set(e);}});child.start();child.join(1000);check(!child.isAlive()&&failure.get()==null,"thread isolation");check(active()==b,"child does not clear parent scope");
   try{CampaignPlanningBudget.open();throw new AssertionError("nested accepted");}catch(IllegalStateException expected){check(active()==b,"nested refusal preserves owner");}
   worked(b,30_000_000);LockSupport.unpark(Thread.currentThread());t=System.nanoTime();CampaignPlanningBudget.checkpoint();long rested=System.nanoTime()-t;check(rested>=25_000_000&&rested<750_000_000,"rest charges elapsed work even with pending permit");System.out.println("REST_NS="+rested);
   t=System.nanoTime();CampaignPlanningBudget.checkpoint();check(System.nanoTime()-t<100_000_000,"fresh batch below threshold");
   worked(b,30_000_000);Thread.currentThread().interrupt();t=System.nanoTime();CampaignPlanningBudget.checkpoint();check(Thread.currentThread().isInterrupted(),"preexisting interrupt preserved");check(System.nanoTime()-t<100_000_000,"interrupt skips rest");Thread.interrupted();
  }check(active()==null,"normal cleanup");
  RuntimeException sentinel=new RuntimeException("fixture");try(var b=CampaignPlanningBudget.open()){throw sentinel;}catch(RuntimeException e){check(e==sentinel,"original exception preserved");}check(active()==null,"exception cleanup");
  AtomicBoolean retained=new AtomicBoolean();AtomicReference<Throwable> failure=new AtomicReference<>();Thread sleeper=new Thread(()->{try(var b=CampaignPlanningBudget.open()){worked(b,500_000_000);CampaignPlanningBudget.checkpoint();retained.set(Thread.currentThread().isInterrupted());}catch(Throwable e){failure.set(e);}});sleeper.start();long until=System.nanoTime()+1_000_000_000;while(sleeper.getState()!=Thread.State.TIMED_WAITING&&System.nanoTime()<until)Thread.yield();check(sleeper.getState()==Thread.State.TIMED_WAITING,"actual rest entered");sleeper.interrupt();sleeper.join(1000);check(!sleeper.isAlive()&&failure.get()==null&&retained.get(),"during-rest interrupt returns with flag");
  check(active()==null,"final main scope empty");System.out.println("PASS planning budget checks="+checks);
 }
}
'''
def main():
    java='java'
    with tempfile.TemporaryDirectory(prefix='planning-budget-independent-') as td:
        td=Path(td);f=td/'PlanningBudgetReview.java';f.write_text(JAVA,encoding='utf-8')
        pressure=td/'FlightWorkPressure.java'
        pressure.write_text('package com.yourname.radaraddon.world; public class FlightWorkPressure {public static boolean active(){return false;}}',encoding='utf-8')
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-d',str(td),str(ROOT/'src/main/java/com/yourname/radaraddon/campaign/CampaignPlanningBudget.java'),str(ROOT/'src/main/java/com/yourname/radaraddon/world/BackgroundBudget.java'),str(f),str(pressure)],check=True)
        subprocess.run([java,'-ea','-cp',str(td),'com.yourname.radaraddon.campaign.PlanningBudgetReview'],check=True,timeout=5)
    print('LIMIT: standalone helper timing/thread semantics; planner slice/result reasoning reviewed separately, no game performance claim')
if __name__=='__main__':main()
