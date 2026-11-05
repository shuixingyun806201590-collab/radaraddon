"""AIR-1 (user 11-05 "修"): campaign air AI target ranges use the player's world position, not the shipyard one.

A seated player's Entity.position() is in the VS shipyard (~2.87e7 blocks out, TK-004 / HA-2). CampaignAiPilots.legalShip / legalPlayer
and CampaignFront.roles measured the distance to the stronghold from p.position(), so a player sitting in their VS vehicle was out of
reach: control-zone jh17 (GaSense.scan), the attack helicopter's air scan (HeliSense), the campaign warships (ShipCampaignPolicy) left
the vehicle alone and the slot picker never saw an airborne pilot (no fighters first, CZ-1).

1. Behaviour: the real method bodies are cut out of the current sources (or of --rev <commit>) and compiled on small stubs
   (tools/ai/air1_seated/Stubs.java.txt, no Minecraft); tools/ai/air1_seated/Scenario.java judges seated / deck / far / exempt / foot /
   airborne players.
2. Contract: the three call sites still go through CampaignAiPilots.legalShip; legalHeliPlayer (HA-2) unchanged in shape.
3. Mutants of the fixed bodies must each fail the scenario.
Run: python tools/ai/test_air1_seated_player.py            (current tree, must pass)
     python tools/ai/test_air1_seated_player.py --rev 580b2838   (before AIR-1, must fail)
"""
import os, re, shutil, subprocess, sys, tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
H = REPO / "tools/ai/air1_seated"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what, flush=True)
    if not ok:
        fails += 1


def read(path, rev=None):
    if rev is None:
        return (REPO / SRC / path).read_text(encoding="utf-8")
    return subprocess.run(["git", "show", f"{rev}:{SRC}{path}"], cwd=REPO, capture_output=True, text=True, encoding="utf-8", check=True).stdout


def method(text, head):
    """The whole method starting at `head` (brace matched)."""
    i = text.index(head)
    j = text.index("{", i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == "{":
            depth += 1
        elif text[k] == "}":
            depth -= 1
            if depth == 0:
                return text[i:k + 1]
    raise ValueError(head)


HEADS_PILOTS = ("public static boolean legalShip(", "public static boolean legalPlayer(")
HEAD_ROLES = "static int roles("


def cut(rev=None):
    pilots, front = read("campaign/CampaignAiPilots.java", rev), read("campaign/CampaignFront.java", rev)
    return {h: method(pilots, h) for h in HEADS_PILOTS} | {HEAD_ROLES: method(front, HEAD_ROLES)}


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


def behaviour(bodies):
    """Compile the cut bodies into stub CampaignAiPilots / CampaignFront and run the scenario; (ok, output)."""
    javac, java = java_tools()
    pilots = ("package com.yourname.radaraddon.campaign;\nimport net.minecraft.server.level.*;\nimport net.minecraft.world.phys.Vec3;\n"
              "import java.util.*;\npublic final class CampaignAiPilots {\n"
              "    static final double RANGE = CampaignFront.ROLE_RANGE;\n"
              "    private static final Map<Long, Vec3> FLOWN = new HashMap<>();\n"
              "    private static final Map<Long, Double> REACH = new HashMap<>();\n"
              "    static synchronized void fly(long sid, Vec3 c) { FLOWN.put(sid, c); }\n"
              + "\n".join("    " + bodies[h] for h in HEADS_PILOTS) + "\n}\n")
    front = ("package com.yourname.radaraddon.campaign;\nimport net.minecraft.server.level.*;\nimport net.minecraft.world.phys.Vec3;\n"
             "public final class CampaignFront {\n    static final double ROLE_RANGE = 3000;\n"
             "    static double flat(Vec3 a, Vec3 b) { double x = a.x - b.x, z = a.z - b.z; return Math.sqrt(x * x + z * z); }\n"
             "    " + bodies[HEAD_ROLES] + "\n}\n")
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "src"
        files = []
        for block in (H / "Stubs.java.txt").read_text(encoding="utf-8").split("//FILE ")[1:]:
            name, body = block.split("\n", 1)
            p = src / name.strip()
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            files.append(str(p))
        pkg = src / "com/yourname/radaraddon/campaign"
        for name, text in (("CampaignAiPilots.java", pilots), ("CampaignFront.java", front)):
            (pkg / name).write_text(text, encoding="utf-8")
            files.append(str(pkg / name))
        shutil.copy(H / "Scenario.java", pkg / "Scenario.java")
        files.append(str(pkg / "Scenario.java"))
        out = Path(tmp) / "out"
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True, encoding="utf-8", errors="replace")
        if r.returncode != 0:
            return False, "COMPILE\n" + r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.campaign.Scenario"], capture_output=True, text=True,
                           encoding="utf-8", errors="replace")
        return r.returncode == 0, r.stdout + r.stderr


