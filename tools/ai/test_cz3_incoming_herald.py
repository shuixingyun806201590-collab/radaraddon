"""CZ-3 (user 11-05): stronghold inbound prompts follow real hulls, not planned entry points.

docs/ai/tasks/2026-11-05-cz3-incoming-spawn.md. Two parts:
  1. Behaviour: the real CampaignHerald / HeraldRules / HeraldEntry are compiled against small stubs (tools/ai/cz3_herald/Stubs.java.txt,
     no Minecraft) and tools/ai/cz3_herald/Scenario.java drives them: staged line without a bearing, announcement only once real and
     from the real position, queued slot aircraft given up without any chat (slot freed for a short retry), rerolled entries after
     failed spawns, corrections, formation once per group, wave over, adoption after a restart.
  2. Source contract: the old "从 X 方向飞来" lines at dispatch are gone; HUD inbound rows are real hulls only; the client drops a
     marker whose group is gone; stronghold units may evict idle non-stronghold hulls; stubs mirror the real signatures.
Then mutants of the rules / herald / view / client must each be caught.
Run: python tools/ai/test_cz3_incoming_herald.py
"""
import os, re, shutil, subprocess, sys, tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
C = REPO / "src/main/java/com/yourname/radaraddon/campaign"
H = REPO / "tools/ai/cz3_herald"
REAL = ["HeraldRules.java", "HeraldEntry.java", "CampaignHerald.java"]


def rd(p):
    return Path(p).read_text(encoding="utf-8")


def java_tools():
    javac, java = shutil.which("javac"), shutil.which("java")
    home = os.environ.get("JAVA_HOME")
    if home:
        suffix = ".exe" if os.name == "nt" else ""
        jc, jv = Path(home) / "bin" / ("javac" + suffix), Path(home) / "bin" / ("java" + suffix)
        if jc.is_file() and jv.is_file():
            javac, java = str(jc), str(jv)
    if not javac or not java:
        raise SystemExit("javac/java not found")
    return javac, java


