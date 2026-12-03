"""PERF-PHYS 11-06: campaign warship kept from TAOV's OUT_OF_RANGE pooling, big pooled hulls purged, light PhysTPS sampler names ships.

Runs the pure classes (SrgInvoke, CampaignPoolPurge, PhysSuspectRank) with javac + java and checks mutants are caught; guards the
world-side wiring on the real sources. Game code is not compiled here (no Minecraft classpath): wiring is source-checked only.
"""
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


HARNESS = r'''
package perftest;
import com.yourname.radaraddon.ai.SrgInvoke;
import com.yourname.radaraddon.deadlystrike.DsMissileShipIdentity;
import com.yourname.radaraddon.campaign.CampaignPoolPurge;
import com.yourname.radaraddon.vs2.PhysSuspectRow;
import com.yourname.radaraddon.vs2.PhysSuspectRank;
import java.util.*;
public class PerfShipPhysTest {
  static int fails;
  static void ok(boolean c, String why){ if(!c){ System.err.println("FAIL " + why); fails++; } else System.out.println("ok " + why); }
  /** Shipped-jar block entity: Minecraft's getLevel only exists under its SRG name. */
  public static class SrgBe { public Object m_58904_(){ return "level"; } }
  public static class DevBe { public Object getLevel(){ return "dev"; } }
  public static class NoBe { }
  static PhysSuspectRow row(long id, double t, int f, boolean st, boolean pool){
    return new PhysSuspectRow(id, "s"+id, t*1000, 100, f, st, pool, 100, 64);
  }
  public static void main(String[] a){
    ok("level".equals(SrgInvoke.first(new SrgBe(), "getLevel", "m_58904_")), "srg: SRG-named getLevel found");
    ok("dev".equals(SrgInvoke.first(new DevBe(), "getLevel", "m_58904_")), "srg: dev name found first");
    ok(SrgInvoke.first(new NoBe(), "getLevel", "m_58904_") == null, "srg: none -> null");
    ok(SrgInvoke.first(null, "getLevel") == null, "srg: null target");

    ok(CampaignPoolPurge.worth(7753) && !CampaignPoolPurge.worth(584) && !CampaignPoolPurge.worth(0), "purge: only big hulls queued");
    int W=CampaignPoolPurge.WAIT,P=CampaignPoolPurge.PURGE,D=CampaignPoolPurge.DROP;
    ok(CampaignPoolPurge.judge(100,100,true,true,false,false)==W, "purge: waits for TAOV's discard to finish");
    ok(CampaignPoolPurge.judge(140,100,true,true,false,false)==P, "purge: parked big hull purged");
    ok(CampaignPoolPurge.judge(140,100,true,false,false,false)==D, "purge: not parked (TAOV's own AI now) left alone");
    ok(CampaignPoolPurge.judge(140,100,true,true,true,false)==D, "purge: a campaign unit holds it again");
    ok(CampaignPoolPurge.judge(140,100,false,true,false,false)==P, "purge: cached hull missing but pool record remains; confirm before cleanup");
    ok(CampaignPoolPurge.judge(140,100,false,false,false,false)==D, "purge: no hull or pool record remains");
    ok(CampaignPoolPurge.judge(140,100,false,true,true,false)==D, "purge: missing cached hull cannot bypass new owner");
    ok(CampaignPoolPurge.judge(140,100,true,true,false,true)==W, "purge: player aboard waits");
    ok(CampaignPoolPurge.judge(100+CampaignPoolPurge.GIVE_UP+1,100,true,true,false,true)==D, "purge: gives up");
    ok(CampaignPoolPurge.judge(50,100,true,true,false,false)==D, "purge: clock went back");

    List<PhysSuspectRow> rows = new ArrayList<>();
    for (int i=1;i<=10;i++) rows.add(row(i, i*10, 0, false, false));       // 10..100 t
    rows.add(row(159, 9165, 0, true, true));                                // pooled xgetl, static
    rows.add(row(182, 9165, 40, false, false));                              // live xgetl
    rows.add(row(500, 20000, 0, true, false));                               // big static building
    rows.add(row(77, 5, 900, false, false));                                 // light, pushed hard
    List<PhysSuspectRow> p = PhysSuspectRank.pick(rows);
    ok(p.size() == PhysSuspectRank.TOP, "rank: TOP rows");
    ok(p.get(0).id() == 159, "rank: heavy pooled hull first even when static");
    ok(p.stream().anyMatch(r -> r.id()==182), "rank: live heavy dynamic hull listed");
    ok(p.stream().anyMatch(r -> r.id()==77), "rank: most-pushed body listed");
    ok(p.stream().noneMatch(r -> r.id()==500) || p.indexOf(p.stream().filter(r->r.id()==500).findFirst().get()) > p.indexOf(p.stream().filter(r->r.id()==182).findFirst().get()), "rank: dynamic before static");
    ok(new HashSet<>(p.stream().map(PhysSuspectRow::id).toList()).size()==p.size(), "rank: no duplicates");
    ok(PhysSuspectRank.pick(List.of()).isEmpty() && PhysSuspectRank.pick(null).isEmpty(), "rank: empty");
    String tag = PhysSuspectRank.tag(rows.get(10));
    ok(tag.contains("POOL") && tag.contains("m9165t") && tag.length() <= 48, "tag: pool + mass, <=48 chars: " + tag);
    ok(PhysSuspectRank.line(p).startsWith("#159 s159 "), "line: id + name first");
    // MS-ID: same ship id, xgetl then another blueprint
    ok(DsMissileShipIdentity.decide(null, "xgetl", ""), "msid: TAOV AI_INFO xgetl is a missile ship");
    ok(!DsMissileShipIdentity.decide(null, "swallow_t", "default-xgetl"), "msid: new tenant swallow_t not a missile ship despite old xgetl schematic");
    ok(DsMissileShipIdentity.decide("default:xgetl", "", ""), "msid: campaign xgetl");
    ok(!DsMissileShipIdentity.decide("default:noxes-FOX3", "xgetl", ""), "msid: campaign blueprint wins over AI_INFO");
    ok(DsMissileShipIdentity.decide(null, "", "default-xgetl"), "msid: no AI network falls back to the yard schematic");
    ok(DsMissileShipIdentity.needsYardScan(null, "") && !DsMissileShipIdentity.needsYardScan(null, "jh17"), "msid: yard scan only without names");
    ok(DsMissileShipIdentity.named("ai_campaign_x-xgetl") && !DsMissileShipIdentity.named("xgetl2") && !DsMissileShipIdentity.named(null), "msid: named()");
    if (fails > 0) { System.err.println(fails + " failed"); System.exit(1); }
  }
}
'''

