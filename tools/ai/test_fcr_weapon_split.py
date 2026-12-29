"""FCR-W1: fleet-catalog rounds get their own rack kinds (60..77) and the heavy ship-to-air (SM-6) its own FCR panel.

Two parts:
1. javac stub probe on real production sources: FleetRackKinds, FleetCellState, HeavySamReadout, MunitionLoadHud,
   DsWeaponSlot, AcmKinds, FleetCellWire (stub FriendlyByteBuf), and the rack-kind predicates / zhName extracted
   verbatim from LaserPodRackScan and the round table / legacyRackKind() extracted from FleetRound. It proves every
   new code fires / locks / is chosen by the AI exactly like the old kind it shared (P(k) == P(base(k))), while
   name, range and minimum safe range are its own. Also exercise the three IR rails' actual pylon tags,
   classification, speed and range methods with only unrelated Minecraft / ballistic types stubbed.
2. Source contracts for the wiring that needs Minecraft to run (FCR fire handler, airborne fire, list / pylon
   packets, protocol, screens).

Run:  python tools/ai/test_fcr_weapon_split.py            (working tree)
      python tools/ai/test_fcr_weapon_split.py --old      (baseline 5aea2d02: must FAIL)
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PKG = "src/main/java/com/yourname/radaraddon/"
OLD_REV = "5aea2d02"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


class Tree:
    """Reads production sources from the working tree or from a git revision."""

    def __init__(self, rev=None):
        self.rev = rev

    def read(self, rel):
        if self.rev is None:
            p = ROOT / PKG / rel
            return p.read_text(encoding="utf-8") if p.exists() else None
        r = subprocess.run(["git", "-C", str(ROOT), "show", f"{self.rev}:{PKG}{rel}"],
                           capture_output=True)
        return r.stdout.decode("utf-8") if r.returncode == 0 else None


def method(src, signature):
    """Body of the first method whose declaration starts with `signature`, braces matched."""
    i = src.find(signature)
    if i < 0:
        return None
    j = src.index("{", i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    return None


PREDICATES = ["isAirMineKind", "isJdamKind", "isGlideKind", "isBombKind", "isCruiseKind", "isAgmKind",
              "isOpticalMitlKind", "isOpticalSeekerKind", "isArmKind", "isRocketKind", "isDumbBombKind",
              "isDualModeBombKind", "isAtgmDualKind", "isDecoyKind", "isPgWeaponKind", "isLaserSeekerKind",
              "isRadarSeekerKind", "isOrdinanceKind"]


def build_scan_stub(scan):
    consts = "\n".join("    " + m.group(0) for m in re.finditer(r"public static final byte KIND_\w+ = [^;]+;", scan))
    bodies = []
    # Optical and PG predicates share this int helper. Historical --old revisions lack it.
    lmur = method(scan, "public static boolean isLmurKind(int kind)")
    if lmur is not None:
        bodies.append("    " + lmur)
    for n in PREDICATES:
        b = method(scan, f"public static boolean {n}(byte kind)")
        if b is None:
            return None
        bodies.append("    " + b)
    zh = method(scan, "public static String zhName(byte kind, int count)")
    if zh is None:
        return None
    return ("package com.yourname.radaraddon;\nimport com.yourname.radaraddon.bread.cannon.RocketpodOps;\n"
            "public final class LaserPodRackScan {\n" + consts + "\n" + "\n".join(bodies) + "\n    " + zh + "\n}\n")


def build_round_probe(rounds):
    """FleetRound constants (name, id, numbers) + its category methods and legacyRackKind(), as a plain enum."""
    head = rounds.split("public final String id;")[0]
    consts = re.findall(r"\n\s*([A-Z0-9_]+)\(\"([a-z0-9_]+)\",([^)]*)\)", head)
    if not consts:
        return None, []
    names = [c[0] for c in consts]
    legacy = re.search(r"public byte legacyRackKind\(\) \{ return ([^;]+); \}", rounds)
    if not legacy:
        return None, consts
    cats = []
    for n in ("sam", "airToAir", "antiRadiation"):
        m = re.search(r"public boolean " + n + r"\(\)\{return ([^;]+);\}", rounds)
        if not m:
            return None, consts
        cats.append(f"    public boolean {n}(){{return {m.group(1)};}}")
    body = ",\n".join(f'    {n}("{i}")' for n, i, _ in consts)
    src = ("package com.yourname.radaraddon.fleet;\npublic enum FleetRoundProbe {\n" + body + ";\n"
           "    public final String id;\n    FleetRoundProbe(String id){this.id=id;}\n" + "\n".join(cats) +
           f"\n    public byte legacyRackKind() {{ return {legacy.group(1)}; }}\n}}\n")
    return src, consts


STUBS = {
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public class BlockPos { public static final BlockPos ZERO = new BlockPos(); public BlockPos immutable(){return this;} }
""",
    "net/minecraft/network/FriendlyByteBuf.java": """package net.minecraft.network;
public class FriendlyByteBuf {
  private final java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(256);
  public FriendlyByteBuf writeByte(int v){b.put((byte)v);return this;}
  public FriendlyByteBuf writeShort(int v){b.putShort((short)v);return this;}
  public byte readByte(){return b.get();}
  public short readUnsignedByte(){return (short)(b.get()&0xFF);}
  public int readUnsignedShort(){return b.getShort()&0xFFFF;}
  public void flip(){b.flip();} public int size(){return b.position();} public int left(){return b.remaining();}
}
""",
    "net/minecraft/world/entity/Entity.java": "package net.minecraft.world.entity; public class Entity {}",
    "com/yourname/radaraddon/guidance/aam/AamKind.java": """package com.yourname.radaraddon.guidance.aam;
public class AamKind {
  public static boolean isVlsSamName(String n){throw new AssertionError("unexpected VLS lookup");}
  public static boolean isVlsClusterName(String n){throw new AssertionError("unexpected VLS lookup");}
}""",
    "com/yourname/radaraddon/ordnance/OrdinanceBallisticFlight.java": """package com.yourname.radaraddon.ordnance;
public class OrdinanceBallisticFlight { public static final double SAM_SPEED = 1; }""",
    "com/yourname/radaraddon/bread/cannon/RocketpodOps.java": None,  # extracted from production below
}

