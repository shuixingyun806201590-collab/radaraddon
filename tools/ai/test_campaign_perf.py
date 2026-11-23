#!/usr/bin/env python3
"""CAMP-PERF: CampaignFileWriter (campaign files written off the server thread) run as it is (javac + a probe), with mutations."""
import shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignFileWriter.java"
CLOCK = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignGenClock.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(c, m):
    global PASS, FAIL
    if c:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", m)


PROBE = r"""package com.yourname.radaraddon.campaign;
import java.nio.file.*; import java.util.*; import java.util.concurrent.*; import java.util.concurrent.atomic.*;
public class Probe {
 static String read(Path p){ try{ return Files.exists(p)? new String(Files.readAllBytes(p)) : "<none>"; }catch(Exception e){ return "<err>"; } }
 static boolean tmp(Path d) throws Exception { try(var s=Files.list(d)){ return s.anyMatch(p->p.toString().endsWith(".tmp")); } }
 public static void main(String[] a) throws Exception {
  Path d=Files.createTempDirectory("cfw"); Path f=d.resolve("sub/zone-1.bin");
  CampaignFileWriter.write(f, out->out.write("one".getBytes()), null); boolean ok=CampaignFileWriter.flush();
  System.out.println("WRITE content="+read(f)+" flushed="+ok+" tmp="+tmp(f.getParent()));
  // a body that fails half way: the old file stays whole, the failure is told, no side file is left
  AtomicReference<Throwable> told=new AtomicReference<>();
  CampaignFileWriter.write(f, out->{ out.write("TWOHALF".getBytes()); throw new java.io.IOException("disk"); }, told::set); CampaignFileWriter.flush();
  System.out.println("FAILHALF content="+read(f)+" told="+(told.get()!=null)+" tmp="+tmp(f.getParent()));
  // writes of a file waiting its turn: only the newest is written, once
  CountDownLatch hold=new CountDownLatch(1); Path x=d.resolve("x.bin"), g=d.resolve("g.bin"); AtomicInteger bodies=new AtomicInteger();
  CampaignFileWriter.write(x, out->{ try{ hold.await(); }catch(InterruptedException e){} out.write("x".getBytes()); }, null);
  for(int i=1;i<=3;i++){ final int n=i; CampaignFileWriter.write(g, out->{ bodies.incrementAndGet(); out.write(("g"+n).getBytes()); }, null); }
  // while x is being written: reading another file does not wait; reading x would
  long t0=System.nanoTime(); boolean other=CampaignFileWriter.flush(d.resolve("never.bin")); long waited=(System.nanoTime()-t0)/1_000_000;
  boolean busy=CampaignFileWriter.busy();
  hold.countDown(); CampaignFileWriter.flush(x); boolean gDone=CampaignFileWriter.flush(g);
  System.out.println("COALESCE g="+read(g)+" bodies="+bodies.get()+" x="+read(x)+" otherFast="+(other&&waited<500)+" busy="+busy+" done="+gDone+" idle="+!CampaignFileWriter.busy());
  // order: a delete after a write wins, a write after a delete wins
  Path o=d.resolve("o.bin"); CountDownLatch started=new CountDownLatch(1);
  CampaignFileWriter.write(o, out->{ started.countDown(); try{ Thread.sleep(300); }catch(InterruptedException e){} out.write("o".getBytes()); }, null); started.await();
  CampaignFileWriter.delete(o, null); CampaignFileWriter.flush(); Thread.sleep(400); String afterDel=read(o);
  CampaignFileWriter.delete(o, null); CampaignFileWriter.write(o, out->out.write("o2".getBytes()), null); CampaignFileWriter.flush();
  System.out.println("ORDER afterDelete="+afterDel+" afterWrite="+read(o));
  // the body's own streams closing (GZIP and the like) do not end the file early
  Path z=d.resolve("z.bin"); CampaignFileWriter.write(z, out->{ var gz=new java.util.zip.GZIPOutputStream(out); gz.write(new byte[100000]); gz.close(); }, null); CampaignFileWriter.flush();
  int n=0; try(var in=new java.util.zip.GZIPInputStream(Files.newInputStream(z))){ while(in.read()>=0) n++; }
  System.out.println("GZIP bytes="+n);
  // replacing fails (here: a directory with something in it stands where the file goes): tried 3 times, 200 ms apart, then told; no side file
  Path blocked=d.resolve("blocked.bin"); Files.createDirectories(blocked.resolve("inside")); AtomicReference<Throwable> t2=new AtomicReference<>(); long r0=System.nanoTime();
  CampaignFileWriter.write(blocked, out->out.write("b".getBytes()), t2::set); CampaignFileWriter.flush(); long took=(System.nanoTime()-r0)/1_000_000;
  System.out.println("RETRY told="+(t2.get()!=null)+" waited="+(took>=380)+" tmp="+Files.exists(d.resolve("blocked.bin.tmp")));
  // CampaignGenClock: quiet under a second a minute; over it, one line naming the biggest caller first; per-tick time
  CampaignGenClock c=new CampaignGenClock(); long S=1_000_000_000L; String l1=null;
  for(int i=0;i<=60;i++){ String r=c.add(i*S, i*20L, 10_000_000L, "A.a"); if(r!=null) l1=r; }
  String l2=null; for(int i=61;i<=121;i++){ String r=c.add(i*S, i*20L, i%2==0? 30_000_000L : 5_000_000L, i%2==0? "Big.one<X.y" : "Small.two"); if(r!=null) l2=r; }
  c.add(200*S, 4000, 2_000_000L, "T.t"); c.add(200*S+1, 4000, 3_000_000L, "T.t"); long tickNs=c.tickNanos(4000), otherTick=c.tickNanos(4001);
  String who=new Object(){ String f(){ return CampaignGenClock.caller(); } }.f();
  System.out.println("CLOCK quiet="+(l1==null)+" loud="+(l2!=null&&l2.indexOf("Big.one<X.y")>0&&l2.indexOf("Big.one")<l2.indexOf("Small.two"))+" tick="+tickNs/1_000_000+" other="+otherTick+" caller="+who.startsWith("Probe"));
 } }
"""