def behaviour(sources):
    """Compile the given real sources (name -> text) with the stubs and run the scenarios; (ok, output)."""
    javac, java = java_tools()
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "src"
        files = []
        for block in rd(H / "Stubs.java.txt").split("//FILE ")[1:]:
            name, body = block.split("\n", 1)
            p = src / name.strip()
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            files.append(str(p))
        pkg = src / "com/yourname/radaraddon/campaign"
        for name, text in sources.items():
            (pkg / name).write_text(text, encoding="utf-8")
            files.append(str(pkg / name))
        shutil.copy(H / "Scenario.java", pkg / "Scenario.java")
        files.append(str(pkg / "Scenario.java"))
        out = Path(tmp) / "out"
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True, encoding="utf-8", errors="replace")
        if r.returncode != 0:
            return False, "COMPILE\n" + r.stdout + r.stderr
        r = subprocess.run([java, "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-cp", str(out), "com.yourname.radaraddon.campaign.Scenario"],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        return r.returncode == 0, r.stdout + r.stderr


def contract(src):
    """Source checks over {path: text}; list of (ok, what)."""
    front, ace, view, bodies = src["CampaignFront.java"], src["CampaignAce.java"], src["CampaignSiegeView.java"], src["CampaignBodies.java"]
    fhud, chud, herald = src["client/CampaignFrontHud.java"], src["client/ContestHud.java"], src["CampaignHerald.java"]
    spawn_t = front[front.index("private static boolean spawnTransport("):front.index("/** 栏位轮换")]
    form = front[front.index("private static void formation("):front.index("/** 编队第一次投弹命中")]
    ace_site = ace[ace.index("static void site("):ace.index("/** Shot down")]
    staged = re.findall(r'CampaignHerald\.expect\([^;]*?"(§4[^;]*?)"\);', front + ace)
    inbound = view[view.index("ListTag in=new ListTag();"):view.index('a.put("inbound",in);')]
    return [
        ("方向飞来" not in spawn_t and "bearing(" not in spawn_t and "CampaignHerald.expect(l,d,s,u,CampaignHerald.TRANSPORT," in spawn_t
         and "CampaignHerald.expect(l,d,s,e,CampaignHerald.ESCORT,null);" in spawn_t, "transport dispatch: staged via the herald, no bearing at dispatch"),
        ("方向飞来" not in form and "bearing(" not in form and "CampaignHerald.expect(l,d,s,u,CampaignHerald.FORMATION," in form, "formation dispatch: staged, no bearing"),
        ("bearing(" not in ace_site and "CampaignHerald.expect(l, d, s, u, CampaignHerald.ACE," in ace_site and "broadcastSystemMessage" not in ace_site, "ace dispatch: staged, no bearing"),
        ("CampaignHerald.expect(l,d,s,u,CampaignHerald.SLOT,null);" in front, "slot aircraft followed (quiet)"),
        (len(staged) >= 3 and all("方向" not in t for t in staged), "staged lines carry no bearing (%d found)" % len(staged)),
        ("CampaignHerald.tick(l,d);" in front[front.index("public static void tick("):front.index("/** 每 tick：托盘")] and "CampaignHerald.clear();}" in front,
         "herald runs every second from CampaignFront.tick, cleared on level unload"),
        ("if(!u.live())continue;" in inbound, "HUD inbound rows: real hulls only (no arrows / voice for planned points)"),
        ("if(IN_COUNT[k]>0)ContestHud.incomingGone(k);" in fhud and "public static void incomingGone(int kind)" in chud, "client: a group gone from the snapshot drops its arrow at once"),
        ("boolean siegeWaits=!transportWaits&&candidates.stream().anyMatch(u->CampaignFront.capExempt(d,u));" in bodies
         and "siegeWaits&&x.kind!=CampaignKind.SHIP&&!CampaignFront.capExempt(d,x)&&!CampaignRuntime.committed(x)&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR" in bodies,
         "physics slots: a waiting stronghold unit may evict an idle non-stronghold hull (no cap raised)"),
        ("live_limit\",6d" in src["CampaignConfig.java"] and "OVER_LIMIT=4;" in bodies, "caps unchanged (live_limit 6, OVER_LIMIT 4)"),
        (len(re.findall(r"\b(class|interface|record|enum)\s+\w+", herald)) == 1 and "final class HeraldEntry" in src["HeraldEntry.java"]
         and len(re.findall(r"\b(class|interface|record|enum)\s+\w+", src["HeraldRules.java"])) == 1, "top-level classes only (no nested types)"),
        ("username" not in herald.lower() and "getName" not in herald and "getGameProfile" not in herald, "diagnostic log carries no player names"),
        # The stubs mirror the real signatures the herald calls.
        ("static Vec3 entry(ServerLevel l,CampaignSite s)" in front and "static int group(CampaignSite s)" in front and "static double flat(Vec3 a,Vec3 b)" in front
         and "static String span(long ticks)" in front and "public static void vanish(ServerLevel l,CampaignSavedData d,CampaignUnit u)" in front
         and "static double spawnRange(CampaignSavedData d, CampaignKind k)" in src["CampaignShell.java"] and "public static double near(ServerLevel l,Vec3 p)" in src["CampaignRuntime.java"]
         and "static long extendTicks(CampaignSite s)" in src["CampaignSiege.java"] and 'static final String CALLSIGN = "赤蝎";' in ace and "HP_MULT = 2, REWARD_MULT = 3" in ace
         and "public transient String spawnWhy" in src["CampaignSavedData.java"] and "public long spawnHoldUntil=-1;" in src["CampaignUnit.java"]
         and "public long spawnRetryAt;public int spawnFails;" in src["CampaignUnit.java"] and "public boolean live(){return shipId>0&&representation.equals(\"LIVE\");}" in src["CampaignUnit.java"],
         "stubs mirror the real signatures"),
    ]


SRC_FILES = ["CampaignFront.java", "CampaignAce.java", "CampaignSiegeView.java", "CampaignBodies.java", "CampaignConfig.java", "CampaignShell.java",
             "CampaignRuntime.java", "CampaignSiege.java", "CampaignSavedData.java", "CampaignUnit.java", "client/CampaignFrontHud.java",
             "client/ContestHud.java"] + REAL


def load():
    return {n: rd(C / n) for n in SRC_FILES}


# (file, old, new, what): each must turn the suite red.
MUTANTS = [
    ("HeraldRules.java", "if(live)return announced?WAIT:ANNOUNCE;", "if(true)return announced?WAIT:ANNOUNCE;", "announce while still virtual"),
    ("HeraldRules.java", "if(mayAbandon&&stuck>=STUCK_GIVE_UP)return GIVE_UP;", "", "never give up a queued unit"),
    ("HeraldRules.java", "if(spawnFailed&&rerolls<MAX_REROLL", "if(rerolls<MAX_REROLL", "reroll on a full physics budget too"),
    ("CampaignHerald.java", "it.remove();s.ready[slot.type]=d.clock+SLOT_RETRY;", "", "given-up slot not freed"),
    ("CampaignHerald.java", "HeraldRules.bearing(u.pos.x-s.pos.x,u.pos.z-s.pos.z),km", "HeraldRules.bearing(u.home.x-s.pos.x,u.home.z-s.pos.z),km", "bearing from the planned point"),
    ("CampaignHerald.java", "&&CampaignRuntime.near(l,u.pos)<=CampaignShell.spawnRange(d,u.kind)", "", "stuck counted with nobody in range"),
    ("CampaignHerald.java", "e.what!=TRANSPORT);", "true);", "transport abandoned by the herald"),
    ("CampaignHerald.java", "if(e.what==ACE&&e.staged)all(", "if(false)all(", "no correction for a staged ace"),
    ("CampaignSiegeView.java", "if(!u.live())continue;", "", "virtual units back in the HUD inbound list"),
    ("client/CampaignFrontHud.java", "if(IN_COUNT[k]>0)ContestHud.incomingGone(k);", "", "stale arrow kept"),
    ("CampaignFront.java", '"§4[战役] 敌方运输直升机正在向据点 #"+s.id+" 集结"', '"§4[战役] 敌方运输直升机从据点 #"+s.id+" "+bearing(s,at)+"方向飞来"', "bearing back at dispatch"),
]


def suite(src):
    ok, out = behaviour({n: src[n] for n in REAL})
    rows = [(ok, "behaviour scenarios (stubbed level)")] + contract(src)
    return rows, out


def main():
    src = load()
    rows, out = suite(src)
    print(out.strip())
    fails = 0
    for ok, what in rows:
        print(("PASS " if ok else "FAIL ") + what)
        fails += 0 if ok else 1
    caught = 0
    for f, old, new, what in MUTANTS:
        if src[f].count(old) != 1:
            print("FAIL mutant anchor missing (%s): %s" % (f, what))
            fails += 1
            continue
        m = dict(src)
        m[f] = src[f].replace(old, new)
        r, _ = suite(m)
        hit = not all(ok for ok, _ in r)
        caught += hit
        print(("PASS" if hit else "FAIL") + " mutant caught: " + what)
        fails += 0 if hit else 1
    print("%d/%d mutants caught" % (caught, len(MUTANTS)))
    print("OK" if fails == 0 else "FAILED %d" % fails)
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