PROBE = r'''
package com.yourname.radaraddon.fleet;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.munition.MunitionLoadHud;
import com.yourname.radaraddon.deadlystrike.DsWeaponSlot;
import com.yourname.radaraddon.deadlystrike.DsWeaponChannel;
import com.yourname.radaraddon.ai.acm.AcmKinds;
import com.yourname.radaraddon.network.FleetCellWire;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import java.util.*;
public class FcrSplitProbe {
 static int fails, oks;
 // INSERT_FCR
 record Pylon(byte kind) {
  // INSERT_PYLON
 }
 static void check(String n, boolean ok){ if(!ok){fails++;System.out.println("FAIL "+n);} else oks++; }
 interface P { boolean t(byte k); }
 public static void main(String[] a){
  byte[] rails = {13,16,88};
  float[] range = {1600,2200,2400}, speed = {124,132,140};
  for(int i=0; i<rails.length; i++){
   byte k = rails[i];
   Pylon p = new Pylon(k);
   DsWeaponSlot slot = new DsWeaponSlot(DsWeaponChannel.RACK,BlockPos.ZERO,k,true,1);
   check("IR own kind "+k, FleetRackKinds.base(k)==k && FleetRackKinds.isCloseIr(k) && !FleetRackKinds.isFleet(k));
   check("IR classification "+k, p.irAam() && p.aamFamily() && !p.radarAam() && slot.closeAam()
         && slot.airToAir() && !slot.farAam() && AcmKinds.ofRack(k)==AcmKinds.IR);
   check("FCR range "+k, weaponMaxRange(k)==range[i]);
   check("FCR speed "+k, missileCruiseSpeedMps(k)==speed[i]);
  }
  check("Type 3 HUD", Pylon.hudTag((byte)88).equals("AAM-C3")
        && LaserPodRackScan.zhName((byte)88,1).equals("近距离格斗导弹三型"));
  check("IR imports retain their legacy host", FleetRackKinds.base(80)==13
        && FleetRackKinds.base(81)==16 && FleetRackKinds.base(82)==16 && !FleetRackKinds.isCloseIr(83));
  check("non-IR racks", !FleetRackKinds.isCloseIr(21) && !FleetRackKinds.isCloseIr(85)
        && !FleetRackKinds.isCloseIr(86) && !FleetRackKinds.isCloseIr(87) && !FleetRackKinds.isCloseIr(89));
  Map<String,P> preds = new LinkedHashMap<>();
  preds.put("isAirMineKind", LaserPodRackScan::isAirMineKind); preds.put("isJdamKind", LaserPodRackScan::isJdamKind);
  preds.put("isGlideKind", LaserPodRackScan::isGlideKind); preds.put("isBombKind", LaserPodRackScan::isBombKind);
  preds.put("isCruiseKind", LaserPodRackScan::isCruiseKind); preds.put("isAgmKind", LaserPodRackScan::isAgmKind);
  preds.put("isOpticalMitlKind", LaserPodRackScan::isOpticalMitlKind); preds.put("isOpticalSeekerKind", LaserPodRackScan::isOpticalSeekerKind);
  preds.put("isArmKind", LaserPodRackScan::isArmKind); preds.put("isRocketKind", LaserPodRackScan::isRocketKind);
  preds.put("isDumbBombKind", LaserPodRackScan::isDumbBombKind); preds.put("isDualModeBombKind", LaserPodRackScan::isDualModeBombKind);
  preds.put("isAtgmDualKind", LaserPodRackScan::isAtgmDualKind); preds.put("isDecoyKind", LaserPodRackScan::isDecoyKind);
  preds.put("isPgWeaponKind", LaserPodRackScan::isPgWeaponKind); preds.put("isLaserSeekerKind", LaserPodRackScan::isLaserSeekerKind);
  preds.put("isRadarSeekerKind", LaserPodRackScan::isRadarSeekerKind); preds.put("isOrdinanceKind", LaserPodRackScan::isOrdinanceKind);

  // 1. codes: appended, unique, clear of existing kinds (0..48 rack kinds, DsWeaponSlot 50..52)
  Set<Integer> seen = new HashSet<>();
  for (int k = FleetRackKinds.FIRST; k <= FleetRackKinds.LAST; k++) {
   check("code "+k+" is fleet", FleetRackKinds.isFleet(k));
   check("code "+k+" fits a signed byte", k > 48 && k < 128);
   check("code "+k+" clear of DsWeaponSlot torpedo/mine/smoke", k != DsWeaponSlot.KIND_TORPEDO && k != DsWeaponSlot.KIND_MINE_RAIL && k != DsWeaponSlot.KIND_SMOKE);
   String id = FleetRackKinds.roundId(k);
   check("code "+k+" has a round", id != null && seen.add(FleetRackKinds.ofRound(id) & 0xFF) && FleetRackKinds.ofRound(id) == (byte) k);
  }
  for (int k = 0; k <= 59; k++) check("old kind "+k+" untouched by base()", FleetRackKinds.base(k) == k && !FleetRackKinds.isFleet(k));
  check("base(byte) on -1 (no rack) stays -1", FleetRackKinds.base((byte) -1) == (byte) -1);

  // 2. every FleetRound: own kind's base == the pre-split kind; rounds without a code keep it
  int split = 0;
  for (FleetRoundProbe r : FleetRoundProbe.values()) {
   byte own = FleetRackKinds.ofRound(r.id);
   if (own == 0) {
    if (r.name().equals("SEA_SPARROW")) check("Sea Sparrow dedicated interceptor kind", r.legacyRackKind()==79);
    else if (r.id.equals("air_medium_antiship")) check("airborne antiship legacy family", r.legacyRackKind()==5);
    else check(r+" keeps a legacy-only kind (33/1/46/47/48)", Set.of(1,33,46,47,48).contains((int) r.legacyRackKind()));
    continue;
   }
   split++;
   check(r+": base(own kind) == legacy kind "+r.legacyRackKind(), FleetRackKinds.base(own) == r.legacyRackKind());
  }
  check("18 rounds split", split == 18);
  check("SM-6 is the heavy naval SAM and no longer kind 5 / 12", FleetRackKinds.isHeavyNavalSam(FleetRackKinds.SM6)
    && FleetRackKinds.SM6 != 5 && FleetRackKinds.SM6 != 12 && FleetRackKinds.ofRound("sm6_standard") == FleetRackKinds.SM6);
  check("S-400 / PAC split from bread VLS AA 12", FleetRackKinds.S400_40N6 != 12 && FleetRackKinds.base(FleetRackKinds.S400_40N6) == 12
    && FleetRackKinds.base(FleetRackKinds.PAC3_MSE) == 12);
  check("only SM-6 gets the heavy panel", !FleetRackKinds.isHeavyNavalSam(FleetRackKinds.ESSM) && !FleetRackKinds.isHeavyNavalSam(FleetRackKinds.S400_40N6) && !FleetRackKinds.isHeavyNavalSam(12));

  // 3. behaviour parity: every rack-kind predicate answers the same for the new code as for the old one
  for (int k = FleetRackKinds.FIRST; k <= FleetRackKinds.LAST; k++) {
   byte nk = (byte) k, bk = FleetRackKinds.base(nk);
   for (var e : preds.entrySet()) check(e.getKey()+"("+k+") == "+e.getKey()+"(base "+bk+")", e.getValue().t(nk) == e.getValue().t(bk));
   // DS AI weapon choice
   DsWeaponSlot sNew = new DsWeaponSlot(DsWeaponChannel.RACK, BlockPos.ZERO, k, true, 1);
   DsWeaponSlot sOld = new DsWeaponSlot(DsWeaponChannel.RACK, BlockPos.ZERO, bk, true, 1);
   check("DS slot "+k+" same AI class as "+bk, sNew.airToAir()==sOld.airToAir() && sNew.closeAam()==sOld.closeAam() && sNew.farAam()==sOld.farAam()
     && sNew.surfaceStrike()==sOld.surfaceStrike() && sNew.samLike()==sOld.samLike() && sNew.agm()==sOld.agm() && sNew.arm()==sOld.arm()
     && sNew.pgm()==sOld.pgm() && sNew.littleBomb()==sOld.littleBomb() && sNew.airMine()==sOld.airMine() && !sNew.torpedo() && !sNew.mineRail() && !sNew.smoke());
   check("DS slot "+k+" keeps its own kind", sNew.rackKind == k);
   // fire-ready (loading state) parity over all hud bytes the server sends
   boolean same = true;
   for (int arm = 0; arm <= 100; arm += 25) for (int rdy = 0; rdy <= 2; rdy++) for (int fuel : new int[]{0, 50, 100, 255})
    for (boolean loaded : new boolean[]{true, false}) {
     MunitionLoadHud h = new MunitionLoadHud((byte) arm, (byte) rdy, (byte) 4, (byte) fuel, (byte) 100);
     same &= h.fireReady(nk, loaded) == h.fireReady(bk, loaded);
    }
   check("fireReady("+k+") == fireReady("+bk+")", same);
   // own name, own range
   String name = LaserPodRackScan.zhName(nk, 1);
   check("own name "+k+" ("+name+") differs from the shared bread name", name != null && !name.equals(LaserPodRackScan.zhName(bk, 1)) && name.equals(FleetRackKinds.zhName(k)));
   check("name key "+k, ("item.radaraddon."+FleetRackKinds.roundId(k)).equals(FleetRackKinds.nameKey(k)));
   check("range "+k+" positive, min < max", FleetRackKinds.maxRange(k) > 0 && FleetRackKinds.minRange(k) > 0 && FleetRackKinds.minRange(k) < FleetRackKinds.maxRange(k));
   check("tag "+k, FleetRackKinds.tag(k) != null && FleetRackKinds.tag(k).length() <= 8);
  }
  Set<String> names = new HashSet<>();
  for (int k = FleetRackKinds.FIRST; k <= FleetRackKinds.LAST; k++) names.add(FleetRackKinds.zhName(k));
  check("18 distinct names", names.size() == 18);
  // concrete fire rules that the FCR / airborne handlers read off the base kind
  check("SM-6 still a no-EO kind-5 radar round (pod filter)", FleetRackKinds.isFleetRadarKind(FleetRackKinds.SM6) && LaserPodRackScan.isCruiseKind(FleetRackKinds.SM6));
  check("ARM codes fire without lock (base 15)", LaserPodRackScan.isArmKind(FleetRackKinds.KH58) && LaserPodRackScan.isArmKind(FleetRackKinds.LD10) && LaserPodRackScan.isArmKind(FleetRackKinds.KH31P));
  check("fleet AAMs are radar seekers / far AAM", LaserPodRackScan.isRadarSeekerKind(FleetRackKinds.AIM54)
    && new DsWeaponSlot(DsWeaponChannel.RACK, BlockPos.ZERO, FleetRackKinds.R37M, true, 1).farAam()
    && AcmKinds.ofRack(FleetRackKinds.base(FleetRackKinds.AIM260)) == AcmKinds.ARH_FAR);
  check("land SAMs SAM-like for the AI", new DsWeaponSlot(DsWeaponChannel.RACK, BlockPos.ZERO, FleetRackKinds.PAC2, true, 1).samLike());
  check("fleet SAM busy (fuel byte 0) is not ready, like kind 12", !new MunitionLoadHud((byte)100,(byte)0,(byte)4,(byte)0,(byte)100).fireReady(FleetRackKinds.S400_48N6, true)
    && new MunitionLoadHud((byte)100,(byte)4,(byte)4,(byte)100,(byte)100).fireReady(FleetRackKinds.S400_48N6, true));

  // 4. cell picture
  FleetCellState c = new FleetCellState(8, 0b1011_0110, 2, 60, 3);
  check("cells 8, loaded 5", c.cells == 8 && c.loaded() == 5 && c.cellLoaded(1) && !c.cellLoaded(0));
  check("launching cell 3 at 60%", c.launching() && c.pendingCell == 2 && c.launchPct == 60 && c.inFlight == 3);
  FleetCellState clamp = new FleetCellState(40, -1, 99, 300, 999);
  check("clamped to 16 cells, bad pending dropped", clamp.cells == 16 && clamp.loaded() == 16 && clamp.pendingCell == -1 && clamp.launchPct == -1 && clamp.inFlight == 127);
  check("launchPct: 30-tick hatch, 12 left = 60%", FleetCellState.launchPct(30, 12) == 60 && FleetCellState.launchPct(30, 30) == 0
    && FleetCellState.launchPct(30, 0) == 100 && FleetCellState.launchPct(0, 0) == 100);
  check("NONE is absent", !FleetCellState.NONE.present() && !FleetCellState.NONE.launching());
  // wire round trip
  FriendlyByteBuf buf = new FriendlyByteBuf();
  FleetCellWire.write(buf, c); FleetCellWire.write(buf, FleetCellState.NONE); FleetCellWire.write(buf, null);
  int bytes = buf.size(); buf.flip();
  FleetCellState c2 = FleetCellWire.read(buf), n1 = FleetCellWire.read(buf), n2 = FleetCellWire.read(buf);
  check("wire round trip", c2.cells == 8 && c2.mask == c.mask && c2.pendingCell == 2 && c2.launchPct == 60 && c2.inFlight == 3 && !n1.present() && !n2.present() && buf.left() == 0);
  check("non-fleet rows cost one byte", bytes == 6 + 1 + 1);
  FriendlyByteBuf b16 = new FriendlyByteBuf(); FleetCellWire.write(b16, new FleetCellState(16, 0xFFFF, 15, 100, 1)); b16.flip();
  FleetCellState w16 = FleetCellWire.read(b16);
  check("16-cell mask survives unsigned short", w16.cells == 16 && w16.mask == 0xFFFF && w16.pendingCell == 15);

  // 5. heavy-SAM panel readout: envelope / ETA identical to the FCR fire handler's test
  int sm6 = FleetRackKinds.SM6;
  float max = FleetRackKinds.maxRange(sm6), min = FleetRackKinds.minRange(sm6);
  check("SM-6 range from FleetRound (9000)", max == 9000f && Math.abs(FleetRackKinds.speedBpt(sm6) - 8.0) < 1e-9);
  for (double r : new double[]{10, min * 0.99, min, 2000, max, max + 1, 20000}) {
   boolean preMiss = r > max || (min > 0 && r < min);   // FcrWeaponActionPacket before FCR-W1
   check("envelope("+r+") matches FCR preMiss", (FleetRackKinds.envelope(sm6, r) != 0) == preMiss);
   float oldEta = (float) Math.max(1.2, Math.min(480.0, r / Math.max(8f, (float) (8.0 * 20.0))));
   check("eta("+r+") matches FCR launch TOI", FleetRackKinds.etaSec(sm6, r) == oldEta);
  }
  HeavySamReadout in = HeavySamReadout.of(sm6, c, 3000, true);
  check("panel title is SM-6's own name", in.title.contains("重型舰空导弹") && in.title.contains("SAM-HV"));
  check("panel range line", in.range.contains("9.0km") && in.range.contains("150m"));
  check("panel cells: 5/8, cell 3 launching", in.cells.contains("5/8") && in.cells.contains("第3单元"));
  check("panel launch progress 60%", in.launch.contains("60%"));
  check("panel guidance", in.midcourse.contains("数据链") && in.terminal.contains("主动雷达") && in.terminal.contains("120"));
  check("panel illumination / lock / in-flight", in.illumination.contains("不需要") && in.illumination.contains("锁定 有") && in.illumination.contains("在飞 3"));
  check("panel intercept in envelope", in.envelope == 0 && in.intercept.contains("包线内") && in.etaSec == FleetRackKinds.etaSec(sm6, 3000) && in.intercept.contains("T≈19s"));
  check("panel beyond range", HeavySamReadout.of(sm6, c, 9500, true).envelope == 1 && HeavySamReadout.of(sm6, c, 9500, true).intercept.contains("超射程"));
  check("panel inside safe range", HeavySamReadout.of(sm6, c, 100, true).envelope == 2 && HeavySamReadout.of(sm6, c, 100, true).intercept.contains("安全距"));
  HeavySamReadout none = HeavySamReadout.of(sm6, new FleetCellState(8, 0, -1, -1, 0), Double.NaN, false);
  check("panel no target / empty launcher", none.envelope == -1 && none.intercept.contains("无目标") && none.launch.contains("无弹") && none.illumination.contains("锁定 无"));
  check("panel survives null state", HeavySamReadout.of(sm6, null, 0, false).cells.contains("--"));

  System.out.println("probe ok=" + oks + " fail=" + fails);
  if (fails != 0) System.exit(1);
 }
}
'''


