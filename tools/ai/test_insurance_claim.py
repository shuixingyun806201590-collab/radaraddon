"""EW-06 保险刷船热修：编译真实 InsuranceClaimRule / InsuranceLineage / InsuranceClaimFlow / HullInsurancePolicy，
用 MC 桩（CompoundTag.getUUID 缺键会抛）跑第 4 段验收 1–20，并逐条演示"去掉对应规则或追踪动作后该用例失败"。

用法：python tools/ai/test_insurance_claim.py            # 跑全部用例 + 全部反例演示
      python tools/ai/test_insurance_claim.py --no-demo  # 只跑用例
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找，不写死路径。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
SHIPYARD = SRC / 'shipyard'
REAL = [
    SHIPYARD / 'HullInsurancePolicy.java',
    SHIPYARD / 'ShipYardConfig.java',
    SHIPYARD / 'InsuranceVerdict.java',
    SHIPYARD / 'InsuranceClaimInput.java',
    SHIPYARD / 'InsuranceClaimRule.java',
    SHIPYARD / 'InsuranceLineage.java',
    SHIPYARD / 'InsuranceClaimFlow.java',
    SRC / 'vs2/ShipPresence.java',
]


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


STUBS = {
    'net/minecraft/nbt/Tag.java': '''package net.minecraft.nbt;
public interface Tag { int TAG_COMPOUND = 10; }
''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag implements Tag {
  private final Map<String,Object> m = new HashMap<>();
  public void putUUID(String k, UUID v){ m.put(k, v); }
  public boolean hasUUID(String k){ return m.get(k) instanceof UUID; }
  public UUID getUUID(String k){ Object v=m.get(k); if(!(v instanceof UUID)) throw new IllegalStateException("missing UUID "+k); return (UUID)v; }
  public void putString(String k, String v){ m.put(k, v); }
  public String getString(String k){ Object v=m.get(k); return v instanceof String s ? s : ""; }
  public void putInt(String k, int v){ m.put(k, v); }
  public int getInt(String k){ Object v=m.get(k); return v instanceof Integer i ? i : 0; }
  public void putLong(String k, long v){ m.put(k, v); }
  public long getLong(String k){ Object v=m.get(k); return v instanceof Long l ? l : 0L; }
  public void putBoolean(String k, boolean v){ m.put(k, v); }
  public boolean getBoolean(String k){ Object v=m.get(k); return v instanceof Boolean b && b; }
  public void put(String k, Tag v){ m.put(k, v); }
  public CompoundTag getCompound(String k){ Object v=m.get(k); return v instanceof CompoundTag c ? c : new CompoundTag(); }
  public boolean contains(String k, int type){ Object v=m.get(k); return type==TAG_COMPOUND ? v instanceof CompoundTag : v!=null; }
  public void remove(String k){ m.remove(k); }
}
''',
    'com/yourname/radaraddon/blueprint/AircraftBlueprint.java': '''package com.yourname.radaraddon.blueprint;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
public class AircraftBlueprint {
  public final List<Object> blocks = new ArrayList<>();
  public long sourceShipId;
  public CompoundTag save(){ CompoundTag t=new CompoundTag(); t.putInt("n", blocks.size()); return t; }
  public static AircraftBlueprint load(CompoundTag t){ AircraftBlueprint b=new AircraftBlueprint(); for(int i=0;i<t.getInt("n");i++) b.blocks.add(i); return b; }
}
''',
}

HARNESS = r'''
import com.yourname.radaraddon.shipyard.*;
import com.yourname.radaraddon.vs2.ShipPresence;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

public class InsuranceHarness {
  static final UUID H = new UUID(1,1), PARTNER = new UUID(2,2), HOST = new UUID(3,3), STRANGER = new UUID(4,4), ALT = new UUID(5,5);
  static final long NOW = 1_000_000L;
  static int fails = 0;
  static void check(String name, boolean ok, String detail){
    System.out.println("CASE " + name + (ok ? " PASS" : " FAIL " + detail));
    if(!ok) fails++;
  }

  /** 模拟船坞 + VS 世界；每个操作按 ShipYardOps / InsuranceHooks 的调用顺序调真实 InsuranceLineage。 */
  static final class Sim {
    HullInsurancePolicy pol;
    final Set<UUID> vault = new HashSet<>();          // 任何玩家库里的 storageId（含已上架）
    final Map<UUID, Long> vaultSource = new HashMap<>(); // storageId → 蓝图 sourceShipId
    final Set<Long> unclaimedSource = new HashSet<>();
    final Set<Long> world = new HashSet<>();
    final Map<Long, UUID> claims = new HashMap<>();
    final Map<Long, UUID> index = new HashMap<>();
    final Set<UUID> partnersOfH = new HashSet<>(Set.of(PARTNER));
    final Set<UUID> hostsOfH = new HashSet<>(Set.of(HOST)); // 伙伴表里有 H 的库主
    ShipPresence presenceOverride;
    int refunds, deployCalls, consumeCalls, voidCalls; long cooldownAt = -1;
    final List<String> calls = new ArrayList<>();

    boolean friend(UUID who){ return who != null && (who.equals(H) || partnersOfH.contains(who) || hostsOfH.contains(who)); }

    void insure(UUID sid){
      vault.add(sid);
      HullInsurancePolicy p = new HullInsurancePolicy(UUID.randomUUID());
      p.shipName = "T"; p.blocks = 100; p.premium = 600; p.boughtAtMs = NOW; p.expiresAtMs = NOW + 1000; p.claimsLeft = 1;
      p.blueprint = new AircraftBlueprint(); p.blueprint.blocks.add(1);
      InsuranceLineage.onInsured(p, sid);
      pol = p;
    }
    void retrieve(UUID sid, long newId){
      vault.remove(sid); vaultSource.remove(sid); world.add(newId); claims.put(newId, H);
      if (pol != null && InsuranceLineage.onRetrieved(pol, sid, newId)) index.put(newId, H);
    }
    void modDelete(long id){
      world.remove(id); claims.remove(id);
      if (index.containsKey(id)) { index.remove(id); if (pol != null) InsuranceLineage.onModDeleted(pol, id); }
    }
    void store(long shipId, UUID newSid){
      modDelete(shipId);
      vault.add(newSid); vaultSource.put(newSid, shipId);
      if (pol != null && InsuranceLineage.onStored(pol, shipId, newSid)) index.remove(shipId);
    }
    void remap(long oldId, long newId){
      modDelete(oldId); world.add(newId); claims.put(newId, H);
      if (pol != null && InsuranceLineage.onRemapped(pol, oldId, newId)) { index.remove(oldId); index.put(newId, H); }
    }
    void voidAction(UUID sid){ if (InsuranceLineage.voidsOn(pol, sid)) pol = null; }
    void list(UUID sid){ voidAction(sid); }
    void transfer(UUID sid){ voidAction(sid); }
    void abandon(UUID sid){ voidAction(sid); Long src = vaultSource.remove(sid); vault.remove(sid); if (src != null) unclaimedSource.add(src); }
    void vanish(long id){ world.remove(id); }
    void damage(long target, UUID attacker, long attackerShip, double amount){
      UUID holder = index.get(target); if (holder == null) return;
      if (InsuranceLineage.track(pol, NOW, target) == InsuranceLineage.Track.DROP_INDEX) { index.remove(target); return; }
      if (InsuranceLineage.isOutsider(this::friend, attacker, attackerShip, target, claims::get)) InsuranceLineage.addForeign(pol, amount);
    }
    void selfBreak(long target, UUID who, int n){
      for (int i = 0; i < n; i++) {
        UUID holder = index.get(target); if (holder == null) return;
        if (InsuranceLineage.track(pol, NOW, target) == InsuranceLineage.Track.DROP_INDEX) { index.remove(target); return; }
        if (friend(who)) InsuranceLineage.addSelf(pol);
      }
    }
    Object claim(){
      if (pol == null || !pol.isActive(NOW)) return "NO_POLICY";
      calls.clear();
      HullInsurancePolicy p = pol;
      InsuranceClaimFlow.Outcome o = InsuranceClaimFlow.run(p, new InsuranceClaimFlow.Ports(){
        public boolean sidStored(UUID s){ calls.add("sidStored"); return vault.contains(s); }
        public boolean liveStored(long id){ calls.add("liveStored"); return vaultSource.containsValue(id) || unclaimedSource.contains(id); }
        public ShipPresence presence(long id){ calls.add("presence"); return presenceOverride != null ? presenceOverride : (world.contains(id) ? ShipPresence.PRESENT : ShipPresence.ABSENT); }
        public boolean canBind(){ calls.add("canBind"); return true; }
        public long deployHull(){ calls.add("deploy"); deployCalls++; world.add(999L); return 999L; }
        public void bindNew(long id){ calls.add("bind"); claims.put(id, H); }
        public void consumePolicy(){ calls.add("consume"); consumeCalls++; index.remove(p.liveShipId); pol = null; cooldownAt = NOW; }
        public void voidPolicy(){ calls.add("void"); voidCalls++; index.remove(p.liveShipId); pol = null; }
        public void refundPremium(int a){ calls.add("refund"); refunds += a; }
        public void audit(String d){ calls.add("audit"); }
      });
      return o.verdict();
    }
  }

  static void run(String name, Runnable r){
    try { r.run(); } catch (Throwable e) { check(name, false, "threw " + e); }
  }
  static String snap(HullInsurancePolicy p){
    return p == null ? "null" : p.storageId + "|" + p.liveShipId + "|" + p.gone + "|" + p.foreignBlocks + "|" + p.selfBlocks + "|" + p.claimsLeft + "|" + p.expiresAtMs;
  }
  static UUID sid(int n){ return new UUID(100, n); }

  /** 接 3 的公共前置：投保 → 出库 X → 入库 S2 → 出库 Y。 */
  static Sim upToY(){
    Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.store(10L, sid(2)); s.retrieve(sid(2), 20L); return s;
  }

  public static void main(String[] a){
    run("1", () -> { Sim s = new Sim(); s.insure(sid(1)); Object v = s.claim();
      check("1", v == InsuranceVerdict.REFUSE_STORED, "got " + v); });
    run("2", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.store(10L, sid(2)); Object v = s.claim();
      check("2", v == InsuranceVerdict.REFUSE_STORED && sid(2).equals(s.pol.storageId) && s.pol.liveShipId == 0L && !s.pol.gone,
            "got " + v + " " + snap(s.pol)); });
    run("3", () -> { Sim s = upToY(); Object v = s.claim();
      check("3", v == InsuranceVerdict.REFUSE_EXISTS && s.pol.liveShipId == 20L, "got " + v + " " + snap(s.pol)); });
    run("4a", () -> { Sim s = upToY(); s.damage(20L, STRANGER, 0L, 30); s.vanish(20L); Object v = s.claim();
      check("4a", v == InsuranceVerdict.ALLOW && s.deployCalls == 1 && s.consumeCalls == 1, "got " + v + " deploy=" + s.deployCalls); });
    run("4b", () -> { Sim s = upToY(); s.damage(20L, STRANGER, 0L, 29); s.vanish(20L); Object v = s.claim();
      check("4b", v == InsuranceVerdict.REFUSE_NO_COMBAT, "got " + v); });
    run("4c", () -> { Sim s = upToY(); s.damage(20L, STRANGER, 0L, 30); s.selfBreak(20L, H, 11); s.vanish(20L); Object v = s.claim();
      check("4c", v == InsuranceVerdict.REFUSE_SELF_SALVAGE, "got " + v); });
    run("5", () -> { Sim s = new Sim(); s.insure(sid(1)); s.list(sid(1)); Object v = s.claim();
      check("5", s.pol == null && "NO_POLICY".equals(v), "got " + v); });
    run("6", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.store(10L, sid(2)); s.list(sid(2));
      check("6", s.pol == null, "policy kept " + snap(s.pol)); });
    run("7", () -> { Sim s = new Sim(); s.insure(sid(1)); s.transfer(sid(1));
      check("7", s.pol == null && "NO_POLICY".equals(s.claim()), "policy kept"); });
    run("8", () -> { Sim s = new Sim(); s.insure(sid(1)); s.abandon(sid(1));
      check("8", s.pol == null && "NO_POLICY".equals(s.claim()), "policy kept"); });
    run("9", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); Object v1 = s.claim();
      s.presenceOverride = ShipPresence.PRESENT; Object v2 = s.claim(); // 未加载也在 VS 全部船表里
      check("9", v1 == InsuranceVerdict.REFUSE_EXISTS && v2 == InsuranceVerdict.REFUSE_EXISTS, "got " + v1 + "/" + v2); });
    run("10", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.selfBreak(10L, H, 0); s.vanish(10L); Object v = s.claim();
      check("10", v == InsuranceVerdict.REFUSE_NO_COMBAT && s.pol.foreignBlocks == 0, "got " + v); });
    run("11", () -> { Sim s = new Sim(); s.claims.put(30L, H); s.claims.put(31L, STRANGER);
      java.util.function.Predicate<UUID> f = s::friend;
      boolean[] notOut = {
        InsuranceLineage.isOutsider(f, H, 0L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, PARTNER, 0L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, HOST, 0L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, null, 30L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, null, 10L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, null, 0L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, null, 77L, 10L, s.claims::get) };
      boolean[] out = {
        InsuranceLineage.isOutsider(f, STRANGER, 0L, 10L, s.claims::get),
        InsuranceLineage.isOutsider(f, STRANGER, 31L, 10L, s.claims::get) };
      boolean ok = true; for (boolean b : notOut) ok &= !b; for (boolean b : out) ok &= b;
      Sim t = new Sim(); t.insure(sid(1)); t.retrieve(sid(1), 10L);
      t.damage(10L, H, 0L, 40); t.damage(10L, PARTNER, 0L, 30); t.damage(10L, null, 77L, 30); t.vanish(10L);
      Object v = t.claim();
      check("11", ok && v == InsuranceVerdict.REFUSE_NO_COMBAT, "table ok=" + ok + " verdict " + v); });
    run("11a", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.damage(10L, STRANGER, 0L, 30); s.selfBreak(10L, H, 15); s.vanish(10L);
      Object v1 = s.claim();
      Sim t = new Sim(); t.insure(sid(1)); t.retrieve(sid(1), 10L); t.damage(10L, STRANGER, 0L, 30); t.selfBreak(10L, PARTNER, 5); t.vanish(10L);
      Object v2 = t.claim();
      check("11a", v1 == InsuranceVerdict.REFUSE_SELF_SALVAGE && v2 == InsuranceVerdict.ALLOW, "got " + v1 + "/" + v2); });
    run("11b", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.damage(10L, STRANGER, 0L, 12); s.selfBreak(10L, H, 2);
      s.remap(10L, 11L); Object v = s.claim();
      check("11b", s.pol.liveShipId == 11L && !s.pol.gone && s.pol.foreignBlocks == 12 && s.pol.selfBlocks == 2
            && v == InsuranceVerdict.REFUSE_EXISTS && s.index.containsKey(11L), snap(s.pol) + " " + v); });
    run("11c", () -> { Sim s = new Sim(); s.claims.put(31L, STRANGER); s.claims.put(30L, H); java.util.function.Predicate<UUID> f = s::friend;
      boolean r1 = InsuranceLineage.isOutsider(f, null, 31L, 10L, s.claims::get);
      boolean r2 = InsuranceLineage.isOutsider(f, STRANGER, 77L, 10L, s.claims::get);
      boolean r3 = InsuranceLineage.isOutsider(f, STRANGER, 30L, 10L, s.claims::get);
      boolean r4 = InsuranceLineage.isOutsider(f, null, 77L, 10L, s.claims::get);
      check("11c", r1 && r2 && !r3 && !r4, "r1=" + r1 + " r2=" + r2 + " r3=" + r3 + " r4=" + r4); });
    run("12", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.damage(10L, STRANGER, 0L, 60); s.modDelete(10L); Object v = s.claim();
      check("12", v == InsuranceVerdict.REFUSE_REMOVED && s.pol.gone, "got " + v + " " + snap(s.pol)); });
    run("13", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.store(10L, sid(3)); Object v = s.claim();
      check("13", v == InsuranceVerdict.REFUSE_STORED && sid(3).equals(s.pol.storageId), "got " + v); });
    run("14", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.damage(10L, STRANGER, 0L, 60); s.vanish(10L);
      s.presenceOverride = ShipPresence.UNKNOWN; Object v = s.claim();
      check("14", v == InsuranceVerdict.REFUSE_UNKNOWN, "got " + v); });
    run("15", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.damage(10L, STRANGER, 0L, 60);
      s.world.remove(10L); s.vaultSource.put(sid(9), 10L); // 钩子漏了：船被收进库，保单不知道
      Object v = s.claim();
      check("15", v == InsuranceVerdict.REFUSE_STORED_AGAIN && !s.pol.gone, "got " + v); });
    run("16", () -> { Sim s = new Sim(); s.insure(sid(1)); s.pol.storageId = null; s.vault.clear(); // 旧保单：没有新键
      Object v1 = s.claim(); List<String> order = new ArrayList<>(s.calls); Object v2 = s.claim();
      check("16", v1 == InsuranceVerdict.REFUSE_LEGACY && s.pol == null && s.refunds == 600 && "NO_POLICY".equals(v2)
            && order.indexOf("void") >= 0 && order.indexOf("void") < order.indexOf("refund"),
            "got " + v1 + " refunds=" + s.refunds + " order=" + order + " then " + v2); });
    run("17", () -> { HullInsurancePolicy p = new HullInsurancePolicy(UUID.randomUUID());
      p.blueprint = new AircraftBlueprint(); p.blueprint.blocks.add(1);
      p.storageId = sid(7); p.liveShipId = 42L; p.gone = true; p.foreignBlocks = 33; p.selfBlocks = 4;
      HullInsurancePolicy q = HullInsurancePolicy.load(p.save());
      CompoundTag legacy = new CompoundTag(); legacy.putUUID("id", UUID.randomUUID()); legacy.putInt("claims", 1);
      HullInsurancePolicy r = null; String err = "";
      try { r = HullInsurancePolicy.load(legacy); } catch (RuntimeException e) { err = e.toString(); }
      boolean rt = q != null && sid(7).equals(q.storageId) && q.liveShipId == 42L && q.gone && q.foreignBlocks == 33 && q.selfBlocks == 4;
      boolean old = r != null && r.storageId == null && r.liveShipId == 0L && !r.gone && r.foreignBlocks == 0 && r.selfBlocks == 0;
      check("17", rt && old, "roundtrip=" + rt + " legacy=" + old + " " + err); });
    run("18", () -> { Sim s = upToY(); s.damage(20L, STRANGER, 0L, 50); s.vanish(20L); Object v = s.claim();
      check("18", v == InsuranceVerdict.ALLOW
            && s.calls.equals(List.of("liveStored", "presence", "canBind", "deploy", "bind", "consume", "audit")),
            "got " + v + " calls=" + s.calls); });
    run("19", () -> { boolean ok = true; StringBuilder why = new StringBuilder();
      Sim[] sims = { new Sim(), upToY(), new Sim(), new Sim() };
      sims[0].insure(sid(1));
      sims[2].insure(sid(1)); sims[2].retrieve(sid(1), 10L); sims[2].modDelete(10L);
      sims[3].insure(sid(1)); sims[3].retrieve(sid(1), 10L); sims[3].vanish(10L); sims[3].presenceOverride = ShipPresence.UNKNOWN;
      for (Sim s : sims) {
        String before = snap(s.pol); Object v = s.claim();
        boolean same = before.equals(snap(s.pol)) && s.consumeCalls == 0 && s.voidCalls == 0 && s.refunds == 0
            && s.deployCalls == 0 && s.cooldownAt < 0;
        if (!(v instanceof InsuranceVerdict iv) || iv.allowed() || !same) { ok = false; why.append(v).append(':').append(before).append("->").append(snap(s.pol)).append(' '); }
      }
      check("19", ok, why.toString()); });
    run("20", () -> { Sim s = new Sim(); s.insure(sid(1)); s.retrieve(sid(1), 10L); s.pol.expiresAtMs = NOW - 1; // 过期
      s.damage(10L, STRANGER, 0L, 50);
      boolean dmgOk = s.pol.foreignBlocks == 0 && !s.index.containsKey(10L);
      Sim t = new Sim(); t.insure(sid(1)); t.retrieve(sid(1), 10L); t.pol.expiresAtMs = NOW - 1; t.selfBreak(10L, H, 3);
      boolean salOk = t.pol.selfBlocks == 0 && !t.index.containsKey(10L);
      check("20", dmgOk && salOk, "damage=" + dmgOk + " salvage=" + salOk); });
    System.out.println(fails == 0 ? "ALL PASS" : ("FAILED " + fails));
    System.exit(fails == 0 ? 0 : 1);
  }
}
'''

# (用例, 文件, 原文, 改坏后)
MUTATIONS = [
    ('1', 'InsuranceClaimRule.java', 'if (in.sidStored()) return InsuranceVerdict.REFUSE_STORED;', ''),
    ('2', 'InsuranceLineage.java', 'pol.storageId = newStorageId;', 'pol.storageId = null;'),
    ('3', 'InsuranceClaimRule.java', 'if (in.presence() == ShipPresence.PRESENT) return InsuranceVerdict.REFUSE_EXISTS;', ''),
    ('4a', 'InsuranceLineage.java', 'pol.foreignBlocks = (int) Math.min(Integer.MAX_VALUE, pol.foreignBlocks + add);', ''),
    ('4b', 'InsuranceClaimRule.java', 'if (in.foreignBlocks() < ceil(blocks, ShipYardConfig.INSURE_MIN_OUTSIDER_FRACTION)) {', 'if (false) {'),
    ('4c', 'InsuranceClaimRule.java', 'if (in.selfBlocks() > ceil(blocks, ShipYardConfig.INSURE_MAX_SELF_SALVAGE)) {', 'if (false) {'),
    ('5', 'InsuranceLineage.java', 'return pol != null && storageId != null && storageId.equals(pol.storageId);', 'return false;'),
    ('6', 'InsuranceLineage.java', 'return pol != null && storageId != null && storageId.equals(pol.storageId);', 'return false;'),
    ('7', 'InsuranceLineage.java', 'return pol != null && storageId != null && storageId.equals(pol.storageId);', 'return false;'),
    ('8', 'InsuranceLineage.java', 'return pol != null && storageId != null && storageId.equals(pol.storageId);', 'return false;'),
    ('9', 'InsuranceClaimRule.java', 'if (in.presence() == ShipPresence.PRESENT) return InsuranceVerdict.REFUSE_EXISTS;', ''),
    ('10', 'InsuranceClaimRule.java', 'if (in.foreignBlocks() < ceil(blocks, ShipYardConfig.INSURE_MIN_OUTSIDER_FRACTION)) {', 'if (false) {'),
    ('11', 'InsuranceLineage.java', 'if (attacker != null && isFriend.test(attacker)) return false;', ''),
    ('11a', 'InsuranceClaimRule.java', 'if (in.selfBlocks() > ceil(blocks, ShipYardConfig.INSURE_MAX_SELF_SALVAGE)) {', 'if (false) {'),
    ('11b', 'InsuranceLineage.java', 'pol.liveShipId = newShipId;\n        pol.gone = false;\n        return true;', 'return true;'),
    ('11c', 'InsuranceLineage.java', 'if (attacker == null && attackerShip != 0L && shipOwner == null) return false;', ''),
    ('12', 'InsuranceLineage.java', 'pol.gone = true;', ''),
    ('13', 'InsuranceLineage.java', 'pol.storageId = newStorageId;', 'pol.storageId = null;'),
    ('14', 'InsuranceClaimRule.java', 'if (in.presence() == null || in.presence() == ShipPresence.UNKNOWN) return InsuranceVerdict.REFUSE_UNKNOWN;', ''),
    ('15', 'InsuranceClaimRule.java', 'if (in.liveStored()) return InsuranceVerdict.REFUSE_STORED_AGAIN;', ''),
    ('16', 'InsuranceClaimFlow.java', 'ports.voidPolicy();\n            ports.refundPremium(premium);', 'ports.refundPremium(premium);\n            ports.voidPolicy();'),
    ('17', 'HullInsurancePolicy.java', 'p.storageId = t.hasUUID("sid") ? t.getUUID("sid") : null;', 'p.storageId = t.getUUID("sid");'),
    ('18', 'InsuranceClaimFlow.java', 'ports.bindNew(newId);', 'ports.bindNew(newId);\n        ports.voidPolicy();'),
    ('19', 'InsuranceClaimFlow.java', 'if (!v.allowed()) return new Outcome(v, 0L, v.message);', 'if (!v.allowed()) { ports.consumePolicy(); return new Outcome(v, 0L, v.message); }'),
    ('20', 'InsuranceLineage.java', 'if (pol == null || !pol.isActive(now) || pol.gone || pol.liveShipId != targetShipId) return Track.DROP_INDEX;',
     'if (pol == null || pol.gone || pol.liveShipId != targetShipId) return Track.DROP_INDEX;'),
]


def build_and_run(work: Path, sources):
    stubs = []
    for rel, text in STUBS.items():
        p = work / 'stubs' / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')
        stubs.append(str(p))
    h = work / 'InsuranceHarness.java'
    h.write_text(HARNESS, encoding='utf-8')
    out = work / 'out'
    out.mkdir(exist_ok=True)
    c = subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(out), *stubs, *map(str, sources), str(h)],
                       capture_output=True, text=True)
    if c.returncode != 0:
        return None, c.stdout + c.stderr
    r = subprocess.run([tool('java'), '-cp', str(out), 'InsuranceHarness'], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def case_failed(output, case):
    return any(line.startswith('CASE ' + case + ' FAIL') for line in output.splitlines())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    with tempfile.TemporaryDirectory(prefix='ew06-') as t:
        code, out = build_and_run(Path(t), REAL)
    print(out.rstrip())
    if code != 0:
        raise SystemExit('insurance cases failed')
    if args.no_demo:
        return
    bad = []
    for case, fname, old, new in MUTATIONS:
        src = SHIPYARD / fname
        text = src.read_text(encoding='utf-8')
        if text.count(old) != 1:
            bad.append(f'{case}: mutation anchor not unique in {fname}')
            continue
        with tempfile.TemporaryDirectory(prefix='ew06-mut-') as t:
            work = Path(t)
            mutated = work / 'mut' / fname
            mutated.parent.mkdir(parents=True)
            mutated.write_text(text.replace(old, new), encoding='utf-8')
            sources = [mutated if p.name == fname else p for p in REAL]
            mcode, mout = build_and_run(work, sources)
        if mcode is None:
            bad.append(f'{case}: mutant did not compile: {mout.strip()[:300]}')
        elif case_failed(mout, case):
            print(f'demo {case}: {fname} mutated -> case {case} FAIL (as required)')
        else:
            bad.append(f'{case}: mutant still passes case {case}')
    if bad:
        print('\n'.join(bad))
        raise SystemExit('mutation demos failed')
    print(f'demos {len(MUTATIONS)}/{len(MUTATIONS)}: every case fails when its rule or tracking action is removed')


if __name__ == '__main__':
    main()
