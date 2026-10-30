#!/usr/bin/env python3
"""PERF-3: CampaignVehicles.ensure must not retry a node with no dry pad every second (spark 10-30: 32 % of the server thread).

Compiles the real CampaignEnsureBackoff record with javac and checks the retry schedule; checks the ensure()/spot() wiring in source
(Minecraft classes are not available offline), with mutants that remove each gate. Live Minecraft NOT_RUN.
"""
import re, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CAMP = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


PROBE = """package com.yourname.radaraddon.campaign;
public class EnsureProbe {
  public static void main(String[] a) {
    CampaignEnsureBackoff b = CampaignEnsureBackoff.after(null, 100, 1200, 24000);
    StringBuilder s = new StringBuilder(b.next() + ":" + b.delay());
    for (int i = 0; i < 6; i++) { b = CampaignEnsureBackoff.after(b, b.next(), 1200, 24000); s.append(' ').append(b.next()).append(':').append(b.delay()); }
    System.out.println(s);
  }
}
"""


def schedule():
    with tempfile.TemporaryDirectory() as d:
        d = Path(d)
        src = d / "EnsureProbe.java"
        src.write_text(PROBE, encoding="utf-8")
        r = subprocess.run(["javac", "-d", str(d), str(CAMP / "CampaignEnsureBackoff.java"), str(src)], capture_output=True, text=True)
        if r.returncode:
            print(r.stderr)
            return None
        r = subprocess.run(["java", "-cp", str(d), "com.yourname.radaraddon.campaign.EnsureProbe"], capture_output=True, text=True)
        return r.stdout.strip()


def wiring(veh):
    ens = veh.split("static void ensure(")[1].split("\n    }\n")[0]
    spot = veh.split("static Vec3 spot(")[1].split("\n    }\n")[0]
    rows = [
        ("now < b.next()" in ens and ens.index("now < b.next()") < ens.index("add(l, d, n)"), "ensure: a node in backoff returns before add()"),
        ("CampaignEnsureBackoff.after(b, now" in ens and "ENSURE_BACKOFF.put(n.id, next);" in ens, "ensure: a failed attempt arms the backoff"),
        ("ENSURE_BACKOFF.remove(n.id)" in ens, "ensure: success clears the backoff"),
        ("b == null ? -1 : ENSURE_PROBES" in ens and "spotProbes = -1" in ens, "ensure: first try unlimited, retries capped, cap reset"),
        ("if (spotProbes == 0) return null;" in spot and "spotProbes--" in spot, "spot: honours the probe cap"),
    ]
    return rows


out = schedule()
check(out == "1300:1200 3700:2400 8500:4800 18100:9600 37300:19200 61300:24000 85300:24000",
      f"backoff 60 s, doubling, capped at 20 min ({out})")
veh = (CAMP / "CampaignVehicles.java").read_text(encoding="utf-8")
for ok, what in wiring(veh):
    check(ok, what)
rt = (CAMP / "CampaignRuntime.java").read_text(encoding="utf-8")
check("CampaignVehicles.clearEnsureBackoff()" in rt, "backoff cleared on level unload")
check(re.search(r"^record CampaignEnsureBackoff", (CAMP / "CampaignEnsureBackoff.java").read_text(encoding="utf-8"), re.M) is not None,
      "backoff state is a top-level class")

mutants = {
    "no backoff gate": ("if (b != null && now < b.next()) return;", ""),
    "no failure arm": ("ENSURE_BACKOFF.put(n.id, next);", ""),
    "probe cap ignored": ("if (spotProbes == 0) return null;", ""),
}
for name, (a, b) in mutants.items():
    m = veh.replace(a, b, 1)
    caught = m != veh and not all(ok for ok, _ in wiring(m))
    check(caught, f"mutant caught: {name}")

print(f"test_campaign_ensure_backoff: {'PASS' if not fails else 'FAIL'} ({fails} failed); live Minecraft NOT_RUN")
sys.exit(1 if fails else 0)
