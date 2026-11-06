#!/usr/bin/env python3
"""PL-016 S3 glue contract (the Minecraft side cannot run offline; the rules are run by test_siege_rules.py):
  - city_siege is a config switch, default 0, only 0/1, and 0 can be set (also for cities / ground_ai, which could not before);
  - CampaignRuntime runs CampaignCitySiege.tick once a second right after CampaignFront.tick and clears it on unload;
  - CampaignCityData saves and reads siegeSeeds / siege / taken as optional keys and forgets them when a town is given up;
  - the snapshot carries "siege" and the campaign channel is 11;
  - CampaignCitySiege reads terrain only in loaded chunks, uses CampaignIntel.playerPos, keeps its own aircraft group range,
    does not touch the budget numbers, declares no nested types.
Run: python tools/ai/test_siege_glue.py"""
import pathlib, re, sys

C = pathlib.Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/campaign"
FAILS = []


def rd(name):
    return (C / name).read_text(encoding="utf-8")


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


cfg = rd("CampaignConfig.java")
check('Map.entry("city_siege",0d)' in cfg, "config: city_siege defaults to 0")
m = re.search(r'key\.matches\("([^"]+)"\)', cfg)
alts = m.group(1) if m else ""
check(all(k in alts.split("|") or ("|" + k) in alts for k in ("city_siege", "cities", "ground_ai")), "config: 0 can be set for city_siege, cities, ground_ai")
check('key.equals("city_siege"))&&value>1' in cfg and 'key.equals("ground_ai")' in cfg, "config: city_siege and ground_ai are 0/1 switches")

rt = rd("CampaignRuntime.java")
i, j = rt.find("CampaignFront.tick(l,d);"), rt.find("CampaignCitySiege.tick(l,d);")
check(i >= 0 and j > i and rt.rfind("if(d.clock%20!=0)return;", 0, i) >= 0, "runtime: siege tick once a second, after CampaignFront.tick")
check("CampaignCitySiege.clear();" in rt[rt.find("public static void unload"):], "runtime: siege state cleared on level unload")

cd = rd("CampaignCityData.java")
for key, put, get in (("siegeSeeds", 'putIntArray("siegeSeeds"', 'getIntArray("siegeSeeds")'), ("siege", 'putIntArray("siege"', 'getIntArray("siege")'), ("taken", 'putBoolean("taken"', 'getBoolean("taken")')):
    check(put in cd and get in cd, "city data: optional key " + key + " saved and read")
check('if (siege[i] != null)' in cd and 'c.contains("siege")' in cd, "city data: no running siege writes no key and reads null")
for fn in ("void reject(", "void unsite(", "void resite("):
    k = cd.find(fn)
    check(k >= 0 and "clearSiege(zone);" in cd[k:k + 400], "city data: " + fn.strip("( ") + " forgets the siege")

check('VERSION="11"' in rd("CampaignNetwork.java"), "network: campaign channel 11")
check('data.put("siege",siege)' in rd("CampaignIntel.java"), "snapshot: carries the siege view")

cs = rd("CampaignCitySiege.java")
body = cs[cs.find("public final class CampaignCitySiege"):]
check(not re.search(r"\n\s+(static\s+|private\s+|public\s+|final\s+)*(class|record|enum|interface)\s+\w+", body), "siege: no nested types (project rule)")
check("l.isLoaded(b)" in cs and cs.find("l.isLoaded(b)") < cs.find("l.getHeight(Heightmap"), "siege: terrain read only in loaded chunks")
check("CampaignIntel.playerPos(" in cs and ".position()" not in cs, "siege: players placed by CampaignIntel.playerPos (TK-004)")
code = re.sub(r"/\*.*?\*/|//[^\n]*", "", cs, flags=re.S)
check(not re.search(r'live_limit|OVER_LIMIT|fighter_cap|bomber_cap', code), "siege: budget numbers untouched (code, not comments)")
check("GROUP_BASE = 900000" in cs and "-(GROUP_BASE + zone)" in cs, "siege: its own aircraft group range")
check("supplyAsync(" in cs and "CampaignCityBuild.pool()" in cs, "siege: the sector cut runs on the planner pool, not the server thread")
check("tankOrders" in cs and "ORDER_TTL" in cs, "siege: tank orders queued for S5 and dropped when stale")

print("ALL PASS" if not FAILS else str(len(FAILS)) + " FAILED")
sys.exit(1 if FAILS else 0)
