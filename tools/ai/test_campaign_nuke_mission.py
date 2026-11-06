"""CZ-1: the new aircraft in the stronghold contest and the wave-4 nuke-intercept side mission (user 10-25).

1. Runs the real NukeMission (state machine), CampaignSite (the mission's optional save keys), CampaignSiege (type tables) and
   CampaignFront.pick (role-aware slot pick, extracted) against the small stubs of test_campaign_capture.
2. Source contracts: hulls flown by the ground-attack / helicopter AI (adopt / disown / release before the wreck and the teardown,
   the campaign stops steering them, their rounds pass the launch gate, campaign target filter), wave 4 starts the mission, the AI's
   node nuke fails the contest with a longer repair (no CampaignNuke ruin), the snapshot "nk" and channel 10, the client HUD / cut-ins /
   siren / fall clock, the sounds.
Run: python tools/ai/test_campaign_nuke_mission.py
"""
from pathlib import Path
import json
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
C = J / "campaign"
CL = C / "client"
TAC = J / "ai/tac"
RES = ROOT / "src/main/resources/assets/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(p):
    return Path(p).read_text(encoding="utf-8")


# the capture test's stubs (CompoundTag, Vec3, CampaignUnit, ...), without running that test
_cap = rd(ROOT / "tools/ai/test_campaign_capture.py")
_ns = {"Path": Path}
exec(_cap[_cap.index("STUBS = {"):_cap.index("def probe")], _ns)
STUBS = {k: v for k, v in _ns["STUBS"].items() if not k.endswith("SiteProbe.java")}

front = rd(C / "CampaignFront.java")
pick_src = re.search(r"    /\*\* How well type t.*?\n    static int pick\(CampaignSite s,boolean bomber,long clock,int roles\)\{.*?\n    \}\n", front, re.S)
check(pick_src is not None, "CampaignFront.pick(s, bomber, clock, roles) found")

