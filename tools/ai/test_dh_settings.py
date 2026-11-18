"""PL-024 A: Distant Horizons' settings reached by name (dh/DhSettings).

Runs the real DhSettings against a stand-in for DH's internal config (two of its classes and its entry type, shaped as
read off DH 2.4.5). Checked: an entry is set as "another mod's value" where DH allows that, and the user's own value
stays; a number is kept within the entry's own bounds and given in the entry's own type; where DH does not allow it
the value in memory is set without saving; an entry this DH does not have is named as missing and setting it does
nothing; with no DH config at all, nothing is found. Then each rule is broken in a copy of the source and the checks
must notice.
Run: python tools/ai/test_dh_settings.py
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/dh/DhSettings.java"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


CFG = "com/seibel/distanthorizons/core/config/"
ENTRY = """package com.seibel.distanthorizons.core.config.types; public class ConfigEntry<T> { T value, api, min, max, def; public boolean allow, saved; public int quiet;
 public ConfigEntry(T v,T min,T max,boolean allow){value=v;def=v;this.min=min;this.max=max;this.allow=allow;}
 public T get(){return allow&&api!=null?api:value;} public T getTrueValue(){return value;} public T getDefaultValue(){return def;} public T getMin(){return min;} public T getMax(){return max;}
 public boolean getAllowApiOverride(){return allow;} public void setApiValue(T v){api=v;} public void setWithoutSaving(T v){value=v;quiet++;} public void set(T v){value=v;saved=true;} }"""
STUBS = {
    CFG + "types/ConfigEntry.java": ENTRY,
    CFG + "Config.java": """package com.seibel.distanthorizons.core.config; import com.seibel.distanthorizons.core.config.types.ConfigEntry;
public class Config { public static class Server {
  public static ConfigEntry<Integer> generationRequestRateLimit=new ConfigEntry<>(20,1,100,true);
  public static ConfigEntry<Integer> maxGenerationRequestDistance=new ConfigEntry<>(4096,32,4096,true);
  public static ConfigEntry<Integer> playerBandwidthLimit=new ConfigEntry<>(500,0,10000,true);
  public static ConfigEntry<Integer> globalBandwidthLimit=new ConfigEntry<>(0,0,100000,false);
  public static ConfigEntry<Boolean> enableAdaptiveTransferSpeed=new ConfigEntry<>(false,null,null,true); }
 public static class Common { public static class MultiThreading {
  public static final ConfigEntry<Integer> numberOfThreads=new ConfigEntry<>(4,1,8,true);
  /* (threadRunTimeRatio is left out: an entry this DH does not have) */ } } }""",
    "com/yourname/radaraddon/dh/Probe.java": """package com.yourname.radaraddon.dh; import com.seibel.distanthorizons.core.config.Config;
