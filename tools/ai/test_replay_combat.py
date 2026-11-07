"""Exercise the production per-world journal and per-segment recorder clock without Forge."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

SRC = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/observer"
PROBE = r"""
package com.yourname.radaraddon.observer;
import java.util.*;
public class CombatProbe {
 static int checks;
 static void ok(boolean condition,String why){if(!condition)throw new AssertionError(why);checks++;}
 static ReplayCombatEvent lock(long ms,String sensor,long target,double range){
  return new ReplayCombatEvent(ms,ReplayCombatEvent.LOCK,sensor,0,target,null,1,2,3,range,2,3);
 }
 public static void main(String[] args){
  var j=new ReplayCombatJournal();var tape=new ReplayCombatTape();
  j.lock(lock(100,"a",11,7),200);j.lock(lock(100,"b",11,7),500);
  j.lock(lock(100,"far",12,10000),600);
  var first=j.capture(-1,150,0,0,0,8192);tape.sample(first,0);
  ok(first.changes().isEmpty()&&tape.size()==2,"new observer gets only currently held in-range locks");
  j.lock(lock(175,"b",11,8),500);
  var hit=new ReplayCombatEvent(180,ReplayCombatEvent.HIT,"",2,11,new UUID(7,1),0,0,0,6,2,1);
  j.terminal(hit);j.terminal(hit);
  var next=j.capture(first.cursor(),200,0,0,0,8192);tape.sample(next,50);tape.sample(next,50);
  ok(tape.size()==3&&tape.events().get(2).timeMillis()==30,"capture uses server event time and repeated batch never doubles a hit");
  var expired=j.capture(next.cursor(),250,0,0,0,8192);tape.sample(expired,100);
  ok(tape.size()==4&&tape.events().get(3).sensorKey().equals("a")&&tape.events().get(3).kind()==ReplayCombatEvent.UNLOCK,
      "expiring one sensor leaves the other on the same target");
  tape.sample(first,150);ok(tape.size()==4,"earlier batch cannot resurrect a stale lock");
  var part=new ReplayCombatTape();part.sample(j.capture(-1,250,0,0,0,8192),0);
  ok(part.size()==1&&part.events().get(0).sensorKey().equals("b")&&part.end()==0,"new segment restores only still-held locks at zero");
  var far=j.capture(expired.cursor(),260,10000,2,3,100);part.sample(far,10);
  ok(far.locks().isEmpty()&&part.size()==2&&part.events().get(1).kind()==ReplayCombatEvent.UNLOCK,"both ends must lie within observer scope");
  j.lock(lock(280,"b",13,9),440);
  var changed=j.capture(expired.cursor(),300,0,0,0,8192);tape.sample(changed,150);
  ok(tape.events().get(4).kind()==ReplayCombatEvent.UNLOCK&&tape.events().get(5).targetShip()==13,"retarget closes previous lock first");
  j.terminal(new ReplayCombatEvent(310,ReplayCombatEvent.DESTROYED,"",0,11,null,7,2,3,7,2,3));
  var end=j.capture(changed.cursor(),320,0,0,0,8192);tape.sample(end,170);
  ok(tape.events().get(6).kind()==ReplayCombatEvent.DESTROYED&&tape.events().get(6).munition()==null,"destroyed hull may have unknown killer");
  ok(tape.events().stream().filter(e->e.kind()==ReplayCombatEvent.HIT).count()==1,"hit and actual loss kept separate");
  for(int i=0;i<3000;i++)j.terminal(new ReplayCombatEvent(330,ReplayCombatEvent.HIT,"",2,11,new UUID(77,i),0,0,0,7,2,3));
  var busy=j.capture(end.cursor(),340,0,0,0,8192);
  ok(busy.changes().size()==ReplayCombatBatch.MAX_CHANGES,"burst stays within packet bound");
  ok(busy.changes().get(0).munition().getLeastSignificantBits()==3000-ReplayCombatBatch.MAX_CHANGES,"recent bounded journal prioritizes new observations");
  var pool=new ReplayCombatJournal();
  var loss=new ReplayCombatEvent(5000,ReplayCombatEvent.DESTROYED,"",0,33,null,0,1,0,0,1,0);
  pool.terminal(loss);pool.terminal(loss);
  pool.terminal(loss.at(5950,ReplayCombatEvent.DESTROYED));
  var firstDeath=pool.capture(0,5950,0,0,0,8192);
  ok(firstDeath.changes().size()==1 && firstDeath.changes().get(0).timeMillis()==5000,"duplicate destruction callbacks in the same tick and first 20 ticks merge");
  pool.terminal(loss.at(6000,ReplayCombatEvent.DESTROYED));
  var reused=pool.capture(firstDeath.cursor(),6000,0,0,0,8192);
  ok(reused.changes().size()==1 && reused.changes().get(0).targetShip()==33,"a fresh confirmed loss of the pooled ship ID is recorded after 20 ticks");
  pool.terminal(hit.at(6100,ReplayCombatEvent.HIT));pool.terminal(hit.at(12100,ReplayCombatEvent.HIT));
  ok(pool.capture(reused.cursor(),12100,0,0,0,8192).changes().size()==1,"the same munition UUID hitting the same target remains deduplicated");
  System.out.println("PASS "+checks+" production combat journal/record clock checks");
 }
}
"""


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="replay-combat-") as tmp:
        path = Path(tmp)
        probe = path / "CombatProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        sources = [SRC / f"ReplayCombat{name}.java" for name in ("Event", "Batch", "Tape", "Journal")]
        subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", path, *sources, probe], check=True)
        subprocess.run([java, "-cp", path, "com.yourname.radaraddon.observer.CombatProbe"], check=True)


if __name__ == "__main__":
    main()
