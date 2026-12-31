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
check('if(key.equals("city_siege"))return value==0||value==1;' in cfg, "config: city_siege is a 0/1 switch and 0 can be set")

rt = rd("CampaignRuntime.java")
i, j = rt.find("CampaignFront.tick(l,d);"), rt.find("CampaignCitySiege.tick(l,d);")
check(i >= 0 and j > i and rt.rfind("if(d.clock%20!=0)return;", 0, i) >= 0, "runtime: siege tick once a second, after CampaignFront.tick")
check("CampaignCitySiege.clear();" in rt[rt.find("public static void unload"):], "runtime: siege state cleared on level unload")

sd = rd("CampaignSiegeData.java")
check('"radaraddon_campaign_sieges"' in sd, "save: the sieges have their own save file (no city save file changes)")
for key in ("seeds", "siege", "taken"):
    check(('"' + key + '"') in sd, "save: per town slot key " + key)
check('"main" + z' in sd and "Arrays.fill(main, -1)" in sd, "save: per zone main town, -1 when not chosen")
def code(f):  # comments may name the siege (S4a's replan doc); only code must not
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", rd(f), flags=re.S).lower()
check("siege" not in code("CampaignCityData.java") and "siege" not in code("CampaignCityBuild.java"), "save: CampaignCityData / CampaignCityBuild code untouched by S3 (city files stay the city session's)")

check('VERSION="11"' in rd("CampaignNetwork.java"), "network: campaign channel 11")
check('data.put("siege",siege)' in rd("CampaignIntel.java"), "snapshot: carries the siege view")

cs = rd("CampaignCitySiege.java")
body = cs[cs.find("public final class CampaignCitySiege"):]
check(not re.search(r"\n\s+(static\s+|private\s+|public\s+|final\s+)*(class|record|enum|interface)\s+\w+", body), "siege: no nested types (project rule)")
check("l.isLoaded(b)" in cs and cs.find("l.isLoaded(b)") < cs.find("l.getHeight(Heightmap"), "siege: terrain read only in loaded chunks")
check("CampaignIntel.playerPos(" in cs and ".position()" not in cs, "siege: players placed by CampaignIntel.playerPos (TK-004)")
code = re.sub(r"/\*.*?\*/|//[^\n]*", "", cs, flags=re.S)
check(not re.search(r'live_limit|OVER_LIMIT|fighter_cap|bomber_cap', code), "siege: budget numbers untouched (code, not comments)")
check("GROUP_BASE = 900000" in cs and "-(GROUP_BASE + slot)" in cs, "siege: its own aircraft group range")
layout = cs[cs.index("static SiegeSectors sectors("):cs.index("private static boolean anotherSiege")]
check("SiegeSectors.circles(" in layout and "supplyAsync(" not in layout and "CampaignCityBuild.pool()" not in layout
      and "sd.seeds.put(" in layout, "siege: resolve and persist objectives without queueing behind city builds")
check("tankOrders" in cs and "ORDER_TTL" in cs, "siege: tank orders queued for S5 and dropped when stale")
check("SiegeGate.pickMain(" in cs and "sd.main[zone]" in cs, "siege: one main town a zone (user 11-06), chosen by SiegeGate.pickMain and saved")
check("cd.state.length" in cs and "Math.floorMod(slot, ZONES)" in cs, "siege: keyed by town slot (CITY-31), zone = slot % ZONES")
check("CampaignCityBuild.planOf(slot)" in layout and "CampaignCityBuild.replan(cd,slot)" in layout
      and "PLAN_WAIT = 60" in cs and "d.clock - WANTED[slot] < PLAN_WAIT" in layout
      and "new SiegeGround(" in layout and "SiegeSeeds.layout(ground," in layout and "if(layout==null)return null;" in layout,
      "siege: bounded street lookup with connected dry terrain required")

fr = rd("CampaignFront.java")
check("static boolean free(ServerLevel l,CampaignSavedData d){return current(d)==null&&!CampaignCitySiege.anyActive(l,d);}" in fr, "one fight at a time: a stronghold opens only with no town siege running")
check(fr.count("if(free(l,d))") == 2 and "if(current(d)==null)open(" not in fr and "if(current(d)==null)for(" not in fr, "one fight at a time: both places that open a queued stronghold check free()")
launch = cs[cs.index("static String launch("):cs.index("public static String land(")]
check("CampaignFront.current(" not in launch and "!sd.siege.isEmpty()||board.active()>=0" in launch,
      "siege: only another siege or operation blocks the launch on grounds of combat")