public class Probe { public static void main(String[] a){ DhSettings s=DhSettings.find();
  System.out.println("FOUND missing="+s.missing.replace(' ','_')+" hasThreads="+s.has(DhSettings.THREADS)+" hasRatio="+s.has(DhSettings.RUN_RATIO));
  boolean ok=s.set(DhSettings.PLAYER_KB, 200);
  System.out.println("API ok="+ok+" inForce="+s.get(DhSettings.PLAYER_KB)+" own="+s.own(DhSettings.PLAYER_KB)+" users="+Config.Server.playerBandwidthLimit.getTrueValue()+" saved="+Config.Server.playerBandwidthLimit.saved);
  s.set(DhSettings.REQUESTS, 5000); s.set(DhSettings.THREADS, 0); s.set(DhSettings.DISTANCE, 512.7);
  System.out.println("BOUNDS requests="+s.get(DhSettings.REQUESTS)+" threads="+s.get(DhSettings.THREADS)+" distance="+s.get(DhSettings.DISTANCE)+" type="+s.get(DhSettings.DISTANCE).getClass().getSimpleName());
  boolean g=s.set(DhSettings.GLOBAL_KB, 1500);
  System.out.println("QUIET ok="+g+" value="+s.get(DhSettings.GLOBAL_KB)+" quiet="+Config.Server.globalBandwidthLimit.quiet+" saved="+Config.Server.globalBandwidthLimit.saved);
  System.out.println("MISSING set="+s.set(DhSettings.RUN_RATIO, 0.5)+" get="+s.get(DhSettings.RUN_RATIO));
  System.out.println("BOOL ok="+s.set(DhSettings.ADAPTIVE, Boolean.TRUE)+" value="+s.get(DhSettings.ADAPTIVE));
  s.set(DhSettings.PLAYER_KB, null);
  System.out.println("BACK inForce="+s.get(DhSettings.PLAYER_KB));
  s.set(DhSettings.PLAYER_KB, 200); s.set(DhSettings.THREADS, 2);
  String how=s.how().replace(' ','_');
  s.release();
  System.out.println("RELEASE player="+s.get(DhSettings.PLAYER_KB)+" threads="+s.get(DhSettings.THREADS)+" requests="+s.get(DhSettings.REQUESTS)+" adaptive="+s.get(DhSettings.ADAPTIVE)+" quiet="+(Config.Server.playerBandwidthLimit.quiet+Config.Common.MultiThreading.numberOfThreads.quiet)+" how="+how);
  System.out.println("OWN threads="+s.ownNumber(DhSettings.THREADS,-1)+" none="+s.ownNumber(DhSettings.RUN_RATIO,0.75));
 } }""",
}
NONE = {"com/yourname/radaraddon/dh/Probe.java": """package com.yourname.radaraddon.dh;
public class Probe { public static void main(String[] a){ System.out.println("NONE found="+(DhSettings.find()!=null)); } }"""}

MUTATIONS = [
    ("the user's own value is overwritten", 'Method m = find(c, "setApiValue");', 'Method m = find(c, "set");', "API"),
    ("an entry DH does not let others set is set in memory all the same", 'if (!Boolean.TRUE.equals(c.getMethod("getAllowApiOverride").invoke(entry))) {', 'if (!Boolean.TRUE.equals(c.getMethod("getAllowApiOverride").invoke(entry)) && find(c, "setWithoutSaving").invoke(entry, value) == null) {', "QUIET"),
    ("values of this mod's are left on DH when it lets go", "for (String key : new java.util.ArrayList<>(ours)) set(key, null);", "", "RELEASE"),
    ("a number is not kept within the entry's bounds", "if (max instanceof Number hi) v = Math.min(v, hi.doubleValue());", "", "BOUNDS"),
    ("the lower bound is not kept", "if (min instanceof Number lo) v = Math.max(v, lo.doubleValue());", "", "BOUNDS"),
    ("an entry that is not there counts as found", "s.missing += (s.missing.isEmpty() ? \"\" : \", \") + key;", "s.entries.put(key, new Object());", "FOUND"),
]


def run(src, stubs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in stubs.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
        (t / "src/com/yourname/radaraddon/dh/DhSettings.java").write_text(src, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")] + [str(x) for x in (t / "src").rglob("*.java")], capture_output=True, text=True)
        if r.returncode != 0:
            return "COMPILE " + r.stderr[-2000:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.dh.Probe"], capture_output=True, text=True)
        return r.stdout + ("\nRUN " + r.stderr[-1500:] if r.returncode != 0 else "")


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def verdicts(out):
    f = lambda line, key: field(out, line, key)
    return {
        "FOUND": f("FOUND", "missing") == "Common$MultiThreading.threadRunTimeRatio" and f("FOUND", "hasThreads") == "true" and f("FOUND", "hasRatio") == "false",
        "API": f("API", "ok") == "true" and f("API", "inForce") == "200" and f("API", "own") == "500" and f("API", "users") == "500" and f("API", "saved") == "false",
        "BOUNDS": f("BOUNDS", "requests") == "100" and f("BOUNDS", "threads") == "1" and f("BOUNDS", "distance") == "513" and f("BOUNDS", "type") == "Integer",
        "QUIET": f("QUIET", "ok") == "false" and f("QUIET", "value") == "0" and f("QUIET", "quiet") == "0" and f("QUIET", "saved") == "false",
        "MISSING": f("MISSING", "set") == "false" and f("MISSING", "get") == "null",
        "BOOL": f("BOOL", "ok") == "true" and f("BOOL", "value") == "true",
        "BACK": f("BACK", "inForce") == "500",
        "RELEASE": f("RELEASE", "player") == "500" and f("RELEASE", "threads") == "4" and f("RELEASE", "requests") == "20" and f("RELEASE", "adaptive") == "false" and f("RELEASE", "quiet") == "0"
        and "Server.playerBandwidthLimit" in (f("RELEASE", "how") or "") and "left_alone" in (f("RELEASE", "how") or "") and "Server.globalBandwidthLimit" in (f("RELEASE", "how") or "").split("left_alone")[-1],
        "OWN": f("OWN", "threads") == "4.0" and f("OWN", "none") == "0.75",
    }


src = SRC.read_text(encoding="utf-8")
out = run(src, STUBS)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "DhSettings compiles and runs against the stand-in config")
    v = verdicts(out)
    names = {
        "FOUND": "the entries that are there are found, the one that is not is named",
        "API": "set as another mod's value: in force, and the user's own value untouched and not saved over",
        "BOUNDS": "numbers kept within the entry's bounds, in the entry's own type",
        "QUIET": "where DH does not allow another mod's value: not touched at all, neither in memory nor on file",
        "MISSING": "an entry this DH does not have: setting it does nothing",
        "BOOL": "a switch is set",
        "BACK": "taking another mod's value back leaves the user's own in force",
        "RELEASE": "letting go takes every value of this mod's back; what was set and what was left alone is named",
        "OWN": "the user's own value is read as a number, and the fallback where there is none",
    }
    for k, text in names.items():
        check(v.get(k), text)
    none = run(src, NONE)
    check(none is not None and field(none, "NONE", "found") == "false", "with no DH config at all, nothing is found")
    if all(v.values()):
        for what, old, new, line in MUTATIONS:
            if src.count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            m = run(src.replace(old, new), STUBS)
            bad = m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line)
            check(bad, f"mutation '{what}' goes unnoticed by {line}")

print(("PASS" if FAIL == 0 else "FAIL"), "dh_settings", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
