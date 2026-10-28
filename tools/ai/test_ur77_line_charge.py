"""UR77-1 (user 2026-10-26): the UR-77 line charge bay in game. UR77-3 (10-28): tilted ships, rope dropping off a ship.
UR77-4 (10-28): launch / flight animation reset (bay to launch elevation, rail run, speed profile), launch sounds and trail.

Checks
1. Source contracts: rack kind 78 is unique (not 0-48, DsWeaponSlot 50-52, FCR-W1 fleet 60-77 when present), fire-control
   lists see the bay and fire it without a lock, the blast is display-only (no WeaponSpectacle / WariumBlastFx), blocks
   go through WeaponDestructionService, only loaded chunks are read, VS through VsPhysics, own channel (main channel
   count unchanged), top-level classes, imported model (608 tris, no negative scale), resources.
2. javac run of the production state machine (LineChargeRun / Line / Geometry / Budget / LineChargeLineNbt with a stub
   CompoundTag) against a fake world: corridor geometry (8 wide, 25-200 m, 40 -> 15 damage), target dedupe, truncation
   at walls (charged part still fires), unknown chunks wait then cut, shared per-tick budget, save/load mid-blast
   without replay, ghost / naval mine clearing, ship hit once and own ship skipped.
--old reads the integrate base (5aea2d02) and must fail.
Run: python tools/ai/test_ur77_line_charge.py [--old]
"""
from pathlib import Path
import json
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
RES = "src/main/resources/"
OLD = "--old" in sys.argv
BASE = "5aea2d02"
PASS = FAIL = 0