check("FriendGroup.all(l)" in cs and "CampaignIntel.exempt(" not in cs and "FilmMode.hidden(p)" in cs
      and "p.isSpectator()" in cs and "FakePlayer" in cs, "siege: creative participants and unassigned friendlies can arrive")

# ---- S2: HUD and Xaero overlay ----
CL = C / "client"
cc = (CL / "CampaignClient.java").read_text(encoding="utf-8")
check("SiegeClient.onSnapshot(n);state=n;" in cc and cc.count("SiegeClient.clear();") == 2, "S2: snapshots feed SiegeClient; cleared on logout and on a cleared campaign")
xo = (C.parent / "client/StrikeZoneXaeroOverlay.java").read_text(encoding="utf-8")
check("SiegeXaeroLayer.paint(g,w,h,camX,camZ,px,dimDiv);" in xo, "S2: sectors drawn on the Xaero world map")
check("SiegeXaeroLayer" not in (CL / "CampaignMapScreen.java").read_text(encoding="utf-8") and "SiegeXaeroLayer" not in (CL / "SiegeHud.java").read_text(encoding="utf-8"), "S2: sectors only on Xaero (not the mod's own map, not the HUD)")
check('registerAboveAll("campaign_siege"' in (CL / "CampaignThreatHudEvents.java").read_text(encoding="utf-8"), "S2: the siege HUD is a registered overlay")
for name in ("SiegeClient.java", "SiegeHud.java", "SiegeXaeroLayer.java"):
    src = (CL / name).read_text(encoding="utf-8")
    body2 = src[src.find("public final class"):]
    check(not re.search(r"\n\s+(static\s+|private\s+|public\s+|final\s+)*(class|record|enum|interface)\s+\w+", body2), "S2: " + name + " declares no nested types")
hud = (CL / "SiegeHud.java").read_text(encoding="utf-8")
cols = set(re.findall(r"0x[0-9A-Fa-f]{8}", hud))
check(cols <= {"0xFF62B6FF", "0xFFFF5A4A", "0xFFE9E4DC", "0xFF98A0AA", "0x9E0A0C0F", "0x80E9E4DC"}, "S2: the HUD uses only blue / red as state colours (user 11-06), plus text greys")
check("hp" in cs and '"he"' in cs and "SHAPES_SENT.values()" in cs, "S2: snapshot carries the player's sector heads; outlines resent after a relog")

# ---- S4b: the town air-defence ring ----
fl = rd("CampaignCityFlak.java")
fs = rd("CampaignCityFlakShot.java")
fv = rd("city/CityFlakVerdict.java")   # S4b's order of reasons (integration 11-06 diagnostics)
check("CampaignCityFlak.tick(l,d);" in rt, "S4b: the flak runs from the campaign tick")
check("if (!CampaignCitySiege.enabled(d) && !CampaignStrikeFlak.any())" in fl, "S4b: gated by city_siege (STRIKE-2: or a bombing contract's town)")
sf = rd("CampaignStrikeFlak.java")
check("CampaignCitySiege.taken(l, slot)" in fl and "CityFlakVerdict.why(" in fl and "CampaignStrikeFlak.mode(sieges, why," in fl
      and "else if (mode == CampaignStrikeFlak.TRUE_AIM) ACTIVE.put(slot, guns);" in fl
      and "if (taken) return" in fv and "if (!capital && !main) return" in fv,
      "S4b: taken towns and scenery towns never fire on their own; the capital and main towns may (STRIKE-2: a bombing contract's town fires scattered)")