def contract():
    pilots = read("campaign/CampaignAiPilots.java")
    ga, heli, ship = read("ai/tac/GaSense.java"), read("ai/tac/HeliSense.java"), read("ai/ship/ShipCampaignPolicy.java")
    bodies = cut()
    check("CampaignAiPilots.legalShip(l, sid, oid)" in ga and "CampaignAiPilots.legalPlayer(l, sid, pl)" in ga,
          "GaSense (control-zone jets) still judges through legalShip / legalPlayer")
    check("CampaignAiPilots.legalShip(l, sid, oid)" in heli and "CampaignAiPilots.legalHeliPlayer(l,sid,p)" in heli,
          "HeliSense still judges air hulls through legalShip, people through legalHeliPlayer")
    check("return CampaignAiPilots.legalShip(l, sid, target);" in ship and "return CampaignAiPilots.legalPlayer(l, sid, p);" in ship,
          "ShipCampaignPolicy (campaign warships) still delegates to legalShip / legalPlayer")
    for h, b in bodies.items():
        check("p.position()" not in b and "CampaignIntel.playerPos(p)" in b, f"{h.split('(')[0].split()[-1]}: world position (playerPos), never p.position()")
    heliP = method(pilots, "public static boolean legalHeliPlayer(")
    check("CampaignIntel.playerPos(p)" in heliP and "isLiveLevel(l)" in heliP, "legalHeliPlayer (HA-2) keeps playerPos and the live-level guard")


MUTANTS = [
    ("legalShip back to p.position()", HEADS_PILOTS[0], "CampaignIntel.playerPos(p)", "p.position()"),
    # legalPlayer only takes players with playerShip == 0 (on foot: raw position already world), so its playerPos swap is pinned by the
    # contract above, not by a behaviour mutant; this one checks the seated player stays the vehicle's.
    ("legalPlayer takes seated players too", HEADS_PILOTS[1], "CampaignIntel.playerShip(p)==0&&", ""),
    ("roles back to p.position()", HEAD_ROLES, "CampaignIntel.playerPos(p)", "p.position()"),
    ("legalShip drops the exempt check", HEADS_PILOTS[0], "!CampaignIntel.exempt(d,p)&&", ""),
    ("legalShip ignores reach", HEADS_PILOTS[0], "<=reach", "<=1e12"),
    ("roles ignores ROLE_RANGE", HEAD_ROLES, ">ROLE_RANGE", ">1e12"),
]


def main():
    rev = None
    if "--rev" in sys.argv:
        rev = sys.argv[sys.argv.index("--rev") + 1]
    bodies = cut(rev)
    ok, out = behaviour(bodies)
    print(out.rstrip())
    check(ok, f"scenario on {'rev ' + rev if rev else 'the current tree'}")
    if rev:
        print("(--rev: scenario only)")
        return
    contract()
    caught = 0
    for name, head, old, new in MUTANTS:
        b = dict(bodies)
        if old not in b[head]:
            check(False, f"mutant '{name}': pattern not found")
            continue
        b[head] = b[head].replace(old, new, 1)
        m_ok, m_out = behaviour(b)
        compiled = not m_out.startswith("COMPILE")
        check(compiled and not m_ok, f"mutant '{name}' caught" + ("" if compiled else " (DID NOT COMPILE: not a behaviour catch)"))
        caught += compiled and not m_ok
    print(f"mutants caught {caught}/{len(MUTANTS)}")


main()
print(f"{'PASS' if fails == 0 else 'FAIL'} air1_seated_player ({fails} failed)")
sys.exit(1 if fails else 0)