def rd(rel):
    if OLD:
        r = subprocess.run(["git", "show", BASE + ":" + rel], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
        return r.stdout if r.returncode == 0 else ""
    p = ROOT / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


LC = SRC + "linecharge/"
scan = rd(SRC + "LaserPodRackScan.java")
kinds = {m.group(1): int(m.group(2)) for m in re.finditer(r"public static final byte (KIND_\w+) = (\d+);", scan)}
check(kinds.get("KIND_LINE_CHARGE") == 78, "rack kind KIND_LINE_CHARGE = 78")
vals = [v for k, v in kinds.items()]
check(len(vals) == len(set(vals)), "LaserPodRackScan literal kind codes are unique")
check(78 > 48 and not 50 <= 78 <= 52 and not 60 <= 78 <= 77, "78 is outside 0-48, DsWeaponSlot 50-52 and FCR-W1 60-77")
ds = rd(SRC + "deadlystrike/DsWeaponSlot.java")
check("= 78;" not in ds, "DsWeaponSlot does not use 78")
fleet_kinds = rd(SRC + "fleet/FleetRackKinds.java")
if fleet_kinds:  # FCR-W1 merged: its table must not take 78
    used = {int(x) for x in re.findall(r"\(byte\)\s*(\d+)", fleet_kinds)} | {int(x) for x in re.findall(r"=\s*(\d+)\s*;", fleet_kinds)}
    check(78 not in used, "FCR-W1 FleetRackKinds does not use 78")
check("if (b instanceof com.yourname.radaraddon.linecharge.LineChargeLauncherBlock) {" in scan
      and "LineChargePart.BACK) return null;" in scan and "return new Slot(p, loaded, loaded ? 1 : 0, KIND_LINE_CHARGE);" in scan,
      "classify lists the bay once (root cell), loaded from block state")
check("return com.yourname.radaraddon.linecharge.LineChargeLauncherBlock.fire(sl, rackPos, null);" in scan, "LaserPodRackScan.fire fires the bay")
check('case KIND_LINE_CHARGE -> "UR-77 排雷索";' in scan and 'case KIND_LINE_CHARGE -> "block.radaraddon.ur77_launcher";' in scan, "weapon list name")
for rel, cond in (("network/FcrWeaponActionPacket.java", "!isOrdinance && !isLineCharge)"),
                  ("network/AirborneRackFirePacket.java", "!isDumb && !isLineCharge && !gpsCoordOk)"),
                  ("client/screen/TrackingRadarScreen.java", "if (LaserPodRackScan.isLineChargeKind(k)) return true;"),
                  ("EoOptics.java", "if (LaserPodRackScan.isLineChargeKind(kind)) return true;")):
    check(cond in rd(SRC + rel), rel + ": fires without a lock")
load = rd(SRC + "munition/MunitionLoad.java")
check("if (LaserPodRackScan.isLineChargeKind(kind)) {" in load, "MunitionLoad.hud: a loaded bay is fire-ready (no arming timer)")
check("com.yourname.radaraddon.linecharge.LineChargeRegistry.register(bus);" in rd(SRC + "RadarAddonMod.java"), "registered on the mod bus")

pkg = {}
for name in ("LineChargeGeometry", "LineChargeLine", "LineChargeBudget", "LineChargeTarget", "LineChargeWorld", "LineChargeRun",
             "LineChargeLineNbt", "LineChargeSavedData", "LineChargeServer", "LineChargeLevelWorld", "LineChargeNetwork",
             "LineChargeSyncPacket", "LineChargeBlastPacket", "LineChargeLauncherBlock", "LineChargeLauncherBlockEntity",
             "LineChargePart", "LineChargeRegistry", "LineChargeLauncherItem", "LineChargeAmmoItem"):
    pkg[name] = rd(LC + name + ".java")
for name in ("Ur77Model", "Ur77Node", "LineChargeLauncherRenderer", "LineChargeClientLines", "LineChargeClientLine", "LineChargeFx",
             "LineChargeFxEvent", "LineChargeClientHooks", "LineChargeClient", "LineChargeItemRenderer", "LineChargeItemExtension",
             "LineChargeLaunchFx", "LineChargeRocketSound"):
    pkg["client/" + name] = rd(LC + "client/" + name + ".java")
check(all(pkg.values()), "all line-charge classes present")
everything = "\n".join(pkg.values())


def code(text):
    """Source without comments: contracts are about calls, not about docs naming what is avoided."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


calls = code(everything)
check("WeaponSpectacle" not in calls and "WariumBlastFx" not in calls, "blast display never goes through WeaponSpectacle / WariumBlastFx (they deal damage)")
adapter = pkg["LineChargeLevelWorld"]
check("WeaponDestructionService.damageCell(level,pos,dose,false)" in adapter and "setBlock" not in adapter, "trench through the destruction service, no direct setBlock")
check("getChunkNow" in adapter and "level.getBlockState(" not in adapter and "getChunk(" not in adapter, "adapter reads loaded chunks only")
check("BreadMineBoom.forceDetonate" in adapter and "GhostMinePulse.syncAround" in adapter and "data.remove(m.id)" in adapter
      and "m.hurt(level.damageSources().explosion(null,null),1)" in adapter, "bread / ghost / naval mines in the corridor are set off or cleared")
check("AiCombatMass.onBurst(level,x,y,z,LineChargeGeometry.SHIP_POWER,null,ship.id)" in adapter and "TaovHeBlast.punchShip(level,ship.id,dir,TaovHeBlast.AGM1_IMPULSE)" in adapter,
      "VS ship: one AI burst + one HE impulse at power 8")
server = pkg["LineChargeServer"]
check("VsPhysics.pointToWorld(ship,exit,false)" in server and "VsPhysics.directionToWorld(ship,axis,false)" in server and "VSGameUtils" not in everything,
      "ship launchers: socket and launch axis through VsPhysics, stored as world coordinates")
# UR77-3 (user 10-28): tilted ships launch along the bay's own axis; the rope drops off a ship that moved away.
check("new Vec3(facing.getStepX(),up,facing.getStepZ())" in server and "double climb=axis.y/plan;" in server
      and "LineChargeGeometry.range(climb," in server and "line.climb=climb;line.range=range;" in server,
      "fire: launch axis = bay forward + NOMINAL_CLIMB up, tilted with the ship; climb and ballistic range stored")
check("static void tether(" in server and "VsPhysics.shipById(level,line.launchShip)" in server and "getChunkNow(back.getX()>>4,back.getZ()>>4)" in server
      and "LineChargeRun.detach(line,world.ground(line.ox,line.oz,line.oy,line.launchShip))" in server and "line.launchShip!=0&&!line.detached" in server,
      "ship-launched rope follows its bay's position and drops off once the bay moved away (loaded chunks only)")
check(everything.count("isLiveMinecraftLevel(") >= 2, "FakeLevel guard (isLiveMinecraftLevel) before any world logic")
net = pkg["LineChargeNetwork"]
check('new ResourceLocation("radaraddon","line_charge")' in net and 'VERSION="3"' in net, "own network channel line_charge v3 (UR77-3: sync carries the launch climb)")
check("b.writeFloat(m.climb)" in pkg["LineChargeSyncPacket"] and "climb=b.readFloat()" in pkg["LineChargeSyncPacket"], "sync packet carries the climb")
main_now = rd(SRC + "network/RadarAddonNetwork.java")
main_base = subprocess.run(["git", "show", BASE + ":" + SRC + "network/RadarAddonNetwork.java"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8").stdout
check(main_now.count("registerMessage") == main_base.count("registerMessage") and "linecharge" not in main_now.lower(),
      "main channel unchanged (no new main-channel packets)")
# Top-level types only (project rule for event / tick / render / packet data).
for name, text in pkg.items():
    body = re.sub(r'"(?:\\.|[^"\\])*"', '""', text)
    nested = re.findall(r"\n[ \t]+(?:public|private |protected )?(?:static )?(?:final )?(?:class|record|enum|interface) \w+", body)
    check(not nested, name + ": no nested types " + str(nested))
check("transient" in pkg["LineChargeLine"] and "PROBES_PER_POINT=1,MAX_POINTS=208" in pkg["LineChargeGeometry"], "one control point per metre, <=208 per line (fits the unsigned-byte count)")
check("readUnsignedByte()" in pkg["LineChargeSyncPacket"] and "readUnsignedByte()" in pkg["LineChargeBlastPacket"] and 208 <= 255, "point count read unsigned in both packets")
# UR77-2 (user 10-26): launcher mined -> rope goes; corridor trench per column on both sides; VS ships; rope look.
sync = pkg["LineChargeSyncPacket"]
check("b.writeLong(m.fadeTick)" in sync and "fade=b.readLong()" in sync, "sync packet carries the fade tick")
nbt = pkg["LineChargeLineNbt"]
check('putLong("launcher",l.launcher)' in nbt and 'putLong("fade",l.fadeTick)' in nbt and 'n.contains("launcher")' in nbt, "record saves its launcher and fade tick (old saves load without them)")
block = pkg["LineChargeLauncherBlock"]
check("public void onRemove(" in block and "LineChargeServer.launcherRemoved(sl,pos)" in block and "!s.is(next.getBlock())" in block
      and "super.onRemove(" in block, "breaking the launcher's root cell orphans its ropes")
check("line.launcher=back.asLong()" in server and "LineChargeRun.orphan(line,now)" in server, "fire records the launcher; removal orphans matching lines")
col = code(adapter)
check("COLUMN_DROP=6" in adapter and "g-COLUMN_DROP" in col and "for(int y=g-1;y>=g-3" not in col,
      "each corridor column finds its own surface (6 below the rope's ground), not the rope's ground for all")
check("ships(line,x,z,ropeY)" in col and "VS2ReflectionHelper.worldPosToShipyard(ship" in col and "id==line.launchShip" in col
      and "WeaponDestructionService.damageCell(level,cell," in col and "SHIP_READS=6" in adapter, "VS ship cells in the corridor take the trench doses (not the launch ship)")
check("WorldShipRayClip.clipShip(level,id," in col and "id==skipShip" in col, "rope rests on VS decks it crosses (launch ship skipped)")
check("COLUMN_COST=18" in pkg["LineChargeRun"], "column budget covers surface search 8 + obstacles 2 + ground 2 + ship cells 6")
cl = code(pkg["client/LineChargeClientLines"])
check("segment(" not in cl and "HANG" not in cl and "ring(" in cl and "quads(" in cl, "rope is one seamless tube (shared rings), no hanging straight line")
ccl = code(pkg["client/LineChargeClientLine"])
check("airY(" in ccl and "rocketY(" in cl and "flightSlope(" in cl and "LineChargeGeometry.flight(at,len,ropeY(len)-oy,climb)" in ccl,
      "rocket flies the display flight at the line's own climb, paid-out rope sinks from it")
check("double start=ropeY(0);" in ccl, "rope's first metre runs from its first point (on the ground once dropped off a ship)")
check("entityTranslucent(ROPE)" in cl and "l.alpha(now)" in cl, "fading rope drawn translucent")
check(not re.search(r"->|new [A-Z]\w*\([^)]*\)\s*\{", re.sub(r"LineChargeClientLine::new", "", cl)), "LineChargeClientLines: no lambdas / anonymous classes")
check("TERRAIN_PER_TICK=128,BLOCKS_PER_TICK=256" in pkg["LineChargeBudget"], "global budget 128 terrain probes / 256 block candidates per tick")
fx = pkg["client/LineChargeFx"]
check("MAX_FIREBALLS=360,MAX_FRAGS=540,MAX_RINGS=24" in fx and "JDAM_EXPLODE_NEAR" in fx and "JDAM_EXPLODE_FAR" in fx, "client FX global budget and one near + one far sound")
check("MultiBufferSource.immediate(new BufferBuilder(" in pkg["client/LineChargeClientLines"] and "frustum.isVisible(box)" in pkg["client/LineChargeClientLines"],
      "rope drawn with own buffer, culled per 16 m piece")
check(not re.search(r"\b(?:p|pose|poseStack)\.scale\(\s*-", calls), "no negative PoseStack scale in the renderers")

# Model and resources.
model_text = rd(RES + "assets/radaraddon/ur77/ur77.json")
try:
    model = json.loads(model_text)
except ValueError:
    model = {"nodes": []}
nodes = model["nodes"]
check(len(nodes) == 10 and sum(len(n["q"]) for n in nodes) == 608, "imported 10 nodes / 608 triangles")
neg = [n["name"] for n in nodes if min(n["s"]) < 0 or any(min(k[1:]) < 0 for k in n.get("raise", {}).get("s", []) + n.get("flash", {}).get("s", []))]
check(not neg, "no negative scale in rest pose or tracks " + str(neg))
chassis = [n for n in nodes if n["name"] == "chassis"]
if chassis:
    q = chassis[0]["q"]
    xs = [v for qq in q for v in qq[0::8]]; ys = [v for qq in q for v in qq[1::8]]; zs = [v for qq in q for v in qq[2::8]]
    check(min(xs) >= -.5 and max(xs) <= .5 and min(ys) >= 0 and max(ys) <= 1 and min(zs) >= -1 and max(zs) <= 1, "chassis inside 1 x 1 x 2, front -Z")
raise_end = [n["raise"]["r"][-1][0] for n in nodes if "r" in n.get("raise", {})]
check(raise_end and all(abs(t - 2.2) < 1e-3 for t in raise_end), "raise_launcher ends at 2.2 s")

# UR77-4 (user 10-28 "重置一下发射动画和飞行动画 它现在没发射音效"): the bay stops at the launch elevation, the rocket runs up
# its rails from ignition and leaves them with its tail on the rope exit, so the flight carries on from the bay's pose.
import math
rk = [n for n in nodes if n["name"] == "rocket"]
m_exit = re.search(r"EXIT_Y=([0-9.]+);", pkg["LineChargeServer"])
m_climb = re.search(r"APEX_SHARE=([0-9.]+)", pkg["LineChargeGeometry"])
if rk and m_exit and m_climb and "NOMINAL_CLIMB=4*APEX_SHARE" in pkg["LineChargeGeometry"]:
    rr, rt = rk[0]["raise"]["r"], rk[0]["raise"]["t"]
    want = math.atan(4 * float(m_climb.group(1)))
    def pitch(k): return 2 * math.atan2(k[1], k[4])
    i = next(i for i in range(1, len(rr)) if pitch(rr[i]) >= want)
    f = (want - pitch(rr[i - 1])) / (pitch(rr[i]) - pitch(rr[i - 1]))
    py = rt[i - 1][2] + (rt[i][2] - rt[i - 1][2]) * f; pz = rt[i - 1][3] + (rt[i][3] - rt[i - 1][3]) * f
    axis_y = py + pz * math.tan(want)   # rails' axis over the footprint centre
    check(abs(float(m_exit.group(1)) - axis_y) < .01, "rope exit on the raised rails' axis (%.3f vs %.3f): the tail leaves the rails there" % (float(m_exit.group(1)), axis_y))
    tail_z = max(v for qq in rk[0]["q"] for v in qq[2::8])
    check(abs(tail_z - .75) < 1e-6, "rocket tail 0.75 behind its origin (hose tied there)")
else:
    check(False, "rocket node / EXIT_Y / NOMINAL_CLIMB found")
um, un, ul, ur, uf = (pkg["client/Ur77Model"], pkg["client/Ur77Node"], pkg["client/LineChargeClientLines"],
                      pkg["client/LineChargeLauncherRenderer"], pkg["client/LineChargeLaunchFx"])
check("2*Math.atan2(q[0],q[3])>=want" in um and "return launchRaise*u*(2-u);" in um and "raise(seconds)" in um and "Math.min(seconds,RAISE_SECONDS)" not in um,
      "bay raises only to the launch elevation, easing to a stop (art track goes on to 40 deg)")
check("if(this==slider&&slide!=0)p.translate(0,0,-slide);" in un and "LineChargeGeometry.IGNITE_TICKS" in um and "slide*Math.min(1,f*f)" in um,
      "rocket runs up its rails from ignition to release, accelerating")
check("IGNITE_TICKS=50,RELEASE_TICKS=52" in pkg["LineChargeGeometry"], "motor lit 2.5 s (exhaust flash keys), off the rails 2.6 s")
check("pose.translate(0,0,-Ur77Model.tail());" in ul and "l.rocketY(head)+.15" not in ul, "flying rocket drawn with its tail on the hose's end")
check("LineChargeLaunchFx.tick(LINES.values());" in ul and "LineChargeLaunchFx.clear();" in ul, "launch FX ticked with the lines, cleared on leave / unload")
check("MianbaosModernwarfareModSounds.ROCKET_LAUNCHER.get()" in uf and "new LineChargeRocketSound(l,motor,rear)" in uf
      and "since<=LineChargeGeometry.IGNITE_TICKS+LATE" in uf, "launch sound at ignition (late joiners hear nothing), motor roar follows the rocket")
check("extends AbstractTickableSoundInstance" in pkg["client/LineChargeRocketSound"] and "LineChargeClientLines.live(line)" in pkg["client/LineChargeRocketSound"]
      and "stop();" in pkg["client/LineChargeRocketSound"], "motor sound: top-level tickable, stops when its line is gone")
check("MAX_SMOKE=480" in uf and "smoke+n>=MAX_SMOKE" in uf and "ROCKETMISSILETRAIL_3" in uf and "NEWSMOKE_2" in uf,
      "flight: tail flame + smoke trail (S-25 particles) under one global budget")
check("level.addParticle(" in uf and "sendParticles" not in uf and "ServerLevel" not in uf, "launch FX are client-side display only")
for rel in ("assets/radaraddon/blockstates/ur77_launcher.json", "assets/radaraddon/models/item/ur77_launcher.json",
            "assets/radaraddon/models/item/ur77_line_charge.json", "assets/radaraddon/textures/ur77/palette.png",
            "assets/radaraddon/textures/ur77/rope.png", "data/radaraddon/loot_tables/blocks/ur77_launcher.json",
            "data/radaraddon/recipes/ur77_launcher.json", "data/radaraddon/recipes/ur77_line_charge.json"):
    check((ROOT / RES / rel).exists() if not OLD else bool(rd(RES + rel)), "resource " + rel)
for lang in ("zh_cn", "en_us"):
    try:
        data = json.loads(rd(RES + "assets/radaraddon/lang/" + lang + ".json") or "{}")
    except ValueError:
        data = {}
    check("block.radaraddon.ur77_launcher" in data and "item.radaraddon.ur77_line_charge" in data, lang + " names")

# 2. javac harness over the production state machine.
NBT_STUB = r'''
package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
  private final Map<String,Object> m=new HashMap<>();
  public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;}
  public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){Object o=m.get(k);return o instanceof Long l?l:0L;}
  public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){Object o=m.get(k);return o instanceof Double d?d:0;}
  public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){Object o=m.get(k);return o instanceof Boolean b&&b;}
  public void putString(String k,String v){m.put(k,v);} public String getString(String k){Object o=m.get(k);return o instanceof String s?s:"";}
  public void putUUID(String k,UUID v){m.put(k,new long[]{v.getMostSignificantBits(),v.getLeastSignificantBits(),-7});}
  public boolean hasUUID(String k){return m.get(k) instanceof long[] a&&a.length==3&&a[2]==-7;}
  public UUID getUUID(String k){long[] a=(long[])m.get(k);return new UUID(a[0],a[1]);}
  public void putLongArray(String k,long[] v){m.put(k,v.clone());} public long[] getLongArray(String k){Object o=m.get(k);return o instanceof long[] a&&!hasUUID(k)?a.clone():new long[0];}
  public boolean contains(String k){return m.containsKey(k);} public void remove(String k){m.remove(k);}
  public CompoundTag copy(){CompoundTag c=new CompoundTag();for(var e:m.entrySet())c.m.put(e.getKey(),e.getValue() instanceof long[] a?a.clone():e.getValue());return c;}
}
'''

HARNESS = r'''
import com.yourname.radaraddon.linecharge.*;
import java.util.*;
public class Ur77Harness {
  static int pass,fail;
  static void check(boolean c,String m){if(c)pass++;else{fail++;System.out.println("FAIL "+m);}}
  /** Flat ground at 64 with optional walls (a ranges) and unknown chunks. */
  static class World implements LineChargeWorld {
    double wallFrom=-1,wallTo=-1,wallHeight=0;double unknownFrom=Double.MAX_VALUE;long unknownUntil=Long.MAX_VALUE;long now;
    List<LineChargeTarget> ents=new ArrayList<>(),ships=new ArrayList<>(),ghosts=new ArrayList<>();
    Map<UUID,Integer> damaged=new HashMap<>();Map<UUID,Double> amount=new HashMap<>();Map<Long,Integer> punched=new HashMap<>();
    Set<Long> ghostCleared=new HashSet<>();Set<UUID> navalCleared=new HashSet<>();Map<Long,Integer> columns=new HashMap<>();
    Set<Long> skips=new HashSet<>();
    int blasts,groundCalls,groundThisTick,maxGroundPerTick,readsThisTick,maxReadsPerTick;long lastTick=-1;
    double ox,oz,dx,dz;
    void tick(long t){if(t!=lastTick){lastTick=t;groundThisTick=0;readsThisTick=0;}now=t;}
    public double ground(double x,double z,double nearY){
      groundCalls++;groundThisTick++;maxGroundPerTick=Math.max(maxGroundPerTick,groundThisTick);
      double a=(x-ox)*dx+(z-oz)*dz;
      if(a>=unknownFrom&&now<unknownUntil)return Double.NaN;
      if(a>=wallFrom&&a<=wallTo)return 64+wallHeight;
      return 64;
    }
    public double ground(double x,double z,double nearY,long skip){skips.add(skip);return ground(x,z,nearY);}
    public List<LineChargeTarget> targets(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
      List<LineChargeTarget> out=new ArrayList<>();
      for(LineChargeTarget t:ents)if(t.x>=minX&&t.x<=maxX&&t.z>=minZ&&t.z<=maxZ&&t.y>=minY&&t.y<=maxY)out.add(t);
      return out;
    }
    public void damage(LineChargeLine l,LineChargeTarget t,double a){damaged.merge(t.uuid,1,Integer::sum);amount.put(t.uuid,a);}
    public void clearNavalMine(LineChargeLine l,LineChargeTarget m){navalCleared.add(m.uuid);}
    public List<LineChargeTarget> ships(double a,double b,double c,double d,double e,double f){return ships;}
    public void punchShip(LineChargeLine l,LineChargeTarget s,double x,double y,double z){punched.merge(s.id,1,Integer::sum);}
    public List<LineChargeTarget> ghostMines(double a,double b,double c,double d){return ghosts;}
    public void clearGhostMine(LineChargeLine l,LineChargeTarget m){ghostCleared.add(m.id);}
    public int column(LineChargeLine l,int x,int z,double ropeY,double groundY){
      double a=(x+.5-ox)*dx+(z+.5-oz)*dz;
      if(a>=unknownFrom&&now<unknownUntil)return -1;
      columns.merge(((long)x<<32)^(z&0xffffffffL),1,Integer::sum);readsThisTick+=5;maxReadsPerTick=Math.max(maxReadsPerTick,readsThisTick);return 5;
    }
    public void announceBlast(LineChargeLine l){blasts++;}
  }
  static World world(double ox,double oz,double dx,double dz){World w=new World();w.ox=ox;w.oz=oz;double n=Math.hypot(dx,dz);w.dx=dx/n;w.dz=dz/n;return w;}
  static LineChargeLine fire(World w,long now){return LineChargeLine.create(new UUID(now,7),"minecraft:overworld",now,w.ox,64.9,w.oz,w.dx,w.dz,64);}
  static LineChargeTarget ent(World w,int n,double a,double lat,double half){
    double x=w.ox+w.dx*a-w.dz*lat,z=w.oz+w.dz*a+w.dx*lat;return new LineChargeTarget(LineChargeTarget.LIVING,new UUID(99,n),n,x,64,z,half,null);
  }
  static long run(LineChargeLine l,World w,LineChargeBudget b,long from,long to){
    long t=from;for(;t<to;t++){w.tick(t);b.begin(t);if(LineChargeRun.step(l,w,b,t))return -t;if(l.state==LineChargeLine.DONE)return t;}return t;
  }
  public static void main(String[] args){
    // Geometry and damage.
    check(LineChargeGeometry.damage(0)==40&&LineChargeGeometry.damage(4)==15&&LineChargeGeometry.damage(2)==27.5&&LineChargeGeometry.damage(4.01)==0,"40 at the rope, 15 at 4 blocks, 0 beyond");
    check(LineChargeGeometry.HALF_WIDTH*2==8&&LineChargeGeometry.CHARGE_START==25&&LineChargeGeometry.RANGE==200,"corridor 8 wide, 25-200 m");
    check(Math.abs(LineChargeGeometry.laid(260)-200)<1e-9&&LineChargeGeometry.laid(52)==0,"rocket out at 2.6 s, rope end at 200 m at 13 s");
    // UR77-4 flight speed: off the rails at ~15 m/s, ~27 m/s top within a second, slowing to ~11 m/s as the hose drags.
    double v0=(LineChargeGeometry.laid(53)-LineChargeGeometry.laid(52))*20,vTop=0,vEnd=(LineChargeGeometry.laid(260)-LineChargeGeometry.laid(259))*20,prev=0;
    boolean mono=true;double inv=0;
    for(int t=52;t<=260;t++){double s=LineChargeGeometry.laid(t);if(s<prev-1e-12)mono=false;if(t>52)vTop=Math.max(vTop,(s-prev)*20);prev=s;
        inv=Math.max(inv,Math.abs(LineChargeGeometry.paidOut(s)-t));}
    check(v0>12&&v0<19&&vTop>24&&vTop<31&&vEnd>8&&vEnd<14,String.format("launch %.1f m/s, top %.1f, landing %.1f",v0,vTop,vEnd));
    check(mono&&inv<1e-6,"laid rises steadily; paidOut is its inverse (rope falls from where the rocket was): "+inv);
    check(LineChargeGeometry.paidOut(0)==52&&LineChargeGeometry.paidOut(200)==260&&LineChargeGeometry.paidOut(300)==260,"paidOut ends at release and arrival");

    // Full flat run, diagonal direction.
    World w=world(1000.3,-500.7,1,1);
    LineChargeLine l=fire(w,1000);LineChargeBudget b=new LineChargeBudget();
    w.ents.add(ent(w,1,24,0,0));      // in the uncharged lead
    w.ents.add(ent(w,2,25.5,0,.3));   // charged start
    w.ents.add(ent(w,3,100,3.9,0));   // edge
    w.ents.add(ent(w,4,100,4.2,0));   // outside the corridor
    w.ents.add(ent(w,5,100,4.2,.3));  // box edge reaches inside
    w.ents.add(ent(w,6,41,0,0));      // on a bucket boundary (two boxes see it)
    w.ents.add(ent(w,6,41,0,0));      // and reported twice
    w.ents.add(ent(w,7,199.8,0,0));   // far end
    w.ents.add(ent(w,8,210,0,0));     // beyond 200
    w.ents.add(new LineChargeTarget(LineChargeTarget.NAVAL_MINE,new UUID(98,1),1,w.ox+w.dx*150,64,w.oz+w.dz*150,.5,null));
    w.ghosts.add(new LineChargeTarget(LineChargeTarget.GHOST_MINE,null,11,w.ox+w.dx*60,64,w.oz+w.dz*60,.25,null));
    w.ghosts.add(new LineChargeTarget(LineChargeTarget.GHOST_MINE,null,12,w.ox+w.dx*10,64,w.oz+w.dz*10,.25,null));
    w.ghosts.add(new LineChargeTarget(LineChargeTarget.GHOST_MINE,null,13,w.ox+w.dx*60-w.dz*6,64,w.oz+w.dz*60+w.dx*6,.25,null));
    double sx=w.ox+w.dx*120-w.dz*6,sz=w.oz+w.dz*120+w.dx*6;
    w.ships.add(new LineChargeTarget(LineChargeTarget.SHIP,null,41,sx,66,sz,0,sx-2.5,63,sz-2.5,sx+2.5,70,sz+2.5,null)); // hull edge ~2.5 m from the rope
    w.ships.add(new LineChargeTarget(LineChargeTarget.SHIP,null,42,sx+w.dz*20,66,sz-w.dx*20,0,sx+w.dz*20-2,63,sz-w.dx*20-2,sx+w.dz*20+2,70,sz-w.dx*20+2,null));
    l.launchShip=43;
    w.ships.add(new LineChargeTarget(LineChargeTarget.SHIP,null,43,sx,66,sz,0,sx-3,63,sz-3,sx+3,70,sz+3,null));
    long ready=-1,blast=-1,t=1000;
    for(;t<1000+2000;t++){w.tick(t);b.begin(t);int s0=l.state;LineChargeRun.step(l,w,b,t);
      if(s0==LineChargeLine.DEPLOYING&&l.state==LineChargeLine.READY)ready=t;
      if(s0==LineChargeLine.READY&&l.state==LineChargeLine.DETONATING)blast=t;
      if(l.state==LineChargeLine.DONE)break;}
    check(l.state==LineChargeLine.DONE&&!l.truncated()&&l.end==200,"flat run ends DONE, 200 m, uncut");
    check(l.points<=LineChargeGeometry.MAX_POINTS&&l.points>=200,"one control point per metre: "+l.points+" <= 208");
    boolean flat=true;for(int i=0;i<l.points;i++)if(i>0&&l.py[i]!=64)flat=false;
    check(flat,"flat ground: every stored rope height is the ground (no window top floating the rope)");
    check(w.skips.size()==1&&w.skips.contains(43L),"terrain probes skip the launch ship ("+w.skips+")");
    check(ready==1000+LineChargeGeometry.ARRIVE_TICKS&&blast==1000+LineChargeGeometry.DETONATE_TICKS,"ready at 13 s ("+ready+"), blast at 18 s ("+blast+")");
    check(w.blasts==1,"one display event");
    check(!w.damaged.containsKey(new UUID(99,1)),"0-25 m lead does not detonate");
    check(w.damaged.getOrDefault(new UUID(99,2),0)==1&&Math.abs(w.amount.get(new UUID(99,2))-40)<1e-9,"25.5 m hit once at 40");
    check(w.damaged.getOrDefault(new UUID(99,3),0)==1&&Math.abs(w.amount.get(new UUID(99,3))-(40-25*3.9/4))<1e-9,"3.9 blocks out: linear falloff");
    check(!w.damaged.containsKey(new UUID(99,4)),"4.2 blocks out: outside the 8-wide corridor");
    check(w.damaged.getOrDefault(new UUID(99,5),0)==1,"a box whose edge reaches the corridor is hit");
    check(w.damaged.getOrDefault(new UUID(99,6),0)==1,"same target in two buckets / reported twice: hit once");
    check(w.damaged.getOrDefault(new UUID(99,7),0)==1&&!w.damaged.containsKey(new UUID(99,8)),"199.8 m hit, 210 m not");
    check(w.navalCleared.contains(new UUID(98,1))&&!w.damaged.containsKey(new UUID(98,1)),"naval mine in the corridor cleared (not damaged as a target)");
    check(w.ghostCleared.equals(Set.of(11L)),"ghost mines: only the one inside the charged corridor cleared "+w.ghostCleared);
    check(w.punched.getOrDefault(41L,0)==1&&!w.punched.containsKey(42L)&&!w.punched.containsKey(43L),"ship near the rope hit once, far ship and own launch ship not "+w.punched);
    // Every corridor column exactly once, and the column set is the 8-wide 25-200 m strip.
    boolean once=w.columns.values().stream().allMatch(v->v==1);
    check(once,"each corridor column settled once");
    int n=w.columns.size();
    check(n>=175*8-40&&n<=175*9+40,"corridor columns "+n+" ~ 175 m x 8-9 blocks");
    check(w.maxReadsPerTick<=LineChargeBudget.BLOCKS_PER_TICK&&w.maxGroundPerTick<=LineChargeBudget.TERRAIN_PER_TICK,"per-tick budget held (reads "+w.maxReadsPerTick+", probes "+w.maxGroundPerTick+")");

    // Wall of 3 at 120 m: cut there, the charged part still fires; a 2-high wall is draped over.
    World w3=world(0,0,0,-1);w3.wallFrom=120;w3.wallTo=121;w3.wallHeight=3;
    w3.ents.add(ent(w3,1,100,0,0));w3.ents.add(ent(w3,2,150,0,0));
    LineChargeLine l3=fire(w3,0);LineChargeBudget b3=new LineChargeBudget();run(l3,w3,b3,0,3000);
    check(l3.cut==LineChargeLine.CUT_OBSTACLE&&l3.end<120&&l3.end>118,"3-high wall cuts the rope before it ("+l3.end+")");
    check(w3.blasts==1&&w3.damaged.containsKey(new UUID(99,1))&&!w3.damaged.containsKey(new UUID(99,2)),"cut rope: charged part fires, nothing past the wall");
    World w2=world(0,0,1,0);w2.wallFrom=120;w2.wallTo=121;w2.wallHeight=2;
    LineChargeLine l2=fire(w2,0);run(l2,w2,new LineChargeBudget(),0,3000);
    check(!l2.truncated()&&l2.end==200,"2-high wall / wire: rope drapes over");
    World w20=world(0,0,1,0);w20.wallFrom=20;w20.wallTo=21;w20.wallHeight=5;
    LineChargeLine l20=fire(w20,0);run(l20,w20,new LineChargeBudget(),0,3000);
    check(l20.state==LineChargeLine.ABORTED&&w20.blasts==0,"cut inside the 25 m lead: nothing to fire (aborted)");

    // Unknown chunk past 150 m: waits, then continues once loaded; never loaded -> cut where verified.
    World wu=world(0,0,1,0);wu.unknownFrom=150;wu.unknownUntil=400;
    LineChargeLine lu=fire(wu,0);run(lu,wu,new LineChargeBudget(),0,3000);
    check(!lu.truncated()&&lu.end==200&&lu.state==LineChargeLine.DONE,"unknown chunk loaded later: full 200 m");
    World wn=world(0,0,1,0);wn.unknownFrom=150;
    LineChargeLine ln=fire(wn,0);run(ln,wn,new LineChargeBudget(),0,6000);
    check(ln.cut==LineChargeLine.CUT_UNKNOWN&&ln.end<150&&ln.end>148,"never loaded: cut at the last verified metre ("+ln.end+"), no flat-ground guess");

    // A stretch that unloads after the blast: the trench waits once, then skips the whole stretch (no hour-long stall).
    World ws=world(0,0,1,0);
    LineChargeLine lsk=fire(ws,0);LineChargeBudget bs=new LineChargeBudget();
    long ts=0;for(;ts<4000;ts++){ws.tick(ts);bs.begin(ts);LineChargeRun.step(lsk,ws,bs,ts);if(lsk.state==LineChargeLine.SETTLING)break;}
    ws.unknownFrom=100;long settleStart=ts;
    for(;ts<settleStart+5000;ts++){ws.tick(ts);bs.begin(ts);LineChargeRun.step(lsk,ws,bs,ts);if(lsk.state==LineChargeLine.DONE)break;}
    check(lsk.state==LineChargeLine.DONE&&ts-settleStart<LineChargeGeometry.UNKNOWN_WAIT_TICKS+60&&lsk.skippedColumns>700,
        "unloaded trench stretch: one wait, then skipped ("+(ts-settleStart)+" ticks, "+lsk.skippedColumns+" columns)");

    // Shared budget: 3 lines fired the same tick queue their probes.
    World wb=world(0,0,1,0);LineChargeBudget bb=new LineChargeBudget();
    LineChargeLine[] ls={fire(wb,0),fire(wb,0),fire(wb,0)};
    for(long tt=0;tt<5;tt++){wb.tick(tt);bb.begin(tt);for(LineChargeLine x:ls)LineChargeRun.step(x,wb,bb,tt);}
    check(wb.maxGroundPerTick==128&&wb.groundCalls==3*199,"3 lines share 128 probes per tick, the rest waits ("+wb.groundCalls+", max "+wb.maxGroundPerTick+")");

    // Save mid-blast, load, resume: nobody is hit twice, no column twice.
    World wa=world(0,0,0,1);
    for(int i=0;i<40;i++)wa.ents.add(ent(wa,i,26+i*4.3,(i%9)-4,0));
    LineChargeLine la=fire(wa,0);LineChargeBudget ba=new LineChargeBudget();
    long tt=0;for(;tt<5000;tt++){wa.tick(tt);ba.begin(tt);LineChargeRun.step(la,wa,ba,tt);if(la.state==LineChargeLine.DETONATING&&la.bucketCursor>=4)break;}
    int before=wa.damaged.size();
    net.minecraft.nbt.CompoundTag tag=LineChargeLineNbt.save(la).copy();
    LineChargeLine back=LineChargeLineNbt.load(tag);
    check(back!=null&&back.bucketCursor==la.bucketCursor&&back.hitEntities.equals(la.hitEntities)&&back.points==la.points&&back.end==la.end,"save keeps cursor, dedupe set and points");
    // A restarted server: entities are back where they were, the cursor resumes.
    for(tt=tt+1;tt<8000;tt++){wa.tick(tt);ba.begin(tt);LineChargeRun.step(back,wa,ba,tt);if(back.state==LineChargeLine.SETTLING&&back.columnCursor>600||back.state==LineChargeLine.DONE)break;}
    check(back.state==LineChargeLine.SETTLING,"second save really is mid-settlement (cursor "+back.columnCursor+")");
    net.minecraft.nbt.CompoundTag tag2=LineChargeLineNbt.save(back).copy();
    LineChargeLine back2=LineChargeLineNbt.load(tag2);
    // Replay the same tick after reload (crash before the next save would at most repeat from the cursor, not from zero).
    for(;tt<12000;tt++){wa.tick(tt);ba.begin(tt);if(LineChargeRun.step(back2,wa,ba,tt))break;if(back2.state==LineChargeLine.DONE)break;}
    check(before>0&&wa.damaged.values().stream().allMatch(v->v==1)&&wa.damaged.size()>=30,"save/load mid-blast: "+wa.damaged.size()+" targets, each hit once");
    check(wa.columns.values().stream().allMatch(v->v==1)&&back2.state==LineChargeLine.DONE&&wa.blasts==1,"save/load mid-settlement: columns once, one display event");
    check(LineChargeLineNbt.load(new net.minecraft.nbt.CompoundTag())==null,"unknown record dropped, not replayed");
    // DONE records fade out after the linger, then go.
    long d0=back2.doneTick;
    check(!LineChargeRun.step(back2,wa,ba,d0+10)&&back2.fadeTick==0,"finished record kept during the linger");
    check(!LineChargeRun.step(back2,wa,ba,d0+LineChargeGeometry.LINGER_TICKS+1)&&back2.fadeTick==d0+LineChargeGeometry.LINGER_TICKS+1,"linger over: fade starts");
    check(!LineChargeRun.step(back2,wa,ba,back2.fadeTick+LineChargeGeometry.FADE_TICKS)&&LineChargeRun.step(back2,wa,ba,back2.fadeTick+LineChargeGeometry.FADE_TICKS+1),"dropped after the fade");
    check(LineChargeGeometry.LINGER_TICKS==1200&&LineChargeGeometry.FADE_TICKS==100,"laid lead lingers 60 s, fades over 5 s");

    // Launcher mined (UR77-2): a laid, unfired rope is disarmed and fades; a running blast finishes; a spent rope fades now.
    World wo=world(0,0,1,0);wo.ents.add(ent(wo,1,100,0,0));
    LineChargeLine lo=fire(wo,0);lo.launcher=12345L;LineChargeBudget bo=new LineChargeBudget();
    long to=0;for(;to<400;to++){wo.tick(to);bo.begin(to);LineChargeRun.step(lo,wo,bo,to);if(lo.state==LineChargeLine.READY)break;}
    LineChargeRun.orphan(lo,to);
    check(lo.state==LineChargeLine.ABORTED&&lo.fadeTick==to,"orphaned ready rope: disarmed, fading");
    long gone=-1;for(long q=to+1;q<to+400;q++){wo.tick(q);bo.begin(q);if(LineChargeRun.step(lo,wo,bo,q)){gone=q;break;}}
    check(wo.blasts==0&&wo.damaged.isEmpty()&&gone==to+LineChargeGeometry.FADE_TICKS+1,"orphaned rope never fires and is dropped after the fade ("+gone+")");
    LineChargeLine lf=fire(wo,0);
    LineChargeRun.orphan(lf,5);
    check(lf.state==LineChargeLine.ABORTED&&lf.fadeTick==5,"orphaned in flight: disarmed");
    World wd=world(0,0,1,0);LineChargeLine ld=fire(wd,0);LineChargeBudget bd=new LineChargeBudget();
    long td=0;for(;td<1000;td++){wd.tick(td);bd.begin(td);LineChargeRun.step(ld,wd,bd,td);if(ld.state==LineChargeLine.DETONATING)break;}
    LineChargeRun.orphan(ld,td);
    check(ld.state==LineChargeLine.DETONATING&&ld.fadeTick==0,"orphaned mid-blast: the blast finishes");
    run(ld,wd,bd,td+1,6000);
    check(ld.state==LineChargeLine.DONE,"that blast settles");
    LineChargeRun.orphan(ld,ld.doneTick+5);
    check(ld.state==LineChargeLine.DONE&&ld.fadeTick==ld.doneTick+5,"orphaned spent rope fades now, not after the linger");
    LineChargeLine lr=LineChargeLineNbt.load(LineChargeLineNbt.save(ld).copy());
    check(lr!=null&&lr.launcher==ld.launcher&&lr.fadeTick==ld.fadeTick,"save keeps launcher and fade tick");
    net.minecraft.nbt.CompoundTag old=LineChargeLineNbt.save(ld).copy();old.remove("launcher");old.remove("fade");
    LineChargeLine lold=LineChargeLineNbt.load(old);
    check(lold!=null&&lold.launcher==Long.MIN_VALUE&&lold.fadeTick==0,"a record from before UR77-2 loads with no launcher, not fading");

    // Display flight (client): leaves at the line's climb, comes down onto the landing point, all rope down before the blast.
    double c0=LineChargeGeometry.NOMINAL_CLIMB,dy0=-.9,top=0,topA=0;
    for(double a=0;a<=200;a+=.25){double h=LineChargeGeometry.flight(a,200,dy0,c0);if(h>top){top=h;topA=a;}}
    check(Math.abs(c0-.56)<1e-12&&Math.abs(top-28)<.6&&Math.abs(topA-100)<2,"level 200 m flight: apex ~28 m at mid-way (UR77-2 shape kept): "+top+" at "+topA);
    check(LineChargeGeometry.flight(0,200,dy0,c0)==0&&Math.abs(LineChargeGeometry.flight(200,200,dy0,c0)-dy0)<1e-9,"flight starts at the exit and lands on the landing point");
    check(Math.abs(LineChargeGeometry.flightSlope(0,200,dy0,c0)-c0)<1e-12&&LineChargeGeometry.flightSlope(200,200,dy0,c0)<-.5,"leaves at the launch climb (~29 deg), lands steep");
    double late=0;for(double a=0;a<=200;a+=.5){double h=LineChargeGeometry.flight(a,200,dy0,c0)-dy0*a/200;late=Math.max(late,LineChargeGeometry.paidOut(a)+20*Math.sqrt(2*Math.max(0,h)/LineChargeGeometry.ROPE_G));}
    check(late<LineChargeGeometry.DETONATE_TICKS-40,"every bit of rope is down "+(int)late+" ticks after firing, well before the blast at "+LineChargeGeometry.DETONATE_TICKS);
    double steep=Math.tan(Math.toRadians(45));
    check(LineChargeGeometry.flight(30,60,-3,steep)>LineChargeGeometry.flight(30,60,-3,c0),"a steeper launch flies a higher arc");

    // UR77-3: launch angle follows the bay's tilt (user 10-28). Ballistic range, capped by the 200 m hose.
    double e0=Math.atan(c0);
    check(LineChargeGeometry.range(c0,.9)==200&&LineChargeGeometry.range(c0,0)==200,"level bay on the ground: 200 m, as before");
    double nose15=LineChargeGeometry.range(Math.tan(e0-Math.toRadians(15)),2);
    check(nose15>100&&nose15<140,"ship nose 15 deg down: the rocket lands short ("+nose15+" m)");
    check(LineChargeGeometry.range(Math.tan(e0+Math.toRadians(15)),2)==200,"nose 15 deg up: still 200 m (the hose)");
    check(LineChargeGeometry.range(Math.tan(Math.toRadians(70)),0)<160,"bay tipped back to 70 deg: short, steep shot ("+LineChargeGeometry.range(Math.tan(Math.toRadians(70)),0)+")");
    check(LineChargeGeometry.range(0,1)<LineChargeGeometry.CHARGE_START,"level rocket from 1 m: lands inside the 25 m lead");
    check(LineChargeGeometry.range(Math.tan(e0-Math.toRadians(15)),50)==200&&LineChargeGeometry.range(Math.tan(e0-Math.toRadians(15)),30)>nose15,"nose down from high up: the height carries it further (200 m from 50 m)");
    World wr=world(0,0,1,0);LineChargeLine lrg=fire(wr,0);lrg.range=nose15;lrg.climb=Math.tan(e0-Math.toRadians(15));
    wr.ents.add(ent(wr,1,90,0,0));wr.ents.add(ent(wr,2,nose15+20,0,0));
    run(lrg,wr,new LineChargeBudget(),0,4000);
    check(lrg.state==LineChargeLine.DONE&&!lrg.truncated()&&Math.abs(lrg.end-nose15)<1e-9&&Math.abs(lrg.pa[lrg.points-1]-nose15)<1e-9,"short range: rope laid to it, uncut ("+lrg.end+")");
    check(wr.damaged.containsKey(new UUID(99,1))&&!wr.damaged.containsKey(new UUID(99,2)),"short range: corridor ends there");
    World wsr=world(0,0,1,0);LineChargeLine lsr=fire(wsr,0);lsr.range=LineChargeGeometry.range(0,1);
    run(lsr,wsr,new LineChargeBudget(),0,4000);
    check(lsr.state==LineChargeLine.ABORTED&&wsr.blasts==0,"range inside the lead: nothing fires");

    // UR77-3: rope dropped off a ship that moved away (user 10-28 "绳索…悬停在空中…当vs实体走开后").
    World wt=world(0,0,1,0);LineChargeLine lt=LineChargeLine.create(new UUID(3,3),"minecraft:overworld",0,0,70.9,0,1,0,70);lt.launchShip=9;
    run(lt,wt,new LineChargeBudget(),0,300);
    check(lt.py[0]==70.9&&!lt.detached,"rope starts on the bay's exit (deck, 70.9) while attached");
    check(!LineChargeRun.detach(lt,Double.NaN)&&!lt.detached&&lt.py[0]==70.9,"ground under it unknown: stays, tried again later");
    check(LineChargeRun.detach(lt,64)&&lt.detached&&lt.py[0]==64&&lt.pg[0]==64&&lt.dirty,"dropped off: first point on the ground (64), snapshot due");
    LineChargeLine ltb=LineChargeLineNbt.load(LineChargeLineNbt.save(lt).copy());
    check(ltb!=null&&ltb.detached&&ltb.py[0]==64&&ltb.climb==lt.climb&&ltb.range==lt.range,"save keeps detached, climb and range");
    net.minecraft.nbt.CompoundTag pre3=LineChargeLineNbt.save(lt).copy();pre3.remove("climb");pre3.remove("range");pre3.remove("detached");
    LineChargeLine l3old=LineChargeLineNbt.load(pre3);
    check(l3old!=null&&l3old.climb==LineChargeGeometry.NOMINAL_CLIMB&&l3old.range==LineChargeGeometry.RANGE&&!l3old.detached,"a record from before UR77-3 loads level, 200 m, attached");
    System.out.println("harness pass="+pass+" fail="+fail);
    System.exit(fail==0?0:1);
  }
}
'''


def harness():
    if OLD:
        check(False, "javac harness (line-charge classes absent at base)")
        return
    javac = shutil.which("javac")
    if not javac:
        check(False, "javac available")
        return
    tmp = Path(tempfile.mkdtemp(prefix="ur77_"))
    try:
        (tmp / "net/minecraft/nbt").mkdir(parents=True)
        (tmp / "net/minecraft/nbt/CompoundTag.java").write_text(NBT_STUB, encoding="utf-8")
        (tmp / "Ur77Harness.java").write_text(HARNESS, encoding="utf-8")
        srcs = [str(ROOT / LC / (n + ".java")) for n in ("LineChargeGeometry", "LineChargeLine", "LineChargeBudget", "LineChargeTarget",
                                                          "LineChargeWorld", "LineChargeRun", "LineChargeLineNbt")]
        out = tmp / "out"
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(tmp / "net/minecraft/nbt/CompoundTag.java"), str(tmp / "Ur77Harness.java")] + srcs,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            check(False, "javac harness compiles")
            return
        r = subprocess.run(["java", "-cp", str(out), "Ur77Harness"], capture_output=True, text=True)
        print(r.stdout.strip())
        if r.stderr.strip():
            print(r.stderr.strip()[-2000:])
        check(r.returncode == 0, "javac harness passes")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


harness()
print(f"test_ur77_line_charge: pass={PASS} fail={FAIL}" + (" (--old)" if OLD else ""))
sys.exit(1 if FAIL else 0)