def run_probe(tree, javac, java):
    files = {}
    need = {
        "fleet/FleetRackKinds.java": None, "fleet/FleetCellState.java": None, "fleet/HeavySamReadout.java": None,
        "combat/CombatRangeConfig.java": None,
        "munition/MunitionLoadHud.java": None, "deadlystrike/DsWeaponSlot.java": None,
        "deadlystrike/DsWeaponChannel.java": None, "ai/acm/AcmKinds.java": None, "network/FleetCellWire.java": None,
    }
    for rel in need:
        src = tree.read(rel)
        check(src is not None, f"production source present: {rel}")
        if src is not None:
            files["com/yourname/radaraddon/" + rel] = src
    scan = tree.read("LaserPodRackScan.java")
    stub = build_scan_stub(scan) if scan else None
    check(stub is not None, "LaserPodRackScan predicates / zhName extractable")
    rounds = tree.read("fleet/FleetRound.java")
    probe_enum, consts = build_round_probe(rounds) if rounds else (None, [])
    check(probe_enum is not None, "FleetRound legacyRackKind() / categories extractable")
    rp = tree.read("bread/cannon/RocketpodOps.java")
    rk = method(rp, "public static boolean isRocketKind(byte kind)") if rp else None
    check(rk is not None, "RocketpodOps.isRocketKind extractable")
    if FAIL:
        return False
    consts_rp = "\n".join("\t" + m.group(0) for m in re.finditer(r"public static final byte KIND_\w+ = [^;]+;", rp))
    files["com/yourname/radaraddon/bread/cannon/RocketpodOps.java"] = (
        "package com.yourname.radaraddon.bread.cannon;\npublic final class RocketpodOps {\n" + consts_rp + "\n\t" + rk + "\n}\n")
    files["com/yourname/radaraddon/LaserPodRackScan.java"] = stub
    files["com/yourname/radaraddon/fleet/FleetRoundProbe.java"] = probe_enum
    for rel, src in STUBS.items():
        if src is not None:
            files[rel] = src
    fcr = tree.read("network/FcrWeaponActionPacket.java") or ""
    snap = tree.read("network/AirbornePylonSnap.java") or ""
    firing = [method(fcr, "private static float " + name + "(byte kind)")
              for name in ("missileCruiseSpeedMps", "weaponMaxRange")]
    pylons = [method(snap, s) for s in ("public static String hudTag(byte kind)",
              "public boolean irAam()", "public boolean aamFamily()", "public boolean radarAam()")]
    check(all(firing + pylons), "IR firing and pylon methods extractable")
    if not all(firing + pylons):
        return False
    files["com/yourname/radaraddon/fleet/FcrSplitProbe.java"] = (
        PROBE.replace("// INSERT_FCR", "\n".join(firing)).replace("// INSERT_PYLON", "\n".join(pylons)))
    with tempfile.TemporaryDirectory(prefix="fcr-split-") as d:
        srcs = []
        for rel, src in files.items():
            p = Path(d) / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding="utf-8")
            srcs.append(str(p))
        out = Path(d) / "out"
        # On Windows a localized JDK can emit non-UTF-8 diagnostics even when Python runs in UTF-8 mode.
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *srcs],
                           capture_output=True, text=True, errors="replace")
        check(r.returncode == 0, "javac stub probe compiles")
        if r.returncode != 0:
            print("\n".join(l for l in (r.stdout + r.stderr).splitlines() if "JAVA_TOOL_OPTIONS" not in l)[:3000])
            return False
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.fleet.FcrSplitProbe"],
                           capture_output=True, text=True, errors="replace")
        lines = [l for l in r.stdout.splitlines()]
        for l in lines:
            if l.startswith("FAIL"):
                print(l)
        print(lines[-1] if lines else r.stderr[-2000:])
        check(r.returncode == 0, "javac stub probe passes")
    # FleetRound numbers vs the FleetRackKinds table (range / speed), parsed from both sources
    kinds = tree.read("fleet/FleetRackKinds.java")
    ids = re.findall(r'"([a-z0-9_]+)"', kinds.split("private static final String[] ROUND = {")[1].split("};")[0])
    rng = [float(x) for x in re.findall(r"[\d.]+", kinds.split("private static final float[] RANGE = {")[1].split("};")[0])]
    spd = [float(x) for x in re.findall(r"[\d.]+", kinds.split("private static final double[] SPEED_BPT = {")[1].split("};")[0])]
    table = {i: (r, s) for i, r, s in zip(ids, rng, spd)}
    check(len(ids) == len(rng) == len(spd) == 18, "table columns line up")
    for name, rid, nums in consts:
        if rid not in table:
            continue
        parts = [p.strip() for p in nums.split(",")]
        check(abs(float(parts[0]) - table[rid][1]) < 1e-9 and abs(float(parts[4]) - table[rid][0]) < 1e-6,
              f"{name}: FleetRackKinds speed/range == FleetRound ({parts[0]}, {parts[4]})")
    return True


