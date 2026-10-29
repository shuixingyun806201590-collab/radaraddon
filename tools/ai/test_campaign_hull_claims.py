"""CZ-2 (user 10-27 "控制区的争夺 有时候会刷出错误类型的ai…战斗机能空投物资到节点而且是直升机的逻辑"; latest.log 14:02-14:12).

Root cause in the log: after the restart the ch53-2 stronghold transport still held ship 689 although TAOV had parked 689 in its pool.
TAOV then built a jh17 (14:03:32) and later a noxes-FOX2 (14:09:53) on 689; two campaign units held one hull, the transport's
helicopter logic flew the fighter to the node and dropped its pallet, and the fighter's own pilot was taken and released every tick.

1. The real CampaignHullClaims.judge on the log case and its neighbours (parked hull, two holders with and without a slug, three
   holders, dead units, virtual units). Mutants of the real source (no pool check / no slug preference / no FORGET) must fail.
2. Source contracts: schedule() reclaims first, reclaimHulls feeds judge from TAOV's fresh pool list, bind() detaches other holders,
   lose() releases pilot/slug only for a pooled hull, revert keeps the keeper's velocity.
Run: python tools/ai/test_campaign_hull_claims.py
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


HARNESS = r'''package com.yourname.radaraddon.campaign;
import java.util.*;
public class HullClaimsTest {
 static int checks;
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static final int K=CampaignHullClaims.KEEP,P=CampaignHullClaims.LOSE_POOLED,T=CampaignHullClaims.LOSE_TAKEN,F=CampaignHullClaims.FORGET;
 static int[] judge(long[] ship,boolean[] alive,boolean[] real,boolean[] slugged,Long...parked){
  return CampaignHullClaims.judge(ship,alive,real,slugged,new HashSet<>(Arrays.asList(parked)));
 }
 static boolean[] b(boolean...v){return v;}
 static void same(int[] got,int[] want,String why){check(Arrays.equals(got,want),why+" got="+Arrays.toString(got)+" want="+Arrays.toString(want));}
 public static void main(String[] a){
  // 14:02 restart: ch53-2 transport (LIVE on 689) while TAOV lists 689 as free.
  same(judge(new long[]{689},b(true),b(true),b(false),689L),new int[]{P},"pooled: a live unit gives up a hull TAOV lists as free");
  // 14:03:32 TAOV built the jh17 on 689 (slug ai_campaign_<jh17>); the transport was met first and still thinks it holds 689.
  same(judge(new long[]{689,689},b(true,true),b(true,true),b(false,true)),new int[]{T,K},"slugged: the unit TAOV built on the hull keeps it, the stale holder loses it");
  same(judge(new long[]{689,689},b(true,true),b(true,true),b(true,false)),new int[]{K,T},"slugged first: order does not matter");
  same(judge(new long[]{689,689},b(true,true),b(true,true),b(false,false)),new int[]{K,T},"no slug on either: the first met keeps it");
  same(judge(new long[]{5,5,5},b(true,true,true),b(true,true,true),b(false,true,false)),new int[]{T,K,T},"three holders: only the slugged one keeps it");
  same(judge(new long[]{5,5},b(true,true),b(true,true),b(false,true),5L),new int[]{P,P},"parked beats slug: both give it back to the pool");
  // Dead units only forget (their cleanup would delete a hull someone else flies or TAOV reuses).
  same(judge(new long[]{689,689},b(false,true),b(true,true),b(false,true)),new int[]{F,K},"dead unit forgets a hull a live unit flies");
  same(judge(new long[]{689},b(false),b(true),b(false),689L),new int[]{F},"dead unit forgets a parked hull");
  same(judge(new long[]{77},b(false),b(true),b(false)),new int[]{K},"dead unit keeps its own wreck (schedule deletes it)");
  // Virtual units are not judged; independent hulls are untouched.
  same(judge(new long[]{689,689},b(true,true),b(false,true),b(false,false)),new int[]{K,K},"a virtual unit with a stale id is left alone");
  same(judge(new long[]{1,2,0,3},b(true,true,true,true),b(true,true,false,true),b(false,false,false,false),99L),new int[]{K,K,K,K},"distinct hulls: nobody loses anything");
  same(judge(new long[0],b(),b(),b()),new int[0],"no units");
  System.out.println("PASS "+checks+" CampaignHullClaims.judge cases");
 }
}'''

MUTANTS = [
    ("no pool check", "if (parked.contains(ship[i])) {", "if (false && parked.contains(ship[i])) {",
     "pooled: a live unit gives up"),
    ("no slug preference", "int keep = slugged[i] && !slugged[prior] ? i : prior;", "int keep = prior;",
     "slugged: the unit TAOV built"),
    ("no FORGET", "if (ship[i] > 0 && !alive[i] &&", "if (false && ship[i] > 0 && !alive[i] &&",
     "dead unit forgets"),
]


def run(source):
    javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory(prefix="hull-claims-") as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/campaign"
        pkg.mkdir(parents=True)
        (pkg / "CampaignHullClaims.java").write_text(source, encoding="utf-8")
        (pkg / "HullClaimsTest.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out"), *map(str, pkg.glob("*.java"))],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            raise RuntimeError(c.stderr)
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.campaign.HullClaimsTest"],
                              capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)


claims = (SRC / "campaign/CampaignHullClaims.java").read_text(encoding="utf-8")
if not shutil.which("javac") or not shutil.which("java"):
    print("SKIP runtime: no JDK")
else:
    r = run(claims)
    print(r.stdout, end="")
    check(r.returncode == 0, "real CampaignHullClaims passes every case" + ("" if r.returncode == 0 else " " + r.stderr[-400:]))
    for name, old, new, reason in MUTANTS:
        check(claims.count(old) == 1, "mutant site present: " + name)
        m = run(claims.replace(old, new))
        check(m.returncode != 0 and reason in m.stderr, "mutant caught: " + name)

bodies = (SRC / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
bridge = (SRC / "arena/TaovAiBridge.java").read_text(encoding="utf-8")
sched = bodies.split("public static void schedule(ServerLevel l,CampaignSavedData d){")[1]
# DIM-1: exiles (lets go of hulls in another dimension, never flies them) may run first; ownership is still settled before any use.
check(sched.lstrip().startswith("reclaimHulls(l,d);") or sched.lstrip().startswith("exiles(l,d);\n        reclaimHulls(l,d);"),
      "schedule() settles hull ownership before anything uses shipId")
reclaim = bodies.split("static void reclaimHulls(ServerLevel l,CampaignSavedData d){")[1].split("private static String keeper(")[0]
check("TaovAiBridge.availableNow()" in reclaim and "CampaignHullClaims.judge(ship,alive,real,slugged,parked)" in reclaim,
      "reclaimHulls feeds judge from TAOV's fresh pool list")
check('lose(l,d,u,"parked in TAOV\'s pool",true)' in reclaim and "LOSE_TAKEN)lose(l,d,u," in reclaim and ",false);" in reclaim,
      "pooled verdict tears the unit's hooks off, taken verdict does not")
check("u.shipId=0;d.shipsChanged();d.setDirty();" in reclaim and "VS2ShipOps" not in reclaim and "discardAi" not in reclaim,
      "a dead unit only forgets: nothing deletes a hull in reclaimHulls")
lose = bodies.split("private static void lose(")[1].split("public static String reconcile(")[0]
check('if(pooled){POOLED.add(id);CampaignAiPilots.release(l,id,null,"TAOV池");release(l,id);}' in lose and "revert(l,d,u,pooled)" in lose,
      "lose(): pilot, DeadlyStrike, far-keep and slug go back only for a pooled hull")
check("u.spawnRetryAt=d.clock+REPOOL_DELAY" in lose, "a unit that lost its hull is rebuilt soon on a hull of its own")
revert = bodies.split("private static void revert(ServerLevel l,CampaignSavedData d,CampaignUnit u,boolean ownHull){")[1].split("}")[0]
check("if(u.shipId>0&&ownHull)com.yourname.radaraddon.vs2.KinematicShipVelocity.remove(u.shipId)" in revert,
      "revert keeps the keeper's kinematic velocity when the hull is not the unit's own")
bind = bodies.split("private static boolean bind(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){")[1].split("vs.setSlug(slug(u));")[0]
check("if(x!=u&&x.shipId==u.shipId){" in bind and 'lose(l,d,x,"TAOV built unit "+u.contact+" on it",false)' in bind,
      "bind(): whoever else holds the hull TAOV just built on lets go")
avail = bridge.split("public static java.util.Set<Long> availableNow() {")[1].split("public static int availableInDimension(")[0]
check("listAvailableAI.invoke(manager)" in avail and "POOLED" not in avail, "availableNow reads TAOV's list fresh, not the 1 s cache")
print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