FILES = {
    "com/yourname/radaraddon/ai/SrgInvoke.java": J / "ai/SrgInvoke.java",
    "com/yourname/radaraddon/campaign/CampaignPoolPurge.java": J / "campaign/CampaignPoolPurge.java",
    "com/yourname/radaraddon/vs2/PhysSuspectRow.java": J / "vs2/PhysSuspectRow.java",
    "com/yourname/radaraddon/vs2/PhysSuspectRank.java": J / "vs2/PhysSuspectRank.java",
    "com/yourname/radaraddon/deadlystrike/DsMissileShipIdentity.java": J / "deadlystrike/DsMissileShipIdentity.java",
}

# (file key, old, new, expected failure text)
MUTANTS = [
    ("com/yourname/radaraddon/ai/SrgInvoke.java", "for (String name : names) {", "for (String name : new String[]{names[0]}) {",
     "srg: SRG-named getLevel found"),
    ("com/yourname/radaraddon/campaign/CampaignPoolPurge.java", "if (!parked) return DROP;", "",
     "purge: not parked"),
    ("com/yourname/radaraddon/campaign/CampaignPoolPurge.java", "if (heldByUnit || (!shipExists && !parked)) return DROP;", "if (!shipExists && !parked) return DROP;",
     "purge: a campaign unit holds it again"),
    ("com/yourname/radaraddon/campaign/CampaignPoolPurge.java", "if (playerAboard) return WAIT;", "",
     "purge: player aboard waits"),
    ("com/yourname/radaraddon/campaign/CampaignPoolPurge.java", "if (now - queued < DELAY) return WAIT;", "",
     "purge: waits for TAOV's discard"),
    ("com/yourname/radaraddon/vs2/PhysSuspectRank.java", "live.stream().filter(r -> r.pooled() && r.massKg() >= POOL_HEAVY_KG).sorted(heavy).forEach(r -> add(out, r));", "",
     "rank: heavy pooled hull first"),
    ("com/yourname/radaraddon/vs2/PhysSuspectRank.java", "if (add(out, r)) added++;\n\t\t}\n\t\treturn out;", "if (false) added++;\n\t\t}\n\t\treturn out;",
     "rank: most-pushed body listed"),
    ("com/yourname/radaraddon/vs2/PhysSuspectRank.java", "Comparator.comparing(PhysSuspectRow::isStatic).thenComparing(heavy)", "heavy",
     "rank: dynamic before static"),
    ("com/yourname/radaraddon/deadlystrike/DsMissileShipIdentity.java",
     "if (aiInfoName != null && !aiInfoName.isBlank()) return named(aiInfoName);", "",
     "msid: new tenant swallow_t"),
    ("com/yourname/radaraddon/deadlystrike/DsMissileShipIdentity.java",
     "if (campaignBlueprint != null && !campaignBlueprint.isBlank()) return named(campaignBlueprint);", "",
     "msid: campaign blueprint wins"),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory(prefix="perf-ship-phys-") as tmp:
        t = pathlib.Path(tmp)
        for rel, text in srcs.items():
            f = t / "src" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        h = t / "src/perftest/PerfShipPhysTest.java"
        h.parent.mkdir(parents=True, exist_ok=True)
        h.write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            return c
        return subprocess.run([java, "-cp", str(t / "out"), "perftest.PerfShipPhysTest"],
                              capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)


real = {rel: p.read_text(encoding="utf-8") for rel, p in FILES.items()}
if not shutil.which("javac") or not shutil.which("java"):
    print("SKIP runtime: no JDK")
else:
    r = run(real)
    print(r.stdout, end="")
    check(r.returncode == 0, "real pure classes pass" + ("" if r.returncode == 0 else " " + r.stderr[-600:]))
    for rel, old, new, reason in MUTANTS:
        src = real[rel]
        check(src.count(old) == 1, "mutant site present: " + old[:50])
        m = run({**real, rel: src.replace(old, new)})
        check(m.returncode != 0 and reason in (m.stderr + m.stdout), "mutant caught: " + reason)

# ---- wiring on the real sources (not compiled here) ----
far = (J / "ai/AiFarKeep.java").read_text(encoding="utf-8")
lvl = far.split("static Object levelOf(Object be) {")[1].split("}")[0]
check("instanceof net.minecraft.world.level.block.entity.BlockEntity b) return b.getLevel();" in lvl,
      "AiFarKeep.levelOf calls BlockEntity.getLevel directly (reobf maps it)")
check('SrgInvoke.first(be, "getLevel", "m_58904_")' in lvl, "AiFarKeep.levelOf falls back to the SRG name")
check('getMethod("getLevel").invoke' not in far, "AiFarKeep has no bare getMethod(\"getLevel\") left (SRG names in the shipped jar)")
keep = far.split("public static boolean keepFromManager(Object be) {")[1].split("/** Drop this ship's follow ticket")[0]
check('note(id, lvl == null ? "no_level" : "not_ours");' in keep and 'note(id, campaign ? "campaign" : "owned");' in keep,
      "keepFromManager records its verdict for the pool log")
camp = far.split("public static void keepCampaign(ServerLevel sl, Object ship, long id) {")[1].split("}")[0]
check("bumpManagers(ship);" in camp and "noteOurs(sl, id);" in camp, "keepCampaign bumps TAOV managers on the hull")

bodies = (J / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
runtime = (J / "campaign/CampaignRuntime.java").read_text(encoding="utf-8")
check("if(u.live()&&d.clock%20==7)CampaignBodies.keepFromTaov(l,u);" in runtime, "every live unit (shells too) gets the keep heartbeat")
bind = bodies.split("private static boolean bind(")[1].split("private static boolean virtualize(")[0]
check(bind.find("AiFarKeep.keepCampaign(l,ship,u.shipId)") > bind.find('u.representation="LIVE"') > 0,
      "bind keeps the hull right after it goes LIVE")
hook = bodies.split("public static boolean blocksPoolDiscard(long id){")[1].split("static final List<String> TAOV_SWEEPS")[0]
check(hook.find("queuePurge(d,u,id);") > hook.find("POOLED.add(id);") > 0, "TAOV pooling of a campaign hull queues the purge check")
check("AiFarKeep.lastKeep(id)" in hook, "pool log line says what keepFromManager decided")
check("return true;}" in hook and "TAOV_SWEEPS.stream().anyMatch(caller::contains)" in hook,
      "SP-1 sweep keep unchanged (live campaign hulls kept from TAOV sweeps)")
purge = bodies.split("static void purgePooled(ServerLevel l,CampaignSavedData d){")[1].split("/** TAOV callers")[0]
check("TaovAiBridge.availableNow()" in purge and "CampaignPoolPurge.judge(" in purge and "TaovAiBridge.purge(l,id)" in purge,
      "purge goes through the pool list, the pure rule and TaovAiBridge.purge (unmark + pool sets + delete)")
check("TEARDOWN.add(id)" in purge and "finally{TEARDOWN.remove(id);}" in purge, "purge marked as our own teardown")
check("hasPlayerOnShip" in purge, "purge never deletes a hull with a player aboard")
sched = bodies.split("public static void schedule(ServerLevel l,CampaignSavedData d){")[1][:200]
check(sched.find("purgePooled(l,d);") > sched.find("reclaimHulls(l,d);") > 0, "schedule purges after hull ownership is settled")
lose = bodies.split("private static void lose(")[1].split("public static String reconcile(")[0]
check("queuePurge(d,u,id);" in lose, "a hull reclaimHulls finds parked is queued too")
# SP-1: wild TAOV AI is never queued: queuePurge is only reached for campaign members
check(bodies.count("queuePurge(d,u,id);") == 2, "queuePurge only from the two campaign-unit paths")

hist = (J / "vs2/PhysicsHistoryLog.java").read_text(encoding="utf-8")
light = hist.split("public static void onPipelineSample(VsPipelineMetrics m, MinecraftServer server) {")[1].split("private static void maybeIncident(")[0]
check("PhysSuspectRank.pick(PhysLowTpsSuspects.collect(server, forces))" in light, "light incident names ships")
check(light.find("PhysLowTpsSuspects.collect") > light.find("now - lastIncidentMs >= INCIDENT_COOLDOWN_MS"),
      "ship scan only inside the incident cooldown branch")
check("LOGGER.info(\"[vsphys] PhysTPS" in light, "suspects also written to the server log")
diag = (J / "vs2/PhysicsDiagCommands.java").read_text(encoding="utf-8")
check("PhysicsHistoryLog.onPipelineSample(pipe, event.getServer());" in diag, "diag tick passes the server to the light sampler")
sus = (J / "vs2/PhysLowTpsSuspects.java").read_text(encoding="utf-8")
check("applyForce" not in sus and "setStatic" not in sus, "suspect scan only reads")

# ---- holdsChunksFor wiring for a ShipPilot-flown campaign warship ----
HOLD = r"""
package holdtest;
import java.util.concurrent.ConcurrentHashMap;
public class HoldProbe {
  static final long CLAIM_TICKS = 200;
  static final ConcurrentHashMap<Long, Long> OURS = new ConcurrentHashMap<>();
  static final ConcurrentHashMap<Long, Integer> DIM = new ConcurrentHashMap<>();
  static final ConcurrentHashMap<Long, Object> TICKETS = new ConcurrentHashMap<>();
  static class SL { long t; final Object d = new Object(); long getGameTime(){ return t; } Object dimension(){ return d; } }
  @@BODY@@
  static int fails;
  static void ok(boolean c, String why){ if(!c){ System.err.println("FAIL " + why); fails++; } }
  public static void main(String[] a){
    SL sl = new SL(); long id = 182;
    ok(!holdsChunksFor(sl, id), "hold: never seen as ours (old levelOf bug) -> TAOV fake player loads chunks");
    boolean all = true;
    for (long t = 0; t < 2000; t++) {
      sl.t = t;
      if (t % 20 == 7) OURS.put(id, t);                                                    // CampaignRuntime -> keepFromTaov -> keepCampaign -> noteOurs
      if (t % 5 == 0) { TICKETS.put(id, Boolean.TRUE); DIM.put(id, System.identityHashCode(sl.dimension())); } // CampaignBodies.update -> pulse
      if (t >= 7 && !holdsChunksFor(sl, id)) all = false;
    }
    ok(all, "hold: campaign ship flown by ShipPilot holds chunks every tick after the first heartbeat");
    sl.t = 3000; ok(!holdsChunksFor(sl, id), "hold: stale claim");
    OURS.put(id, 3000L); TICKETS.remove(id); ok(!holdsChunksFor(sl, id), "hold: no follow ticket");
    if (fails > 0) System.exit(1);
  }
}
"""


def hold_run(far_src):
    m = re.search(r"public static boolean holdsChunksFor\(ServerLevel sl, long id\) \{.*?\n\t\}", far_src, re.S)
    if not m:
        return None
    body = m.group(0).replace("public static boolean holdsChunksFor(ServerLevel sl", "static boolean holdsChunksFor(SL sl")
    with tempfile.TemporaryDirectory(prefix="hold-") as tmp:
        t = pathlib.Path(tmp)
        f = t / "holdtest/HoldProbe.java"
        f.parent.mkdir(parents=True)
        f.write_text(HOLD.replace("@@BODY@@", body), encoding="utf-8")
        c = subprocess.run([shutil.which("javac"), "-encoding", "UTF-8", "-d", str(t / "out"), str(f)], capture_output=True, text=True)
        if c.returncode:
            return c
        return subprocess.run([shutil.which("java"), "-cp", str(t / "out"), "holdtest.HoldProbe"], capture_output=True, text=True, timeout=60)


if shutil.which("javac"):
    h = hold_run(far)
    check(h is not None and h.returncode == 0, "real holdsChunksFor: campaign warship (ShipPilot-flown) counts as ours with a follow ticket"
          + ("" if h is not None and h.returncode == 0 else " " + (h.stderr[-400:] if h is not None else "method not found")))
    for old, new, why in [("&& TICKETS.containsKey(id)", "", "hold: no follow ticket"),
                          ("if (at == null || sl.getGameTime() - at > CLAIM_TICKS) return false;", "if (at == null) return false;", "hold: stale claim")]:
        check(far.count(old) == 1, "hold mutant site present: " + why)
        mh = hold_run(far.replace(old, new))
        check(mh is not None and mh.returncode != 0 and why in mh.stderr, "hold mutant caught: " + why)
upd = bodies.split("public static void update(ServerLevel l,CampaignSavedData d,CampaignUnit u){")[1].split("/** The hull keeps the campaign team")[0]
check(upd.find("CampaignAiPilots.tick(l,d,u,ship);") < upd.find("if(d.clock%5==0)com.yourname.radaraddon.ai.AiFarKeep.pulse(l,u.shipId,p.x,p.y,p.z);") and upd.count("AiFarKeep.pulse") == 1,
      "update pulses the follow ticket for every live non-shell unit, whoever flies it (ShipPilot included)")
check("RadarAddonMod.LOGGER.warn(\"AiFarKeep.keepFromManager failed" in keep or "LOGGER.warn(\"AiFarKeep.keepFromManager failed" in far,
      "keepFromManager failure logs a rate-limited WARN (not swallowed)")
pilot = (J / "ai/AiPilotTickets.java").read_text(encoding="utf-8")
check("AiFarKeep.holdsChunksFor(sl, id)" in pilot, "AiPilotTickets.skip asks holdsChunksFor")

# ---- MS-ID wiring ----
air = (J / "deadlystrike/DsMissileShipAirframe.java").read_text(encoding="utf-8")
scan = air.split("private static boolean scan(ServerLevel sl, long shipId) {")[1].split("public static void forget(")[0]
check("getShipSlug" not in scan and "hostName" not in scan and "hostSlug" not in scan,
      "missile ship identity ignores the VS slug and per-id remembered names")
check("DsMissileShipIdentity.decide(campaign, info, fromBe)" in scan and "AiInfoName.of(vs)" in scan and "unit.blueprint" in scan,
      "identity from campaign blueprint / current AI_INFO / yard schematic")
reset = (J / "ai/MissileShipReset.java").read_text(encoding="utf-8")
check(all(x in reset for x in ("DsPolicyStore.forgetHost(shipId);", "DsMissileShipAirframe.forget(shipId);", "AiMissileShip.forget(shipId);")),
      "pool reset clears remembered names, airframe cache, missile memory")
ams = (J / "ai/AiMissileShip.java").read_text(encoding="utf-8")
check("DsLearnPilot.retire(m.learnLease, e.getKey().getGameTime());" in ams.split("public static void forget(long shipId) {")[1].split("public static void clearAll()")[0],
      "forget retires the learning lease")
mix = (J / "mixin/taov/MixinAIPoolArenaKeep.java").read_text(encoding="utf-8")
ret = mix.split('@Inject(method = "discard", at = @At("RETURN")')[1].split('@Inject(method = "discard", at = @At("HEAD")')[0]
check('"com.yourname.radaraddon.ai.MissileShipReset"' in ret and "radarMissile$pooled.invoke(null, id);" in ret,
      "every completed TAOV discard (ours or wild) resets missile-ship state")

print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