def contracts(tree):
    def rd(rel):
        s = tree.read(rel)
        check(s is not None, f"source present: {rel}")
        return s or ""
    rounds = rd("fleet/FleetRound.java")
    check("byte own=FleetRackKinds.ofRound(id); return own!=0?own:legacyRackKind();" in rounds, "FleetRound.rackKind() returns the own kind")
    scan = rd("LaserPodRackScan.java")
    for n in PREDICATES:
        body = method(scan, f"public static boolean {n}(byte kind)") or ""
        check("FleetRackKinds.base(kind)" in body.split("\n")[1], f"{n} normalizes the kind first")
    check("FleetRackKinds.isFleetRadarKind(f.kind.round.rackKind())" in scan, "pod filter keeps the fleet kind-5 radar rounds")
    check("return new Slot(p, count > 0, count, f.kind.round.rackKind());" in scan, "classify reports the own kind")
    fcr = rd("network/FcrWeaponActionPacket.java")
    check("boolean isArm = baseKind == 15;" in fcr and "boolean isAaLauncher = baseKind == 21;" in fcr, "FCR: ARM / AA no-lock fire on base kind")
    check("(baseKind == 14 || baseKind == 17)" in fcr and "(lateBase == 14 || lateBase == 17)" in fcr, "FCR: far-AAM active-INS on base kind (now and late)")
    check("FleetRackKinds.minRange(hit.kind())" in fcr and "FleetRackKinds.envelope(maxR, minR, range) != 0" in fcr, "FCR: own min range, shared envelope test")
    check("FleetRackKinds.etaSec(named.speed, range)" in fcr, "FCR: launch TOI = panel ETA")
    check("cellState(sl, s)" in fcr and "FcrStrikeTracker.inFlight(sl, s.pos())" in fcr, "FCR list rows carry the cell picture + in-flight count")
    air = rd("network/AirborneRackFirePacket.java")
    check("boolean isArm = com.yourname.radaraddon.fleet.FleetRackKinds.base(hit.kind()) == 15;" in air
          and "final byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(rackKind);" in air, "airborne fire: ARM / far-AAM on base kind")
    snap = rd("network/AirbornePylonSnap.java")
    check("FleetCellWire.write(buf, s.cells);" in snap and "FleetCellWire.read(buf), buf.readUnsignedByte());" in snap, "pylon snapshot carries cells")
    check(snap.count("FleetRackKinds.base(this.kind)") == 4 and "FleetRackKinds.tag(kind)" in snap, "pylon AAM family on base kind, own HUD tag")
    lst = rd("network/FcrWeaponListPacket.java")
    check("FleetCellWire.write(buf, e.cells());" in lst and "FleetCellWire.read(buf), buf.readUnsignedByte()));" in lst, "FCR list packet carries cells")
    net = rd("network/RadarAddonNetwork.java")
    pv = re.search(r'PROTOCOL_VERSION = "(\d+)"', net)
    check(pv is not None and int(pv.group(1)) >= 365, "main protocol bumped to 365 (kind semantics + new fields)")
    check(net.count("registerMessage(") == 251, "main channel still 251 packets (no new packet)")
    hud = rd("munition/MunitionLoadHud.java")
    check("FleetRackKinds.base(kind & 0xFF)" in hud, "loading state on base kind")
    le = rd("fleet/FleetLauncherBlockEntity.java")
    check("if(kind().exactHandoff())SamRadarScope.bind(arrow);" in le and "if(kind().exactHandoff())SamRadarLink.spawned(sl,arrow,original);" in le,
          "SM-6 delayed launch handed over by the exact projectile")
    check("public FleetCellState cellState(int inFlight)" in le, "launcher exposes its cell picture")
    lk = rd("fleet/FleetLauncherKind.java")
    check("public boolean exactHandoff(){return sam()||round==FleetRound.SM6;}" in lk, "exact handoff = land SAMs + SM-6")
    trk = rd("FcrStrikeTracker.java")
    check("public static int inFlight(ServerLevel sl, BlockPos rackPos)" in trk, "tracker counts rounds in flight per rack")
    ts = rd("client/screen/TrackingRadarScreen.java")
    check("HeavySamPanel.draw(" in ts and "isHeavyNavalSam(e.kind())" in ts, "ship FCR draws the SM-6 panel")
    check("HeavySamPanel.ring(" in ts and "FleetRackKinds.minRange(fleetSel.kind())" in ts, "ship FCR range / safe rings for the selected fleet round")
    check("FleetRackKinds.base(k) == 15 || k == 21" in ts, "ship FCR no-lock fire button for fleet ARMs")
    af = rd("client/screen/AirborneFcrScreen.java")
    check("if (selectedHeavySam() != null) drawHeavySam(g);" in af and "HeavySamPanel.draw(" in af, "airborne FCR draws the SM-6 panel")
    check("rangeLine(g, gx, gy, gw, gh, com.yourname.radaraddon.fleet.FleetRackKinds.maxRange(fleet.kind())" in af, "airborne B-scope range line")
    acm = rd("ai/acm/AcmRacks.java")
    check(acm.count("kindOf(slot.rackKind)") == 2 and "int specific = AcmKinds.ofRack(rack);" in acm
          and "specific != AcmKinds.NONE ? specific : AcmKinds.ofRack(com.yourname.radaraddon.fleet.FleetRackKinds.base(rack))" in acm,
          "ACM loadout and fire preserve active medium identities and fall back to fleet base kinds")
    ds = rd("deadlystrike/DsWeaponSlot.java")
    check(ds.count("int rackKind = base();") == 10, "every DS AI class predicate on base kind")
    sv = rd("client/hmd/StoresVisuals.java")
    check("new ItemStack[128]" in sv and "FleetRound.byId(com.yourname.radaraddon.fleet.FleetRackKinds.roundId(kind))" in sv, "stores icon per fleet round")
    sa = rd("guidance/SeekerArchetype.java")
    check("FleetRackKinds.isSam(kind)) return ARH_FAR;" in sa, "fleet SAMs are not labelled anti-ship")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--old", nargs="?", const=OLD_REV, default=None, help=f"run on a git revision (default {OLD_REV})")
    ap.add_argument("--jdk")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        ap.error("No javac found; supply --jdk")
    java = str(Path(javac).with_name("java" + suffix))
    tree = Tree(args.old)
    run_probe(tree, javac, java)
    contracts(tree)
    tag = f" ({args.old})" if args.old else ""
    print(f"{'PASS' if FAIL == 0 else 'FAIL'} fcr_weapon_split{tag} {PASS} passed, {FAIL} failed")
    sys.exit(1 if FAIL else 0)


if __name__ == "__main__":
    main()