PROBE = r"""package com.yourname.radaraddon.campaign; import net.minecraft.world.phys.Vec3;
public class NukeProbe { static int n; static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static int step(int st,boolean destroyed,boolean gone,boolean live,boolean dropped,boolean tossing,double dist,long clock,long start,long impact,boolean virt,boolean fast){
  return NukeMission.step(st,destroyed,gone,live,dropped,tossing,dist,clock,start,impact,virt,fast);}
 PICK
 public static void main(String[] a){
  int I=NukeMission.INBOUND,R=NukeMission.RUNIN,T=NukeMission.TOSS,A=NukeMission.AWAY,D=NukeMission.DONE,F=NukeMission.FAILED;
  // the approach
  ok(step(I,false,false,false,false,false,5900,100,0,0,false,false)==I,"virtual, far out: inbound");
  ok(step(I,false,false,true,false,false,2400,100,0,0,false,false)==R,"inside 2.5 km: the low run-in");
  ok(step(R,false,false,true,false,true,900,100,0,0,false,false)==T,"the AI pulls up: toss");
  ok(step(T,false,false,true,false,false,3000,100,0,0,false,false)==T,"never back to an earlier state");
  ok(step(R,false,false,true,true,false,300,100,0,0,false,false)==A,"the AI let the bomb go: away");
  ok(step(I,false,false,false,false,false,1400,100,0,0,false,false)==A,"virtual inside 1.5 km: counts as tossed");
  ok(step(I,false,false,true,false,false,1400,100,0,0,false,false)==R,"a real hull inside 1.5 km has not tossed until the AI says so");
  // won / withdrawn
  ok(step(R,true,true,true,false,false,1000,100,0,0,false,false)==D&&NukeMission.won(R,true),"shot down before the toss: won");
  ok(step(R,true,true,true,true,false,1000,100,0,0,false,false)==A,"dropped and shot down the same second: the bomb is still coming");
  ok(step(I,false,true,false,false,false,4000,100,0,0,false,false)==D&&!NukeMission.won(I,false),"gone without a kill: over, no reward");
  long to=NukeMission.timeout(false);
  ok(step(I,false,false,true,false,false,4000,to-1,0,0,false,false)==I&&step(I,false,false,true,false,false,4000,to,0,0,false,false)==D,"10 min without a toss: withdrawn");
  ok(NukeMission.timeout(true)<to,"fast mode: shorter timeout");
  // the bomb
  long imp=1000;
  ok(step(A,false,false,true,false,false,0,imp+NukeMission.DUD-1,0,imp,false,false)==A,"a real bomb: waits for its detonation (CampaignFront.nukeHit)");
  ok(step(A,false,false,true,false,false,0,imp+NukeMission.DUD,0,imp,false,false)==D&&NukeMission.won(A,false),"no detonation by impact + 60 s: the bomb was stopped, won");
  ok(step(A,false,false,false,false,false,0,imp-1,0,imp,true,false)==A&&step(A,false,false,false,false,false,0,imp,0,imp,true,false)==F,"a virtual bomb goes off at its impact time");
  ok(step(D,false,false,true,true,true,0,99999,0,0,false,false)==D&&step(F,false,false,true,false,false,0,99999,0,0,false,false)==F&&step(NukeMission.NONE,true,true,true,true,true,0,1,0,0,false,false)==NukeMission.NONE,"terminal states stay");
  ok(NukeMission.repair(false)==15*60*20&&NukeMission.repair(true)==90*20&&NukeMission.repair(false)>CampaignSiege.repairTicks(new CampaignSite()),"the node rebuilds later after a nuke (15 min, fast 90 s) than after a normal loss");
  ok(NukeMission.AT_WAVE==4&&NukeMission.ENTRY_R>=6000&&NukeMission.TOF==15*20&&NukeMission.BLUEPRINT.equals("default:jh17-nuke"),"after wave 4, 6 km out, 15 s fall (10-25 log: about 295 ticks), jh17-nuke");
  // save / load
  CampaignSite s=new CampaignSite();s.id=4;s.zone=1;s.state=CampaignSite.CONTESTED;s.nodeType="PAC";s.wave=4;s.phase=CampaignSite.SIDE;
  s.nukeState=A;s.nukeUnit=java.util.UUID.randomUUID();s.nukeStart=500;s.nukeImpact=940;s.nukeVirtual=true;s.nukeWon=false;
  CampaignSite r=CampaignSite.load(s.save());
  ok(r.nukeState==A&&s.nukeUnit.equals(r.nukeUnit)&&r.nukeStart==500&&r.nukeImpact==940&&r.nukeVirtual,"the mission survives a save");
  CampaignSite plain=new CampaignSite();plain.id=1;CampaignSite none=CampaignSite.load(plain.save());
  ok(none.nukeState==NukeMission.NONE&&none.nukeUnit==null,"a site without the mission (an old save) loads without it");
  var bad=s.save();bad.putInt("nukeState",42);ok(CampaignSite.load(bad).nukeState==NukeMission.NONE,"an unknown mission state is dropped, the site kept");
  s.nukeState=D;s.nukeWon=true;ok(CampaignSite.load(s.save()).nukeWon,"won flag saved");
  // the type tables: appended only
  ok(CampaignSiege.TYPES==14&&CampaignSiege.NAME.length==14&&CampaignSiege.BLUEPRINT.length==14&&CampaignSiege.KIND.length==14&&CampaignSiege.COOLDOWN.length==14&&CampaignSiege.FROM_WAVE.length==14&&CampaignSiege.ROLE.length==14&&CampaignSiege.BLUEPRINT_ALT.length==14,"14 types, every table 14 long");
  ok(CampaignSiege.BLUEPRINT[0].equals("default:noxes-FOX2")&&CampaignSiege.BLUEPRINT[3].equals("default:rseji-AGM")&&CampaignSiege.BLUEPRINT[7].equals("default:il-28jdam"),"the first 8 types unchanged (saved slot types)");
  ok(CampaignSiege.BLUEPRINT[8].equals("default:jh17")&&CampaignSiege.BLUEPRINT[10].equals("default:rseji-rk")&&CampaignSiege.BLUEPRINT[11].equals("default:rseji-aa"),"new attack jet and helicopters appended");
  ok(CampaignSiege.blueprint(12,0).equals("default:jh17-bomb")&&CampaignSiege.blueprint(12,1).equals("default:noxes-bomb")&&CampaignSiege.blueprint(13,1).equals("default:noxes-jdam"),"bomb / JDAM types alternate jh17 / noxes by unit");
  ok(CampaignSiege.newAi(2)&&CampaignSiege.newAi(3)&&CampaignSiege.newAi(8)&&CampaignSiege.newAi(13)&&!CampaignSiege.newAi(0)&&!CampaignSiege.newAi(4),"rseji / rseji-AGM and the new types fly the new AI; fighters and il-28s keep theirs");
  ok(CampaignSiege.bomber(12)&&CampaignSiege.bomber(13)&&!CampaignSiege.bomber(8)&&CampaignSiege.bomber(4)&&!CampaignSiege.bomber(2),"bomb / JDAM jets take bomber slots, the rest air slots");
  // role-aware pick
  CampaignSite p=new CampaignSite();p.wave=3;long clk=100000;
  int AIR=CampaignSiege.ROLE_AIR,GND=CampaignSiege.ROLE_GROUND;
  for(int k=0;k<CampaignSiege.TYPES;k++)p.ready[k]=0;p.ready[0]=10;p.ready[1]=20;   // fighters ready first
  int g=pick(p,false,clk,GND);ok(g>=0&&(CampaignSiege.ROLE[g]&GND)!=0,"only ground targets: no fighter, an attack type");
  int ai=pick(p,false,clk,AIR);ok(ai==0||ai==1||(CampaignSiege.ROLE[ai]&AIR)!=0,"a player in the air: a type that can fight them");
  ok((CampaignSiege.ROLE[pick(p,false,clk,AIR)]&AIR)!=0&&pick(p,false,clk,AIR)<=1,"fighters first when a player flies");
  int none2=pick(p,false,clk,0);ok(none2==2&&p.ready[none2]==0,"no target at all: the old rule, whichever is ready first");p.ready[2]=p.ready[3]=p.ready[8]=p.ready[9]=p.ready[10]=p.ready[11]=50;ok(pick(p,false,clk,0)==0,"... the FOX2 when it is the first ready");
  System.out.println("NUKE "+n+" checks");
 } }"""