check("if (!capital && !besieged && !provoked) return" in fv and "now - p <= PROVOKED_FOR" in fl and "PROVOKED_FOR = 2 * 60 * 20" in fl, "S4b: a main town fires under siege or for 2 min after being provoked; the capital always")
check("IN_FLIGHT = 64" in fl and "FLYING.size() >= IN_FLIGHT" in fl and "ready.sort(" in fl, "S4b: at most 64 rounds in flight, nearest-target guns first")
check("LIGHT_GAP = 10, HEAVY_GAP = 60, BURST = 40, REST = 40" in fl, "S4b: light 120/min in 2 s bursts with 2 s rests, heavy 20/min")
check("LIGHT_RANGE = 500, HEAVY_RANGE = 900" in fl and "MIN_AGL = 8" in fl, "S4b: ranges 500 / 900, targets above 8 blocks over their ground")
check("CampaignCiws.pickAir(l, m, keep, range, x -> {" in fl and "inSight(" in fl and "friendlyInLine(" in fl, "S4b: aircraft only (TAOV's class or a hull in the air: pickAir), in sight from the muzzle, no friendly in the line")
check('"antiair_he_shell"' in fs and 'ModList.get().isLoaded(CBCMS)' in fs and "CampaignGepardGun.PROXIMITY" in fs and '"shrapnel_shell"' in fs and '"timed_fuze"' in fs and 'putInt("FuzeTimer", timer)' in fs, "S4b: heavy = CBCMS antiair_he_shell, CBC shrapnel without CBCMS (D9); timed fuze (user 11-06), proximity only without one")
check("CampaignGepardGun.fire(l, muzzle, aim, true, range, source)" in fs, "S4b: light = the Gepard's proximity-fused flak_autocannon")
check("l.isPositionEntityTicking(BlockPos.containing(m))" in fl and "pathClear(" in fl and "CityFlakAim.elevOk(" in fl, "S4b user 11-06: no fire from a chunk that does not tick, path clear of blocks, 35..90 degrees (tools/ai/test_city_flak_aim.py fires the real code)")
check("HEAVY_HP = 4, LIGHT_HP = 3" in fl and "CAPITAL_REPAIR = 20 * 60 * 20" in fl and "Long.MAX_VALUE" in fl, "S4b: D8 - sites silenced by hits; the capital's back in 20 min, a main town's when the siege ends")
check("l.isLoaded(" in fl and fl.find("l.isLoaded(b)") < fl.find("l.getHeight("), "S4b: terrain read only in loaded chunks")
for name, src in (("CampaignCityFlak.java", fl), ("CampaignCityFlakShot.java", fs)):
    body3 = src[src.find("public final class"):]
    check(not re.search(r"\n\s+(static\s+|private\s+|public\s+|final\s+)*(class|record|enum|interface)\s+\w+", body3), "S4b: " + name + " declares no nested types")

# ---- OP test commands (/campaign siege) ----
sc = rd("CampaignSiegeCommands.java")
check("CampaignSiegeCommands.node()" in rd("CampaignCommands.java"), "commands: /campaign siege registered")
check('literal("siege").requires(s -> s.hasPermission(2))' in sc and all('literal("' + k + '")' in sc for k in ("test", "status", "take", "end")), "commands: test / status / take / end, OP only")
cmd = cs[cs.index("static String test("):cs.index("static String status(")]
check("FORCED.contains(slot) && begin(l,d,cd,sd,slot)" in cs and "begin(l, d, cd, sd, pick)" in cmd,
      "commands: test uses the normal begin path including deferred layout")
check("CampaignFront.current(d)" not in cmd and "activeSlot()" in cmd and "OperationBoard.get(l).active()" in cmd,
      "commands: test respects other sieges and active plans, independent of ordinary contests")
check("city.force(i)" in cs and "events(l, d, cd, slot, city, sec, recent, me, town)" in cs, "commands: take raises the same events as a real take (rewards, banner, win)")
fin = cs[cs.find("private static void finish("):]
check(all(k in fin[:1500] for k in ("infantry.end(l, slot)", "CampaignCityFlak.forget(slot)", "tankOrders.removeIf", "infantryOrders.removeIf", "\"RETURN\"")), "commands: end clears what a normal end clears (aircraft home, soldiers, pending orders, gun wear)")
check("finish(l, d, sd, slot, true)" in cs and "finish(l, d, sd, slot, false)" in cs, "commands: a win and an operator's end share finish()")
check("putInt(\"" not in sc and "SavedData" not in sc, "commands: no save keys of their own")

check("garrison(l, d, slot, city, sec," in cs and "city.garrisonSquads()" in cs and "SiegeDirector.garrison(players, city.capital)" in cs, "garrison: a beginning siege queues soldier squads and the garrison's tanks")
check("if (in.frontTarget < 0) in.frontTarget = SiegeCity.busiest(LAST_P[slot]);" in cs, "garrison: with nothing held, ground orders go where the players are")

check("steer(l, d, slot, c, inTown);" in cs and "IDLE_HOME = 180" in cs and "CampaignIntel.TRACK_HOLD" in cs, "aircraft: siege aircraft re-aimed at players in town every second, home after 3 min with nobody")
check("if (!heli && CampaignIntel.playerShip(p) == 0) continue;" in cs and "in.playersInVehicles = true" in cs, "aircraft: fixed-wing only go for players in vehicles; the director knows whether any are")

print("ALL PASS" if not FAILS else str(len(FAILS)) + " FAILED")
sys.exit(1 if FAILS else 0)