MUTATIONS = [
    ("written straight over the old file (half a file on failure)", "Path tmp = file.resolveSibling(file.getFileName() + \".tmp\");", "Path tmp = file;", "FAILHALF"),
    ("a failed side file is left behind", "				Files.deleteIfExists(tmp);\n			} catch (IOException ignored) {\n				// the old file is untouched", "			} catch (IOException ignored) {\n				// the old file is untouched", "FAILHALF"),
    ("the oldest waiting write wins", "if (WAITING.put(key, job) != null) return;", "if (WAITING.putIfAbsent(key, job) != null) return;", "COALESCE"),
    ("reading any file waits for every write", "if (!WAITING.containsKey(key) && !key.equals(current)) return true;", "", "COALESCE"),
    ("a failure is not told", "if (job.failed != null) job.failed.accept(t);", "", "FAILHALF"),
    ("the clock speaks however little was spent", "String line = total > LOUD ? line(now) : null;", "String line = line(now);", "CLOCK"),
    ("the clock's tick time is never reset", "			tickNanos = 0;\n", "", "CLOCK"),
    ("callers not ordered by time", "Long.compare(b.getValue()[0], a.getValue()[0])", "Long.compare(a.getValue()[0], b.getValue()[0])", "CLOCK"),
    ("replacing is not tried again", "static final int MOVE_TRIES = 3, MOVE_WAIT_MS = 200;", "static final int MOVE_TRIES = 1, MOVE_WAIT_MS = 200;", "RETRY"),
    ("several writer threads (order lost)", "thread = Executors.newSingleThreadExecutor(r -> {", "thread = Executors.newFixedThreadPool(4, r -> {", "ORDER"),
]


def run(src, clock=CLOCK):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac:
        print("SKIP: no JDK"); return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); d = t / "src/com/yourname/radaraddon/campaign"; d.mkdir(parents=True)
        (d / "CampaignFileWriter.java").write_text(src, encoding="utf-8"); (d / "CampaignGenClock.java").write_text(clock, encoding="utf-8"); (d / "Probe.java").write_text(PROBE, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(t / "out")] + [str(x) for x in d.glob("*.java")], capture_output=True, text=True)
        if r.returncode:
            return "COMPILE " + r.stderr[-1500:]
        try:
            r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.campaign.Probe"], capture_output=True, text=True, timeout=30)
        except subprocess.TimeoutExpired:
            return "\nRUN timed out (a wait that never ends)"
        return r.stdout + ("\nRUN " + r.stderr[-1500:] if r.returncode else "")


def f(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for p in row.split()[1:]:
                k, _, v = p.partition("=")
                if k == key: return v
    return None


def verdicts(out):
    g = lambda l, k: f(out, l, k)
    return {
        "WRITE": g("WRITE", "content") == "one" and g("WRITE", "flushed") == "true" and g("WRITE", "tmp") == "false",
        "FAILHALF": g("FAILHALF", "content") == "one" and g("FAILHALF", "told") == "true" and g("FAILHALF", "tmp") == "false",
        "COALESCE": g("COALESCE", "g") == "g3" and g("COALESCE", "bodies") == "1" and g("COALESCE", "x") == "x" and g("COALESCE", "otherFast") == "true" and g("COALESCE", "busy") == "true" and g("COALESCE", "done") == "true" and g("COALESCE", "idle") == "true",
        "ORDER": g("ORDER", "afterDelete") == "<none>" and g("ORDER", "afterWrite") == "o2",
        "GZIP": g("GZIP", "bytes") == "100000",
        "RETRY": g("RETRY", "told") == "true" and g("RETRY", "waited") == "true" and g("RETRY", "tmp") == "false",
        "CLOCK": g("CLOCK", "quiet") == "true" and g("CLOCK", "loud") == "true" and g("CLOCK", "tick") == "5" and g("CLOCK", "other") == "0" and g("CLOCK", "caller") == "true",
    }


src = SRC.read_text(encoding="utf-8")
out = run(src)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "compiles alone (no game types), probe runs")
    v = verdicts(out)
    for k, text in {"WRITE": "written whole, no side file left", "FAILHALF": "a write failing half way leaves the old file whole and is told",
                    "COALESCE": "only the newest waiting write is written; reading another file does not wait on a write under way",
                    "ORDER": "writes and deletions in the order asked", "GZIP": "the body's streams closing do not cut the file short",
                    "RETRY": "replacing the old file is tried 3 times 200 ms apart, then the failure is told and no side file is left",
                    "CLOCK": "generator clock: quiet under a second a minute, else the biggest caller first; per-tick time"}.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, line in MUTATIONS:
            if (CLOCK if line == "CLOCK" else src).count(old) != 1:
                check(False, f"mutation '{what}': place not found once"); continue
            m = run(src.replace(old, new)) if line != "CLOCK" else run(src, CLOCK.replace(old, new))
            check(m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line), f"mutation '{what}' goes unnoticed by {line}")
print(("PASS" if FAIL == 0 else "FAIL"), "campaign_perf", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