def probe():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java or pick_src is None:
        print("SKIP probe: no JDK")
        return
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        files = dict(STUBS)
        files["com/yourname/radaraddon/campaign/NukeProbe.java"] = PROBE.replace("PICK", pick_src.group(0).replace("static int pick(", "static int pick("))
        for rel, text in files.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
        for name in ("CampaignSite.java", "SiegeSlot.java", "CampaignSiege.java", "NukeMission.java"):
            shutil.copy(C / name, t / "src/com/yourname/radaraddon/campaign" / name)
        src = [str(p) for p in (t / "src").rglob("*.java")]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out")] + src, capture_output=True, text=True)
        check(r.returncode == 0, "NukeMission / CampaignSite / CampaignSiege / pick compile: " + r.stderr[-900:])
        if r.returncode:
            return
        r = subprocess.run([java, "-ea", "-cp", str(t / "out"), "com.yourname.radaraddon.campaign.NukeProbe"], capture_output=True, text=True)
        check(r.returncode == 0 and "NUKE" in r.stdout, "behaviour: " + (r.stdout + r.stderr)[-900:])
        if r.returncode == 0:
            print(r.stdout.strip())


probe()

# ---- the new AI flies campaign hulls ----
pilots = rd(C / "CampaignAiPilots.java")
ga = rd(TAC / "GaDriver.java")
heli = rd(TAC / "HeliDriver.java")
bodies = rd(C / "CampaignBodies.java")
combat = rd(C / "CampaignCombat.java")
events = rd(C / "CampaignEvents.java")
gasense = rd(TAC / "GaSense.java")
helisense = rd(TAC / "HeliSense.java")
tacd = rd(TAC / "TacDriver.java")
check("public static String adopt(ServerLevel l, long sid, int loadout)" in ga and "public static String adopt(ServerLevel l, long sid, int kind)" in heli, "both drivers adopt a campaign hull")
check("ADOPTED.contains(sid)) continue;" in ga and "ADOPTED.contains(sid)) continue;" in heli, "the scan never drops (or takes) an adopted hull")
check("return p == null || !p.nuke ? -1 : p.nukeAt;" in ga and "GaDriver.nukeReleasedAt(u.shipId)" in front
      and "s.nukeImpact=d.clock+NukeMission.TOF-late;" in front, "the fall clock runs from the real release tick, not the once-a-second check")
