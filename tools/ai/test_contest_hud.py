#!/usr/bin/env python3
"""Stronghold contest HUD (user 10-23: "先做动画就行", then "帅一点" + "压迫感"): static checks for the animation-only client side.

- ContestHud / ContestSlot / ContestIncoming / ContestHudDemo are top-level and hold no inner types (render/tick path);
- the overlay is registered between the stronghold panel and the kill notice, and cleared on logout;
- the stronghold panel steps aside while the contest wave bar (H2) is up;
- the four elements and their key beats are in the code (banner hold, 3 blinks, +extension, fold timers, edge colours);
- /contesthud demo exists and drives only the public data calls; the preview page exists.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLI = ROOT / "src/main/java/com/yourname/radaraddon/campaign/client"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


def src(name):
    return (CLI / name).read_text(encoding="utf-8")


hud, demo = src("ContestHud.java"), src("ContestHudDemo.java")
for name in ["ContestHud.java", "ContestSlot.java", "ContestIncoming.java", "ContestHudDemo.java"]:
    body = src(name)
    tops = re.findall(r"^(?:public |final )*(?:final )?class (\w+)", body, re.M)
    inner = re.findall(r"^\s+(?:public |private |protected |static |final )*(?:class|record|interface|enum) \w+", body, re.M)
    check(len(tops) == 1 and not inner, f"{name} is one top-level class without inner types")

events = src("CampaignThreatHudEvents.java")
order = [events.find('"campaign_front"'), events.find('"campaign_contest"'), events.find('"campaign_kill"')]
check(all(i >= 0 for i in order) and order == sorted(order), "overlay registered between the stronghold panel and the kill notice")
check("ContestHud.clear()" in src("CampaignThreatHudLogout.java"), "contest HUD cleared on logout")
front = src("CampaignFrontHud.java")
check("private static void comms(GuiGraphics g, Font font, double now, int h, float minPx)" in hud and "comms(g, font, now, h, minPx);" in hud and "!ContestVoice.showing(now)) return;" in hud and "speaking = kind;" in src("ContestVoice.java"), "comms panel while a voice line plays (RX, code, gist, level meter)")
check('String str = endOut ? "--:--" : clock(remain);' in hud and "ContestHud.endTransport(left<0);" in front, "end transport out: the clock shows --:-- instead of sitting on 00:00")
import json as _json, os as _os
_snd = _json.load(open(_os.path.join(str(ROOT), "src/main/resources/assets/radaraddon/sounds.json"), encoding="utf-8"))
_voice = ["contest_open", "contest_level_up", "contest_wave2", "contest_wave3", "contest_wave4", "contest_wave5", "contest_lost", "contest_won",
          "contest_dispatch_air", "contest_dispatch_heli", "contest_dispatch_tactical", "contest_dispatch_naval", "contest_node_empty"]
check(all(k in _snd and all(_os.path.exists(_os.path.join(str(ROOT), "src/main/resources/assets/radaraddon/sounds/" + s.split(":")[1] + ".ogg")) for s in _snd[k]["sounds"]) for k in _voice), "voice lines: 13 sound events, every take's ogg present")
voice = src("ContestVoice.java")
check("SoundSource.VOICE" in voice and "now - LAST[kind] < DISPATCH_GAP || backlog(now) > DISPATCH_BACKLOG" in voice and "ContestVoice.tick();" in hud, "voice lines one at a time on the voice slider; dispatch lines spaced and dropped behind a backlog")
check("ContestVoice.say(ContestVoice.OPEN)" in front and "ContestVoice.say(ContestVoice.WON)" in front and "ContestVoice.say(ContestVoice.LOST)" in front and "if(hud)ContestVoice.say(ContestVoice.LEVEL_UP); // a wave held" in front and "if(!failed)ContestVoice.say(ContestVoice.LEVEL_UP);" not in front and "ContestVoice.say(ContestVoice.NODE_EMPTY)" in front and "if(hud&&ph==0)dispatch(was,s);" in front and "!ANNOUNCED.add(id)||before.contains(id)" in front, "voice lines on open / waves / side failure / lost / won / node empty / new inbound (once per unit)")
check("if (code == 3) ContestVoice.say(ContestVoice.AIR);" in src("CampaignThreatHud.java"), "threat warnings FTR/BMR/NAV/HEL say their dispatch line")
check("if((!ContestHud.active()||site.getLong(\"waveLeft\")<0)&&!NukeIntercept.showing())y=waveBar(" in front and "if(ContestHud.active())y=34;" in front, "stronghold wave bar steps aside for the contest wave clock (kept for side mission, repair, end transport out) and for the nuke-intercept panel (CZ-1)")
check("ContestHud.open(s.getInt(\"id\"),sec(s.getLong(\"waveLeft\")));ContestHud.frontline();" in front, "contest start: H1 banner, then the frontline cut-in (server-driven)")
check("if(wave==2)ContestHud.strike();else if(wave==3)ContestHud.arm();else if(wave>=5)ContestHud.nuclear();" in front, "wave 2/3/5 cut-ins after the THREAT LEVEL callout")
check("ContestHud.warZone(s.getList(\"side\",10).size(),sec(s.getLong(\"sideLeft\")))" in front and "ContestHud.setback();" in front and "ContestHud.budget(Math.max(0,s.getInt(\"airCap\")-was.getInt(\"airCap\"))" in front, "side mission start / done / failed cut-ins")
check("ContestHud.extend(sec(s.getLong(\"extend\")));ContestHud.raid();" in front and "ContestHud.won(s.contains(\"pay\")?s.getInt(\"pay\"):0)" in front and "ContestHud.lost();" in front, "formation drop (raid), capture (won + pay), loss cut-ins")
check("private static void contestSync(CompoundTag next)" in front and "ContestHud.resume(" in front and "ContestHud.syncClock(" in front, "contest HUD follows the nearest contested site (resume without banner, clock resync)")
check("private static double queue(double delay, double len)" in hud and "frontAt = queue(0, FRONT_LEN)" in hud and "levelAt = Math.max(now, busyUntil);" in hud and "busyUntil = levelAt + CALLOUT_HOLD + .3;" in hud and "if (bt < 0 || bt > CALLOUT_HOLD + .3) return 0;" in hud, "cut-ins queue behind the banner, the callout and each other")
check("CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom)" in hud, "kill notice stacks below the contest HUD")

beats = {
    "H1 banner: rules run out, decode, hold then flicker out": ["seg(t, 0, .3)", "BANNER_OUT", 'decode("ZONE CONTESTED"', "已摧毁据点武器 · 开始争夺此据点"],
    "H2 局势烈度: five stars, the new one slams in red and flickers": ["i < 5", '"局势烈度"', "star(sx, by, R5 * (1 + .9", "(bt - .15) / .08"],
    "H2 rolling digits, amber +extension": ["rollFrom.charAt(i)", '"+" + clock(extendBy)', "et < 1.2 ? AMB"],
    "H2 red in the last 30 s, compact after 8 s": ["remain < LATE_S", "WAVE_COMPACT_AFTER"],
    "H3 roster: icon, ACTIVE / REARM / STANDBY, sweep-in, fold": ['"ACTIVE"', '"REARM "', '"STANDBY"', "ROSTER_FOLD_AFTER"],
    "H4 edge carets, colours per kind, lock brackets, chime": ["kx = ", "HOS : trn ? TRN : W", "lock < 1", "NOTE_BLOCK_BIT"],
    "heat: colour by level, edge pulses, heartbeat from level 4": ["levelCol(level)", "HEAT_PULSE", "level >= 4", "HEAT_STEADY_5"],
    "heat: THREAT LEVEL slam with stars, shake, klaxon": ['"THREAT LEVEL "', "1 + .7 * (1 - outCubic", "star(tx, y + 25", "jolts on a level up", "NOTE_BLOCK_BASS"],
    "frontline cut-in: calm fly-past at three depths, near one close, push-in, handheld drift, rim light": ['"敌方前线部队开始行动"', "FRONT_SKY", "{2.8, .8, 330, -760", "double bell = Math.exp", "1.12 - .12 * ease", "// handheld", "orange rim"],
    "strike cut-in: high far bomber stream of three vics in true perspective (converging contrails, sheared planform), low fighter two-ship same heading, taller band, scene shakes": ['"敌方空中打击群出动"', "STRIKE_SKY", "STRIKE_H = 92", "BMR_ENGINES", "VICS = {{-150, 50, 650}, {-10, 59, 1100}, {115, 42, 1700}}", "c.transform(ax, ay, lx, ly)", "c.transform(ax, ay, 0, upy)", "BF * ey / z0", "contrails first, under every bomber", "wx = cx - 760 + 330 * t", "lx = cx - 900 + 460 * t", "(t - 2.58) / .35"],
    "raid cut-in: bombers head-on from the horizon, bombs fall ahead so the carpet walks towards the lens, flak, shake grows with nearer blasts": ['"敌方轰炸机群临空"', "RAID_SKY", "FRONT_BMR", "zl < 170 || tr > t", "amp += 200 / zl", "// fireball: a cluster of lobes", "// flak:", "the lead roaring overhead", "c.transform(0, ay, lx, 0)"],
    "AGM cut-in: two loadout swaps - heli rockets out, Hellfire quad in from the same side, snapped and armed; bomber bombs out, AGM in": ['"敌方已获得批准更换高级装备"', "width(font, title, 14, 0) / 2 + 8", "\"ENEMY UPGRADE AUTHORIZED\"", "ARM_SKY", "HELI_CLOSE", "SWAP_DIR", "SWAP_HELI", "SWAP_BMR", "RKT", "IRON_BOMB", "// the quad Hellfire launcher", "// snapped home", "// the hard cut", "\\u00d76", "HELLFIRE \\u00d74", "BOMB \\u00d73", "\"REMOVE\"", "\"MOUNT\"", "\"ARMED\""],
    "final-wave cut-in: report stack ticked red first, then a split screen - left a side-view fighter's ARM picks up radar waves, locks and launches; right T-3..1, nuclear white-out, mushroom cloud, dust wall hits the lens": ['"敌方已获得战术武器支援"', "\"TACTICAL WEAPONS SUPPORT AUTHORIZED\"", "boolean desk = t < NUKE_CUT", "\"RELEASE REQUEST\"", "\"APPROVED\"", "ticks = new double[][]{{bx, by, 1, PEN_INK, PEN_DONE}}", "0xD42A1E", "c.clipRect(cx - bw / 2, top", "c.clipRect(cx + 2, top", "ARM_ON_JET", "ARM_BADGES", "badge(c, sx + 6, sy - 17, 0", "badge(c, sx + 6, sy + 17, 1", "// the dish: a half disc", "// the feed: perpendicular to the dish's face", "// the X, slash by slash", "// breathing glow", "// a flash every 1.2 s; the trefoil turning", "// three blades, 60 degrees wide", "// radar waves from an emitter", "\"EMITTER DETECTED\"", "\"LOCK\"", "\"LAUNCH\"", "armPos(", "\"TAC-NUC SUPPORT\"", "\"DETONATION\"", "// the flash spills into the left half", "// the cap: a rolling flattened ring", "// condensation ring", "// the dust shock wall rolling in at the lens", "// the split"],
    "side-mission-failed cut-in: budget request ticked APPROVED, then a rake pushes heaps of pieces beside three nodes, rings and +n, budget counts up": ['"支线任务失败 · 敌方提高支援预算"', "SIDE MISSION FAILED", "\"BUDGET REQUEST\"", "desk(c, cx, y, bh, mid, t, shx, shy, 1)", "desk(c, cx, y, bh, mid, pt, shx, shy, 0)", "// the checklist: a box and a line of text per item", "LIST_N = 6", "BUDGET_NODE", "BUDGET_PUSH = {{-235, 16", "// its third of the grease-pencil ring", "PIECE_AT", "// the heap", "// the rake: head behind the heap", "\"SUPPORT BUDGET\"", "// a knock as each heap lands"],
    "side-mission-complete cut-in (its own design): pod's white-hot view, convoy tracked and lased, TTI, white-out, chain blasts down the convoy, burning wrecks, budget counts down": ['"支线任务完成 · 敌方支援受挫"', "SIDE MISSION COMPLETE", "roadAt(", "convoyU(", "// the convoy: driving, then burning wrecks", "supplyTruck(c, x, yy, hd, i == 2)", "// tyres", "// the hood", "\"LASING\"", "\"TTI \"", "\"SPLASH\"", "\"DESTROYED\"", "// the sensor whites out", "// the track box: on the lead truck as it slews in", "\"ENEMY SUPPORT\"", ", AMB);"],
    "rally-point strike side-mission cut-in (first the war zone): one fixed lens, two detailed 3D broadside T-72Bs abreast (nearer cropped) driving with moving tracks and heavy dust, braking, the C-17 in true perspective over the lens, 3D bundles gliding down on chutes close to the lens, flares that burn out on the ground, the turrets swinging to the lens": ['"支线任务 · 轰炸敌方集结点"', "STRIKE THE ENEMY RALLY POINT", "c.rotate(-3)", "private static double[] zoneProj(", "c17Fly(c, pl, cx, hz, t)", "c17Tube(polys, cols, p, cx, hz, -41, 44, 28, 0, 0,", "flareAt(cx, hz, e, dir, d0)", "private static boolean flareOut(", "ZONE_FLARES", "ZONE_TANKS = {{.6, 20, .1}, {-4, 9, 0}}", "Math.atan2(tk[1], -tk[0]) - .06", "zt - gl * .1 * st", "ZONE_DROP_TO = {{5, 21}, {12, 25}, {-1, 30}}", "private static double[] zoneDrive(", "// stopped, rocking back on its springs, the dust settling", "c.rotate(pitch)", "roll / 3.75", "private static void t72Item(", "private static void t72Brick(", "// Kontakt-1 on the skirt's front panels", "// the canvas boot over the gun's root, in folds", "private static void zoneCargo(", "// facing away from the lens", "// the muzzle, turned to the lens", "\"ARMOR ACTIVE\"", "\"FLARES\"", "\"HIT RALLY POINT\"", "public static void warZone(int zones, int limitSec)", "\"AD ZONES  ×\" + zoneCount", "\"TIME LIMIT %d:%02d\""],
    "strike wingman barrel-rolls round the flight line (moves, not on the spot): profile with cos, planform with sin": ["double phi = 2 * Math.PI * ease(seg(t, 1.1, 3.3))", "wk = 1 / (1 + .5 * Math.sin(phi))", "cx + (wx - cx) * wk, mid + (wy - mid) * wk", "9 * (1 - Math.cos(phi))", "jet(c, lx, ly, 2.1, t + .3, 0)", "c.scale(1, cs)", "c.scale(1, sn)", "PLAN_WINGS", "PLAN_CANOPY"],
    "contest-lost cut-in: dusk, fixed lens, two 3D M901 Patriot launchers (mid and near) slowly raising their packs to 38 deg with a clunk, a 3D CH-53E orbiting, hovering, lowering a sling-loaded pallet into its downwash and letting it go": ['"争夺失败 · 敌方加固据点"', "CONTEST LOST · ENEMY FORTIFIES THE SITE", "LOST_PACS = {{4, 34, 1.1}, {-8, 17, 1.5}}", "LOST_ELEV = 38", "private static void pac3(", "private static void pacBox(", "// facing away from the lens", "pacWheel(items, ox, oz, x, -1, -1)", "// the rams: chrome rod, then the barrel over it", "// the data cable, sagging", "private static void pacDetail(", "private static double[] hull2(", "private static void ch53Fly(", "// the canted tail pylon", "// the gull-winged stabiliser", "// its upper half in the light", "ch53TailRotor(", "// the downwash's dust ring", "zoneCargo(c, load, hd + .3, 0, 0, cx, hz, sz)", "// a clunk as each pack stops", "\"ELEV \" + elv", "\"SLING LOAD\"", "\"SITE LOST\""],
    "missile-cruiser side-mission cut-in: through a submarine periscope riding the swell, a 3D Slava-class cruiser (hull loft with red bottom, P-500 banks, foremast, funnels, ensign); two sea-skimming Harpoons broach, boost and skim in; a wave over the lens; chaff and CIWS tracer; both hit, the P-500 banks go up, it settles listing": ['"支线任务 · 摧毁敌方导弹舰"', "SINK THE ENEMY MISSILE CRUISER", "SHIP_HULL = {{-93, 7, 9}", "private static double[] shipW(", "private static void shipFace(", "private static void shipSolid(", "private static void shipTube(", "private static void shipDraw(", "// the red bottom", "// the P-500 banks", "// Top Pair", "// the periscope riding the swell", "private static double[] shipMissile(", "// weaving over the swell", "// the broach", "// the booster's smoke", "// chaff: rockets up from either beam", "// the AK-630s hosing tracer", "// the hits: flash, fireball", "{SHIP_BLAST, 26, 15, -3, 1.9}", "roll = .02 * Math.sin(t * .9) - .3 * dmg", "// a wave washing over the lens", "c.clipRect(cx - 260, y - 60, cx + 260, wl)", "// the stadimeter's rungs", "\"HARPOON  ×2\"", "\"TTI 0:%02d\"", "\"HIT  ×\" + hits", "\"TARGET SINKING\""],
    "contest-won cut-in: dawn, a moving camera (low behind a burning wreck, crane up, pull back, pan to the flag, settle on it against the sun) with ground parallax; the flag going up and flying in 3D, no people; our 3D jets in from behind the camera, over, climbing away into the sunrise": ['"争夺胜利 · 据点已占领"', "CONTEST WON · SITE CAPTURED", "WON_CAM = {{-9, -.9, 30, 0, 2}", "WON_JET = {{-8, 9, -70}", "private static void wonCamAt(", "if (camOn) {   // the moving camera", "nx * (camX - fx) + ny * (camY - fy) + nz * (camZ - fz) <= 0", "pac3(c, wx, wz, wr[2], cx, mid, .8)", "// the ground's grass, stones and debris", "// flames licking up off the wreck", "private static void wonJet(", "// the afterburners: nozzle glow", "// tilting up after the jets as they go over", "private static void wonFlag(", "// the amber band along its foot", "// the halyard", "// the sun's streak across the lens", "\"CONTROL \" + pct", "\"SITE CAPTURED\""],
    "results carry the server's numbers: the side-mission failure shows the slots it adds, the capture this player's reward counting up, the loss the node's ten minutes of invulnerability": ["public static void budget(int airSlots, int bomberSlots)", "\"AIR SLOT  +\" + budgetAir", "\"BMR SLOT  +\" + budgetBmr", "public static void won(int reward)", "\"REWARD  +\" + Math.round(wonReward", "\"INVULN %d:%02d\""],
}
for name, needles in beats.items():
    check(all(n in hud for n in needles), name)

check("ContestHud.warZone()" in demo and "now - zoneAt > ZONE_LEN" in hud and "zoneCut(g, font, now, w, minPx)" in hud, "war-zone cut-in played in the demo and kept alive while shown")
check("ContestHud.missileShip()" in demo and "now - shipAt > SHIP_LEN" in hud and "shipCut(g, font, now, w, minPx)" in hud, "missile-cruiser cut-in played in the demo and kept alive while shown")
check("ContestHud.won()" in demo and "now - wonAt > WON_LEN" in hud and "wonCut(g, font, now, w, minPx)" in hud, "contest-won cut-in played in the demo before the close and kept alive while shown")
check("ContestHud.lost()" in demo and "now - lostAt > LOST_LEN" in hud and "lostCut(g, font, now, w, minPx)" in hud, "contest-lost cut-in played in the demo before the close and kept alive while shown")
check("ContestHud.setback()" in demo and "now - setbackAt > WIN_LEN" in hud and "setbackCut(g, font, now, w, minPx)" in hud, "side-mission-complete cut-in played in the demo and kept alive while shown")
check("ContestHud.budget()" in demo and "now - budgetAt > BUDGET_LEN" in hud and "budgetCut(g, font, now, w, minPx)" in hud, "side-mission-failed cut-in played in the demo and kept alive while shown")
times = [float(x) for x in re.search(r"AT = \{([^}]*)\}", demo).group(1).split(",")]
check(all(a < b for a, b in zip(times, times[1:])), "demo script times ascend (the demo steps through them in order)")
check("ContestHud.nuclear()" in demo and "now - nukeAt > NUKE_LEN" in hud and "nukeCut(g, font, now, w, minPx)" in hud, "final-wave cut-in played in the demo after wave 5 and kept alive while shown")
check("ContestHud.arm()" in demo and "now - armAt > ARM_LEN" in hud and "armCut(g, font, now, w, minPx)" in hud and "raidCut(g, font, now, w, minPx)" in hud, "AGM cut-in played in the demo after wave 3 (raid kept as a spare), both kept alive while shown")
check('literal("contesthud")' in demo and 'literal("demo")' in demo and 'literal("stop")' in demo, "/contesthud demo | stop")
check(not re.search(r"ContestHud\.(AIR|BOMB|INCOMING)", demo), "demo drives only the public data calls")
check("motion streaks" not in hud, "no streak bars trailing the near helicopter (user: '唐突')")
check("double whip" not in hud and "rt < 0 || rt > 1.2" not in hud, "no whip-pan / rocket shots: an announcement, not a dogfight (user)")
check("-31 - fl" in hud and hud.count("c.scale(-1, 1)") == 0, "strike fighters fly the bombers' heading (user: '方向一样')")
check((ROOT / "docs/ai/previews/campaign-contest-hud.html").exists(), "preview page present")

print("ALL PASS" if not FAILS else f"{len(FAILS)} FAILED")
sys.exit(1 if FAILS else 0)