check("TacDriver.eligible" not in ga.split("public static String adopt")[1].split("public static void disown")[0], "adopt skips the campaign refusal (TacDriver.eligible) on purpose")
check("CampaignBodies.member(l, sid)" in tacd, "the roster scan still refuses campaign units")
check("if (ADOPTED.remove(sid)) drop(l, sid, ship, why);" in ga and "if (ADOPTED.remove(sid)) drop(l, sid, ship, why);" in heli, "disown hands only adopted hulls back")
check("CampaignAiPilots.letGo(sid);" in ga.split("if (p.gone())")[1].split("deleteShipById")[0], "an adopted nuke ship is handed back to the campaign after its run, not deleted")
check("HeliDriver.adopt(l,sid,HeliRoster.kind(name)):GaDriver.adopt(l,sid,GaRoster.loadout(name))" in pilots and "GaDriver.nukeAt(l,sid,centre)" in pilots, "CampaignAiPilots adopts by kind / loadout; the nuke bomber aims at the node centre")
check("CampaignAiPilots.tick(l,d,u,ship)" in bodies and "&&!CampaignAiPilots.flies(u.shipId)){" in bodies, "CampaignBodies ticks the pilots and does not steer a flown hull")
check("if(CampaignAiPilots.flies(id))return true;" in bodies, "holdsPilot: the old brains stand down on a flown hull")
check("CampaignAiPilots.release(l,u.shipId,ship,\"战役虚化\")" in bodies and bodies.index("CampaignAiPilots.release(l,u.shipId,ship") < bodies.index("u.representation=\"DEMATERIALIZING\""), "release before the teardown")
wreck = rd(C / "CampaignWreck.java")
check("CampaignWreck.start(l,d,u)" in combat and wreck.index("CampaignAiPilots.release(l,u.shipId,ship") < wreck.index("FALLING.put(u.id,d.clock)"), "release before the wreck flies it")
check(events.index("if(CampaignAiPilots.flies(ship))return;") < events.index("if(!CampaignBodies.permits(l,ship,target))"), "the AI's virtual rounds pass the launch gate, spend no campaign ammunition")
check("CampaignAiPilots.legalShip(l, sid, oid)" in gasense and "CampaignAiPilots.legalPlayer(l, sid, pl)" in gasense and "CampaignAiPilots.legalShip(l, sid, oid)" in helisense, "campaign target rule in GaSense / HeliSense")
check("!CampaignIntel.exempt(d,p)" in pilots.split("public static boolean legalShip")[1] and "CampaignIntel.playerShip(p)==0" in pilots.split("public static boolean legalPlayer")[1], "only non-exempt players and their own vehicles")
check("CampaignAiPilots.hasTarget(u.shipId)" in front, "the no-target timer counts the AI's own target")
check("@Mod.EventBusSubscriber" in pilots and "ServerStoppedEvent" in pilots, "flown set cleared on server stop")

# ---- the mission ----
check("if(s.wave==NukeMission.AT_WAVE){s.phase=CampaignSite.SIDE;nukeStart(l,d,s);" in front, "wave 4 held: the nuke mission instead of the bombing zones")
check("if(s.sideKind==CampaignSite.RALLY)spawnSide(l,d,s);" in front and "CampaignMlrs.spawn(l,d,s,host(d,s),group(s))" in front, "other waves: the bombing-zone side mission or the MLRS battery (MLRS-1, user 10-26)")
check("if(s.nukeState!=NukeMission.NONE){nukeSide(l,d,s);" in front, "side() hands the nuke mission to nukeSide")
check("u.blueprint=NukeMission.BLUEPRINT;u.hp*=NukeMission.HP_SCALE;aim(d,u,s,anyHolder(l,d,s),\"REINFORCE\")" in front, "the bomber: jh17-nuke, tougher, committed to the site")
check("pay(d,s,NukeMission.POOL,\"nuke\")" in front and "UUID.nameUUIDFromBytes((tag+\":\"" in front, "the reward pool has its own reward ids (not the wave's)")
check("long repair=s.nukeState==NukeMission.FAILED?NukeMission.repair(s.fast):CampaignSiege.repairTicks(s);" in front, "a nuke loss rebuilds later")
strike = rd(J / "munitions/TaovNukeStrike.java")
ai_branch = strike.split("if (aiNode) {")[1].split("return;")[0]
check("CampaignFront.nukeHit(sl, at)" in ai_branch and "CampaignNuke.strike" not in ai_branch, "the AI node nuke fails the contest, never CampaignNuke's permanent ruin")
check("CampaignNuke.strike(sl, event, at, owner," in strike, "a player's nuke still strikes the campaign")
check("CampaignFront.nukeBomber(d,u)?NukeMission.KILL_MULT:1" in rd(C / "CampaignRewards.java"), "the bomber's killer gets x3")
check("s.nukeState=NukeMission.NONE;s.nukeUnit=null;" in front.split("private static void startWave")[1].split("}")[0], "a new wave clears the mission")
view = rd(C / "CampaignSiegeView.java")
check("NUKE=103" in view and "if(u.id.equals(s.nukeUnit))code=NUKE;" in view and 'a.put("nk",nk);' in view, "snapshot: the bomber's own inbound code and the nk block")
for key in ('"s"', '"won"', '"t"', '"up"', '"d"', '"agl"', '"eta"', '"impact"'):
    check("nk.put" in view and key in view.split('if(s.nukeState!=NukeMission.NONE)')[1].split('a.put("nk"')[0], "nk carries " + key)
check('VERSION="11"' in rd(C / "CampaignNetwork.java"), "campaign channel 11 (10 + PL-016 siege snapshot)")

# ---- client ----
hud_events = rd(CL / "CampaignThreatHudEvents.java")
check(hud_events.index('"campaign_contest"') < hud_events.index('"campaign_nuke"') < hud_events.index('"campaign_kill"'), "overlay campaign_nuke between the contest HUD and the kill notice")
check("NukeIntercept.clear();" in rd(CL / "CampaignThreatHudLogout.java"), "logout clears the nuke HUD and the siren")
check("NukeInterceptHud.late(" in rd(CL / "NukeInterceptHudLate.java"), "drawn over full-screen views too")
fh = rd(CL / "CampaignFrontHud.java")
check("NukeIntercept.onSite(was,s,hud);" in fh and "NukeIntercept.follow(s);" in fh and "!NukeIntercept.showing())y=waveBar" in fh, "the front HUD feeds it and yields the top centre")
check("ph==2&&wph!=2&&nuked" in fh and fh.index("ph==2&&wph!=2&&nuked") < fh.index("ContestHud.lost();"), "a nuke loss plays its own failure, not the generic lost cut-in")
ni = rd(CL / "NukeIntercept.java")
check("static final double HALF_TICK = 10;" in ni and "left > HALF_TICK ? (int) Math.ceil(left) : 1000 + (int) Math.ceil(left * 2)" in ni, "fall clock: each second, every half second in the last 10 s")
check("NUKE_FALL_TICK : ModSounds.NUKE_FALL_TOCK" in ni, "tick / tock alternate")
sir = rd(CL / "NukeSirenSound.java")
check("Attenuation.LINEAR" in sir and len(re.findall(r"\{\d+, \d+, [.\d]+, [.\d]+\}", sir)) == 5, "five positional siren towers")
check(all(250 <= int(m) <= 350 for m in re.findall(r"\{\d+, (\d+), [.\d]+, [.\d]+\}", sir)), "towers 250-350 m from the node")
for f in ("NukeIntercept.java", "NukeSirenSound.java", "NukeSirenTower.java", "NukeInterceptHudLate.java", "NukeInterceptHud.java", "NukeInterceptCut.java"):
    p = CL / f
    check(p.exists(), f + " exists")
    if p.exists():
        body = rd(p)
        check(not re.search(r"\n\s+(private |public |protected )?(static )?(final )?(class|record|enum|interface) ", body), f + ": no nested types (top-level only)")

# ---- sounds ----
sounds = json.loads(rd(RES / "sounds.json"))
ms = rd(J / "init/ModSounds.java")
for n, stream in (("nuke_siren_start", True), ("nuke_siren_loop", True), ("nuke_siren_end", True), ("nuke_fall_tick", False), ("nuke_fall_tock", False)):
    e = sounds.get(n)
    check(e is not None and e["sounds"][0]["stream"] == stream and (RES / "sounds" / (n + ".ogg")).exists(), n + ": sounds.json + ogg")
    check('"' + n + '"' in ms, n + " registered")
check('registerFixed("nuke_siren_loop", 1500f)' in ms, "siren events have a fixed 1500-block range")
# the client hears a positional sound only out to sounds.json's attenuation_distance (default 16): the towers stand 270-335 m out
far = max(int(m) for m in re.findall(r"\{\d+, (\d+), [.\d]+, [.\d]+\}", rd(CL / "NukeSirenSound.java")))
for n in ("nuke_siren_start", "nuke_siren_loop", "nuke_siren_end"):
    e = sounds.get(n, {"sounds": [{}]})["sounds"][0]
    check(e.get("attenuation_distance", 16) >= 2 * far, f"{n}: audible out to at least twice the farthest tower ({far} m) (user 10-25: no siren heard)")
check("SoundSource.AMBIENT" in rd(CL / "NukeSirenSound.java"), "siren on the ambient volume, not weather")
ffprobe = shutil.which("ffprobe")
if ffprobe:
    def dur(n):
        r = subprocess.run([ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(RES / "sounds" / (n + ".ogg"))], capture_output=True, text=True)
        return float(r.stdout.strip() or 0)
    check(abs(dur("nuke_siren_start") - 13.85) < .05 and abs(dur("nuke_siren_loop") - 35.9) < .05 and dur("nuke_siren_end") > 20, "siren cut at 13.85 s / 49.75 s")
    check(dur("nuke_fall_tick") < .3 and dur("nuke_fall_tock") < .3, "clock ticks are short")
attr = rd(RES / "sounds/ATTRIBUTION.txt")
check("Civil-defense-siren-waver" in attr and "Public domain" in attr and "nuke_fall_tick" in attr, "attribution: siren source and the synthesized ticks")
for lang in ("zh_cn", "en_us"):
    lj = json.loads(rd(RES / "lang" / (lang + ".json")))
    check("subtitles.radaraddon.nuke_siren" in lj and "subtitles.radaraddon.nuke_fall_clock" in lj, lang + " subtitles")

print(("PASS" if FAIL == 0 else "FAIL") + f" campaign_nuke_mission {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
