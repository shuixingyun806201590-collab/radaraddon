"""PL-014 R6 offline checks: friendly AI wingman support (summon, orbit, AI-only targets, call one pass, budgets, refunds).

javac compiles the REAL ai/tac/GaSupport, GaTarget, GaMemory, GaMode, GaAgmStock, TacV, TacPicture and the REAL
radionet/AirSupportOps, AirSupportSortie, AirSupportLedger(+Entry), RadioServerConfig, RadioNetSavedData, RadioMarkSnap,
RadioCallSnap, RadioJoint*, RadioNetIndex, RadioStationSnap.  Stand-ins: GaPilot (fields only), GaDriver (thin, delegates to the
real GaSupport), TacSense, GaSense constants, VS2/VsPhysics, TAOV spawn, cheques, server/level/player.
A source-diff pin checks that every pre-existing line of GaPilot/GaDriver survives unchanged except for added support clauses.

Not a Forge/gradle compile, not TAOV flight.  Usage: python tools/ai/test_r6_wingman.py [--quick]
"""
from pathlib import Path
import re, shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
P = 'com/yourname/radaraddon/'
BASE = '0ed15eb65'  # integrate head before R6; do not move


def jdk():
    if shutil.which('javac') and shutil.which('java'):
        return shutil.which('javac'), shutil.which('java')
    win = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
    return str(win / 'javac.exe'), str(win / 'java.exe')


S = {}


def stub(name, body):
    S[name + '.java'] = 'package ' + name.rsplit('/', 1)[0].replace('/', '.') + ';\n' + body


sys.path.insert(0, str(Path(__file__).parent))
from test_radio_r1 import S as RS  # NBT, FriendlyByteBuf, BlockPos, Vec3, ResourceKey, Component, Nullable, SavedData, ForgeConfigSpec

for k in ['org/jetbrains/annotations/Nullable.java', 'net/minecraft/core/BlockPos.java', 'net/minecraft/world/phys/Vec3.java',
          'net/minecraft/resources/ResourceKey.java', 'net/minecraft/network/chat/Component.java', 'net/minecraft/nbt/Tag.java',
          'net/minecraft/nbt/ListTag.java', 'net/minecraft/nbt/CompoundTag.java', 'net/minecraft/network/FriendlyByteBuf.java',
          'net/minecraft/world/level/saveddata/SavedData.java', 'net/minecraftforge/common/ForgeConfigSpec.java',
          'com/mojang/authlib/GameProfile.java']:
    S[k] = RS[k]
S['net/minecraft/world/phys/Vec3.java'] = S['net/minecraft/world/phys/Vec3.java'].replace(
    ' public double distanceTo(Vec3 v) { return Math.sqrt(distanceToSqr(v)); }',
    ' public double distanceTo(Vec3 v) { return Math.sqrt(distanceToSqr(v)); }\n public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }\n public double lengthSqr() { return x * x + y * y + z * z; }')

stub('net/minecraft/world/phys/AABB', '''public class AABB { public double minX, minY, minZ, maxX, maxY, maxZ;
 public AABB(double a, double b, double c, double d, double e, double f) { minX = a; minY = b; minZ = c; maxX = d; maxY = e; maxZ = f; }
 public double getXsize() { return maxX - minX; } public double getYsize() { return maxY - minY; } public double getZsize() { return maxZ - minZ; } }''')
stub('net/minecraft/world/level/Level', '''public class Level { public final net.minecraft.resources.ResourceKey<Level> dim;
 public Level(String id) { dim = new net.minecraft.resources.ResourceKey<>(id); }
 public net.minecraft.resources.ResourceKey<Level> dimension() { return dim; } }''')
stub('net/minecraft/world/entity/player/Inventory', 'public class Inventory { public int cheques; }')
stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel extends net.minecraft.world.level.Level {
 public long now = 1000; public net.minecraft.server.MinecraftServer server; public boolean chunks = true, clear = true;
 public final java.util.List<Object> ships = new java.util.ArrayList<>();
 public final java.util.Set<Long> friends = new java.util.HashSet<>(), campaign = new java.util.HashSet<>();
 public final java.util.List<Long> purged = new java.util.ArrayList<>();
 public final Storage storage = new Storage();
 public ServerLevel(String id) { super(id); }
 public Storage getDataStorage() { return storage; }
 public long getGameTime() { return now; }
 public int getSeaLevel() { return 63; } public int getMaxBuildHeight() { return 320; }
 public net.minecraft.server.MinecraftServer getServer() { return server; }
 public static class Storage { public final java.util.Map<String, Object> data = new java.util.HashMap<>();
  @SuppressWarnings("unchecked") public <T> T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag, T> load, java.util.function.Supplier<T> make, String key) { return (T) data.computeIfAbsent(key, k -> make.get()); } }
}''')
stub('net/minecraft/server/MinecraftServer', '''public class MinecraftServer {
 public final java.util.Map<Object, net.minecraft.server.level.ServerLevel> levels = new java.util.HashMap<>(); public net.minecraft.server.level.ServerLevel ow;
 public final PlayerList list = new PlayerList();
 public net.minecraft.server.level.ServerLevel getLevel(Object dim) { return levels.get(dim); }
 public net.minecraft.server.level.ServerLevel overworld() { return ow; }
 public PlayerList getPlayerList() { return list; }
 public static class PlayerList { public final java.util.Map<java.util.UUID, net.minecraft.server.level.ServerPlayer> m = new java.util.HashMap<>();
  public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID u) { return m.get(u); } }
}''')
stub('net/minecraft/server/level/ServerPlayer', '''public class ServerPlayer {
 public final java.util.UUID uuid; public final String name; public ServerLevel lvl; public net.minecraft.world.phys.Vec3 pos;
 public final net.minecraft.world.entity.player.Inventory inv = new net.minecraft.world.entity.player.Inventory();
 public final java.util.List<String> chat = new java.util.ArrayList<>();
 public ServerPlayer(String n, ServerLevel l, double x, double y, double z) { name = n; uuid = java.util.UUID.nameUUIDFromBytes(n.getBytes()); lvl = l; pos = new net.minecraft.world.phys.Vec3(x, y, z); l.server.list.m.put(uuid, this); }
 public net.minecraft.world.level.Level level() { return lvl; } public ServerLevel serverLevel() { return lvl; }
 public net.minecraft.server.MinecraftServer getServer() { return lvl.server; }
 public java.util.UUID getUUID() { return uuid; }
 public com.mojang.authlib.GameProfile getGameProfile() { return new com.mojang.authlib.GameProfile(uuid, name); }
 public net.minecraft.world.phys.Vec3 position() { return pos; }
 public net.minecraft.world.entity.player.Inventory getInventory() { return inv; }
 public void displayClientMessage(net.minecraft.network.chat.Component c, boolean b) { chat.add(c.text()); }
}''')
stub('net/minecraftforge/network/NetworkEvent', 'public class NetworkEvent { public static class Context {} }')
# world seams
stub(P + 'TestShip', '''public class TestShip { public final long id; public net.minecraft.world.phys.Vec3 pos; public String name;
 public TestShip(long id, double x, double y, double z, String name) { this.id = id; pos = new net.minecraft.world.phys.Vec3(x, y, z); this.name = name; } }''')
stub(P + 'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l) { return l != null; }
 public static Iterable<Object> getAllShips(net.minecraft.server.level.ServerLevel l) { return new java.util.ArrayList<>(l.ships); }
 public static long getShipId(Object s) { return ((com.yourname.radaraddon.TestShip) s).id; }
 public static boolean isShipInDimension(Object s, net.minecraft.server.level.ServerLevel l) { return true; }
 public static net.minecraft.world.phys.AABB getShipyardAABB(Object s) { return new net.minecraft.world.phys.AABB(0, 0, 0, 10, 4, 10); } }''')
stub(P + 'vs2/VsPhysics', '''public class VsPhysics {
 public static net.minecraft.world.phys.Vec3 worldPos(Object s) { return s == null ? null : ((com.yourname.radaraddon.TestShip) s).pos; }
 public static net.minecraft.world.phys.Vec3 pointVelocity(Object s, net.minecraft.world.phys.Vec3 p) { return net.minecraft.world.phys.Vec3.ZERO; }
 public static boolean wake(Object s) { return true; } public static boolean applyDeltaV(Object s, net.minecraft.world.phys.Vec3 v) { return true; }
 public static Object shipById(net.minecraft.server.level.ServerLevel l, long id) { for (Object o : l.ships) if (((com.yourname.radaraddon.TestShip) o).id == id) return o; return null; } }''')
stub(P + 'ai/AiInfoName', 'public class AiInfoName { public static String of(Object s) { return ((com.yourname.radaraddon.TestShip) s).name; } }')
stub(P + 'ai/AiMissileTargeting', '''public class AiMissileTargeting { public static boolean stillLegalBvr(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos b, long my, long other, double mn, double mx) { return !l.friends.contains(other); } }''')
stub(P + 'campaign/CampaignBodies', 'public class CampaignBodies { public static boolean member(net.minecraft.server.level.ServerLevel l, long id) { return l.campaign.contains(id); } }')
stub(P + 'ai/tac/GaSense', 'final class GaSense { static final double SCAN = 5000, GROUND_AGL = 25, MIN_SPAN = 4, MIN_RANGE = 50; }')
stub(P + 'ai/tac/TacSense', '''final class TacSense {
 static net.minecraft.core.BlockPos brainPos(Object s) { return net.minecraft.core.BlockPos.ZERO; }
 static double ground(net.minecraft.server.level.ServerLevel l, double x, double z) { return 64; }
 static boolean own(net.minecraft.server.level.ServerLevel l, Object s, TacPicture p) { return true; } }''')
stub(P + 'ai/tac/GaPilot', '''final class GaPilot { final GaMemory memory = new GaMemory(); final GaAgmStock agm = new GaAgmStock(); long shotsAgm; GaTarget fixed, target; GaSupport support; static final double CRUISE = 55; }''')
stub(P + 'ai/tac/GaRoster', 'public final class GaRoster { public static int loadout(String b) { return 0; } }')
stub(P + 'ai/tac/GaDriver', '''public final class GaDriver {
 public static final java.util.Map<Long, GaPilot> P = new java.util.HashMap<>(); public static final java.util.Set<Long> RES = new java.util.HashSet<>();
 public static String refuse; public static java.util.List<String> ended = new java.util.ArrayList<>();
 public static double groundAt(net.minecraft.server.level.ServerLevel l, double x, double z) { return 64; }
 public static void reserveSupport(long sid) { RES.add(sid); }
 public static String support(net.minecraft.server.level.ServerLevel l, long sid, int lo, net.minecraft.world.phys.Vec3 a) {
  if (refuse != null) return refuse; GaPilot p = new GaPilot(); p.support = new GaSupport(sid, a); P.put(sid, p); return null; }
 public static GaSupport supportOf(long sid) { GaPilot p = P.get(sid); return p == null ? null : p.support; }
 public static GaPilot pilotFor(long sid) { return P.get(sid); }
 public static String supportStrike(net.minecraft.server.level.ServerLevel l, long sid, net.minecraft.world.phys.Vec3 pt) {
  GaPilot p = P.get(sid); if (p == null) return "不是盘旋中的队友机"; return p.support.callStrike(l, com.yourname.radaraddon.vs2.VsPhysics.shipById(l, sid), p, pt, l.getGameTime()); }
 public static void endSupport(net.minecraft.server.level.ServerLevel l, long sid, String why) { RES.remove(sid); P.remove(sid); ended.add(sid + ":" + why); }
 /* test hook into the package-private pass/budget logic */
 public static void before(long sid, long now) { GaPilot p = P.get(sid); p.support.before(p, now); }
 public static void after(long sid) { GaPilot p = P.get(sid); p.support.after(p); }
}''')
stub(P + 'IffRegistry', '''public class IffRegistry { public static final java.util.Map<Long, Integer> T = new java.util.HashMap<>();
 public static void setTransient(net.minecraft.server.level.ServerLevel l, long id, int c) { if (c == 0) T.remove(id); else T.put(id, c); } }''')
stub(P + 'arena/TaovAiBridge', '''public class TaovAiBridge { public static boolean purge(net.minecraft.server.level.ServerLevel l, long id) { l.purged.add(id); l.ships.removeIf(o -> ((com.yourname.radaraddon.TestShip) o).id == id); return true; } }''')
stub(P + 'compat/taov/TaovFactionBridge', 'public class TaovFactionBridge { public static String teamKey(net.minecraft.server.level.ServerPlayer p) { return "team-" + p.name; } }')
stub(P + 'network/NetworkGuards', '''public class NetworkGuards {
 public static boolean isFiniteVec(net.minecraft.world.phys.Vec3 v) { return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z); } }''')
stub(P + 'shipyard/ChequeCurrency', '''public class ChequeCurrency {
 public static boolean itemsPresent() { return true; }
 public static int balanceInInventory(net.minecraft.world.entity.player.Inventory i) { return i.cheques; }
 public static boolean tryTake(net.minecraft.server.level.ServerPlayer p, int n) { if (p.inv.cheques < n) return false; p.inv.cheques -= n; return true; }
 public static void giveChequePoints(net.minecraft.server.level.ServerPlayer p, int n) { p.inv.cheques += n; } }''')
stub(P + 'radionet/AirSupportSpawn', '''public final class AirSupportSpawn {
 public static long next = 500; public static String fail; public static final java.util.List<String> teams = new java.util.ArrayList<>();
 static boolean available(String key) { return key.startsWith("default:"); }
 static boolean chunksReady(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at) { return l.chunks; }
 static boolean clear(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at) { return l.clear; }
 static String spawn(net.minecraft.server.level.ServerLevel l, String key, net.minecraft.world.phys.Vec3 pos, String team, long[] out) {
  if (fail != null) return fail; long id = next++; l.ships.add(new com.yourname.radaraddon.TestShip(id, pos.x, pos.y, pos.z, key.substring(8))); teams.add(team); out[0] = id; return null; }
 static void keepInfo(Object ship, String key, String team) {} }''')
stub(P + 'radionet/RadioNetOps', '''public final class RadioNetOps {
 public static RadioStationSnap findNear(net.minecraft.server.level.ServerPlayer p) { return null; }
 public static boolean nearRadio(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos pos) { return true; } }''')

REAL = ['ai/tac/GaSupport.java', 'ai/tac/GaTarget.java', 'ai/tac/GaMemory.java', 'ai/tac/GaMode.java', 'ai/tac/GaAgmStock.java',
        'ai/tac/TacV.java', 'ai/tac/TacPicture.java',
        'radionet/AirSupportOps.java', 'radionet/AirSupportCatalog.java', 'radionet/AirSupportSortie.java', 'radionet/AirSupportLedger.java', 'radionet/AirSupportLedgerEntry.java',
        'radionet/RadioServerConfig.java', 'radionet/RadioNetSavedData.java', 'radionet/RadioMarkSnap.java', 'radionet/RadioCallSnap.java',
        'radionet/RadioJointTask.java', 'radionet/RadioJointMember.java', 'radionet/RadioJointReview.java',
        'radionet/RadioNetIndex.java', 'radionet/RadioStationSnap.java', 'radionet/AirSupportHulls.java',
        'ai/ship/ShipIffRule.java', 'ai/ship/ShipIffFacts.java', 'ai/ship/ShipIffVerdict.java', 'ai/ship/ShipRoe.java',
        'aps/CiwsUnknownVsRule.java']

PROBE = r'''
package com.yourname.radaraddon.ai.tac;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.radionet.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

class VsPhysicsProbe { static Object ship(ServerLevel l, long id) { return com.yourname.radaraddon.vs2.VsPhysics.shipById(l, id); } }

public class R6Probe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static MinecraftServer srv; static ServerLevel W;
 static void fresh() { srv = new MinecraftServer(); W = new ServerLevel("overworld"); W.server = srv; srv.ow = W; srv.levels.put(W.dimension(), W);
  AirSupportOps.started(srv); GaDriver.P.clear(); GaDriver.RES.clear(); GaDriver.refuse = null; GaDriver.ended.clear(); AirSupportSpawn.fail = null; IffRegistry.T.clear(); }
 static TestShip ship(long id, double x, double z, String name) { TestShip s = new TestShip(id, x, 64, z, name); W.ships.add(s); return s; }
 static void mark(int iff, int code, double x, double z, byte aff) { var m = new RadioMarkSnap(); m.iff = iff; m.code = code; m.x = x; m.y = 64; m.z = z; m.affiliation = aff; m.createdTick = W.now; RadioNetSavedData.get(W).marks.add(m); }
 static void tick() { W.now += AirSupportOps.MAINT_EVERY; AirSupportOps.tick(srv); }

 public static void main(String[] a) {
  // ---------------- GaSupport target rules (pure)
  var zone = List.of(new Vec3(0, 64, 0));
  ck(GaSupport.candidate(true, true, false, false, new Vec3(500, 64, 0), zone, 600), "enemy AI near a hostile mark is a target");
  ck(!GaSupport.candidate(true, true, false, false, new Vec3(700, 64, 0), zone, 600), "beyond 600 m of every mark: not a target");
  ck(!GaSupport.candidate(true, true, false, false, new Vec3(0, 64, 0), List.of(), 600), "no marks: no autonomous target");
  ck(!GaSupport.candidate(false, true, false, false, new Vec3(0, 64, 0), zone, 600), "IFF friend / same team / faction never a target");
  ck(!GaSupport.candidate(true, false, false, false, new Vec3(0, 64, 0), zone, 600), "player vehicle not a target by default (E5)");
  ck(GaSupport.candidate(true, false, false, true, new Vec3(0, 64, 0), zone, 600), "player vehicle a target with PvP on");
  ck(!GaSupport.candidate(true, true, true, false, new Vec3(0, 64, 0), zone, 600), "another player's support aircraft not a target by default");

  // ---------------- GaSupport.scan over a world
  fresh();
  TestShip me = ship(1, 0, 0, "jh17");
  ship(2, 300, 0, "T72");            // enemy AI near mark
  ship(3, 320, 0, null);             // player vehicle near mark (no AI_INFO)
  ship(4, 340, 0, "IFV"); W.friends.add(4L);   // friendly AI near mark
  ship(5, 3000, 0, "T72");           // enemy AI far from marks
  ship(6, 360, 0, null); W.campaign.add(6L);   // campaign unit near mark
  ship(7, 380, 0, "jh17");           // someone else's support hull
  var s = new GaSupport(1, new Vec3(0, 64, 0)); s.zones = List.of(new Vec3(300, 64, 0)); s.exclude = Set.of(1L, 7L);
  var seen = GaSupport.scan(W, me, 1, me.pos, s);
  Set<Long> ids = new HashSet<>(); for (var g : seen) { ids.add(g.shipId); ck(g.player == null, "scan never yields a player"); }
  ck(ids.equals(Set.of(2L, 6L)), "autonomous scan = enemy AI + campaign unit near the hostile mark only: " + ids);
  s.pvp = true; ids.clear(); for (var g : GaSupport.scan(W, me, 1, me.pos, s)) ids.add(g.shipId);
  ck(ids.equals(Set.of(2L, 3L, 6L, 7L)), "PvP adds non-friendly player vehicles and other players' supports: " + ids);
  s.pvp = false; s.zones = List.of();
  ck(GaSupport.scan(W, me, 1, me.pos, s).isEmpty(), "no hostile marks: only orbit");

  // ---------------- before/after: orbit centre, AGM budget, pass accounting
  var p = new GaPilot(); p.support = s;
  s.before(p, 0); ck(p.memory.anchor != null && p.memory.anchor.x == 0 && p.memory.anchor.z == 0, "orbit centre pinned to the summon point");
  p.shotsAgm = 3; p.agm.rounds = 8; s.before(p, 0); ck(p.agm.rounds == 1, "AGM capped by the 4-round sortie budget");
  p.shotsAgm = 4; p.agm.rounds = 5; s.before(p, 0); ck(p.agm.rounds == 0, "AGM budget spent: no rounds");
  s.after(p);
  ck(s.callStrike(W, me, p, new Vec3(300, 64, 0), 0) == null && s.striking() && p.fixed != null && p.fixed.shipId == 2L, "call strike locks the enemy hull at the mark");
  ck(s.callStrike(W, me, p, new Vec3(300, 64, 0), 0) != null, "second call while striking refused");
  p.memory.passes++; s.after(p);
  ck(!s.striking() && s.callPasses() == 1 && p.fixed == null && p.target == null && s.takeReport() != null, "one pass after the call: fixed cleared, back to orbit, reported");
  ck(s.callStrike(W, me, p, new Vec3(1500, 64, 1500), 10) == null && p.fixed != null && p.fixed.point, "call on an empty spot strikes the point");
  s.before(p, 10 + GaSupport.STRIKE_GIVE_UP + 1);
  ck(!s.striking() && p.fixed == null && s.callPasses() == 1, "a call that never completes is dropped after 90 s");
  p.memory.passes += 3; s.after(p);
  ck(s.autoPasses() == 3 && !s.spent(), "autonomous passes counted separately");
  s.zones = List.of(new Vec3(300, 64, 0));
  ck(GaSupport.scan(W, me, 1, me.pos, s).isEmpty(), "autonomous budget spent: no more self-chosen targets");
  for (int i = 0; i < 2; i++) { s.callStrike(W, me, p, new Vec3(300, 64, 0), 20); p.memory.passes++; s.after(p); }
  ck(s.callPasses() == 3 && s.spent() && !s.canStrike(), "3 call + 3 autonomous passes: sortie spent");

  // ---------------- AirSupportOps: summon, pay, limits
  fresh();
  ServerPlayer al = new ServerPlayer("al", W, 0, 64, 0); al.inv.cheques = 50;
  ServerPlayer bo = new ServerPlayer("bo", W, 0, 64, 0); bo.inv.cheques = 50;
  ServerPlayer cy = new ServerPlayer("cy", W, 0, 64, 0); cy.inv.cheques = 50;
  String r1 = AirSupportOps.summonAs(al, 1234, 0, new Vec3(100, 64, 100), true);
  var so = AirSupportOps.ownedBy(al.getUUID());
  ck(r1.startsWith("§a") && so != null && al.inv.cheques == 30 && GaDriver.RES.contains(so.shipId) && IffRegistry.T.get(so.shipId) == 1234, "summon charges 20, reserves the hull and gives it the net IFF: " + r1);
  ck(AirSupportSpawn.teams.get(0).equals("team-al"), "spawned on the summoner's TAOV team");
  ck(AirSupportHulls.contains(so.shipId), "hull listed as a support aircraft for player air defence");
  ck(Math.abs(W.ships.get(W.ships.size() - 1) instanceof TestShip t ? t.pos.y - (64 + AirSupportOps.SPAWN_UP) : 1) < 1e-9, "spawned 300 m over the summon point (E8)");
  ck(AirSupportOps.summonAs(al, 1234, 0, new Vec3(100, 64, 100), true).contains("每人"), "one sortie per player");
  AirSupportOps.summonAs(bo, 1234, 1, new Vec3(200, 64, 100), true);
  ck(AirSupportOps.summonAs(cy, 1234, 2, new Vec3(300, 64, 100), true).contains("本网已有") && cy.inv.cheques == 50, "two sorties per net, third refused without charge");
  ck(AirSupportOps.summonAs(cy, 5555, 6, new Vec3(0, 64, 0), true).contains("没有这种") , "jh17-nuke / unknown type not offered (E1)");
  ck(AirSupportOps.summonAs(cy, 5555, 0, new Vec3(5000, 64, 0), true).contains("太远") && cy.inv.cheques == 50, "out of range refused");
  W.chunks = false; ck(AirSupportOps.summonAs(cy, 5555, 0, new Vec3(0, 64, 0), true).contains("区块") && cy.inv.cheques == 50, "unloaded summon point refused, no charge"); W.chunks = true;
  AirSupportSpawn.fail = "TAOV AI 池没有空位";
  String rf = AirSupportOps.summonAs(cy, 5555, 0, new Vec3(0, 64, 0), true);
  ck(rf.contains("没能起飞") && cy.inv.cheques == 50 && AirSupportLedger.get(W).open.size() == 2, "spawn failure refunds at once and settles its ledger line");
  AirSupportSpawn.fail = null;

  // ---------------- tick: take over, zones, reports, call strike
  tick();
  ck(so.state == AirSupportSortie.LOITER && GaDriver.supportOf(so.shipId) != null, "hull taken over as support and loitering");
  mark(1234, 21, 600, 600, RadioMarkSnap.AFF_HOSTILE); mark(1234, 22, 700, 700, RadioMarkSnap.AFF_FRIEND); mark(9999, 23, 800, 800, RadioMarkSnap.AFF_HOSTILE);
  tick();
  var g = GaDriver.supportOf(so.shipId);
  ck(g.zones.size() == 1 && g.zones.get(0).x == 600, "engagement zones = this net's hostile marks only");
  ck(g.exclude.contains(so.shipId) && g.exclude.size() == 2, "every support hull is excluded from targets");
  ship(900, 610, 610, "T72");
  ck(AirSupportOps.strikeAt(bo, 1234, new Vec3(600, 64, 600)).startsWith("§a"), "net member calls a strike");
  var bos = AirSupportOps.ownedBy(bo.getUUID());
  ck(GaDriver.supportOf(bos.shipId).striking() && !g.striking(), "caller's own sortie takes the call first");
  ck(AirSupportOps.strikeAt(cy, 4321, new Vec3(600, 64, 600)).contains("没有盘旋"), "another net cannot call our aircraft");
  var bp = GaDriver.pilotFor(bos.shipId); bp.memory.passes++; GaDriver.after(bos.shipId);
  tick();
  ck(bo.chat.stream().anyMatch(c -> c.contains("完成一轮")), "pass report reaches the caller/owner");
  ck(AirSupportLedger.get(W).open.get(bos.id).used, "ledger marks the sortie used after its first pass");

  // ---------------- end: time up, logout pro-rata, refunds once
  W.now = so.startTick + AirSupportOps.LOITER_TICKS / 2 - AirSupportOps.MAINT_EVERY;
  int before = al.inv.cheques;
  AirSupportOps.logout(al);
  ck(al.inv.cheques == before + 10 && W.purged.contains(so.shipId) && AirSupportOps.ownedBy(al.getUUID()) == null && IffRegistry.T.get(so.shipId) == null
     && !AirSupportHulls.contains(so.shipId), "logout at half time refunds 10 of 20, removes the hull, clears its IFF and its support listing");
  AirSupportOps.logout(al);
  ck(al.inv.cheques == before + 10, "refund paid once");
  W.now = bos.untilTick;
  int bb = bo.inv.cheques; tick();
  ck(AirSupportOps.ownedBy(bo.getUUID()) == null && bo.inv.cheques == bb && W.purged.contains(bos.shipId), "8 minutes up: returns home, no refund");
  ck(AirSupportOps.dismiss(cy).contains("没有"), "dismiss without a sortie");
  // passes spent early, then logout: refund = min(time left, passes left)
  AirSupportOps.summonAs(cy, 2468, 0, new Vec3(0, 64, 0), true); tick();
  var cys = AirSupportOps.ownedBy(cy.getUUID()); var cp = GaDriver.pilotFor(cys.shipId);
  for (int i = 0; i < 3; i++) { GaDriver.supportOf(cys.shipId).callStrike(W, VsPhysicsProbe.ship(W, cys.shipId), cp, new Vec3(900, 64, 900), W.now); cp.memory.passes++; GaDriver.after(cys.shipId); }
  W.now = cys.startTick + AirSupportOps.LOITER_TICKS / 10;
  int cb = cy.inv.cheques; AirSupportOps.logout(cy);
  ck(cy.inv.cheques == cb + 10, "3 of 6 passes flown early, logout refunds 10 (passes) not 18 (time): " + (cy.inv.cheques - cb));
  ck(new AirSupportSortie(1, UUID.randomUUID(), "x", W.dimension(), 1, "jh17", "default:jh17", "t", Vec3.ZERO, 20, 0, 9600).logoutRefund(4800, 6, 6) == 10
     && new AirSupportSortie(2, UUID.randomUUID(), "x", W.dimension(), 1, "jh17", "default:jh17", "t", Vec3.ZERO, 20, 0, 9600).logoutRefund(960, 0, 6) == 0, "refund rule = min(time share, pass share)");

  // ---------------- player air defence judges the support aircraft as a player's own aircraft (real rules)
  ck(!com.yourname.radaraddon.aps.CiwsUnknownVsRule.engage(true, false, false, 1234, 1234, false, 10), "same-net CIWS holds fire on our support aircraft");
  ck(com.yourname.radaraddon.aps.CiwsUnknownVsRule.engage(true, false, false, 5555, 1234, false, 10), "enemy-net CIWS with the unknown-VS switch on engages it");
  ck(!com.yourname.radaraddon.aps.CiwsUnknownVsRule.engage(false, false, false, 5555, 1234, false, 10), "switch off: no engagement (as for any player aircraft)");
  var sf = new com.yourname.radaraddon.ai.ship.ShipIffFacts(); sf.taovAi = false; sf.ownCode = 1234; sf.otherCode = 1234;
  ck(com.yourname.radaraddon.ai.ship.ShipIffRule.judge(sf) == com.yourname.radaraddon.ai.ship.ShipIffVerdict.FRIEND, "same-net player ship core: friend");
  sf.ownCode = 5555; sf.taovAlly = true;
  ck(com.yourname.radaraddon.ai.ship.ShipIffRule.judge(sf) == com.yourname.radaraddon.ai.ship.ShipIffVerdict.HOSTILE, "enemy-net player ship core: hostile despite the friendly TAOV board");

  // ---------------- lost hull, takeover failure
  fresh();
  ServerPlayer dd = new ServerPlayer("dd", W, 0, 64, 0); dd.inv.cheques = 40;
  AirSupportOps.summonAs(dd, 7777, 0, new Vec3(0, 64, 0), true);
  var ds = AirSupportOps.ownedBy(dd.getUUID());
  GaDriver.refuse = "船上没有 TAOV 飞控（ai_flight）";
  for (int i = 0; i < 12; i++) tick();
  ck(AirSupportOps.ownedBy(dd.getUUID()) == null && dd.inv.cheques == 40, "hull never taken over within 10 s: removed and fully refunded");
  GaDriver.refuse = null;
  AirSupportOps.summonAs(dd, 7777, 0, new Vec3(0, 64, 0), true); tick();
  var ds2 = AirSupportOps.ownedBy(dd.getUUID());
  W.ships.removeIf(o -> ((TestShip) o).id == ds2.shipId);
  int c2 = dd.inv.cheques; tick();
  ck(AirSupportOps.ownedBy(dd.getUUID()) == null && dd.inv.cheques == c2, "shot down: sortie over, no refund");

  // ---------------- restart refunds (E6)
  fresh();
  var led = AirSupportLedger.get(W);
  UUID u1 = UUID.nameUUIDFromBytes("e1".getBytes()), u2 = UUID.nameUUIDFromBytes("e2".getBytes());
  long l1 = led.take(u1, 20); long l2 = led.take(u2, 20); led.markUsed(l2);
  var back = AirSupportLedger.load(led.save(new net.minecraft.nbt.CompoundTag()));
  ck(back.open.size() == 2 && back.open.get(l2).used && !back.open.get(l1).used, "ledger save/load round-trip");
  W.storage.data.put(AirSupportLedger.NAME, back);
  AirSupportOps.started(srv);
  ServerPlayer e1 = new ServerPlayer("e1", W, 0, 64, 0), e2 = new ServerPlayer("e2", W, 0, 64, 0);
  AirSupportOps.login(e1); AirSupportOps.login(e2); AirSupportOps.login(e1);
  ck(e1.inv.cheques == 20 && e2.inv.cheques == 0 && back.open.isEmpty(), "restart: unused sortie refunded in full once at next login, used one not");

  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : FAIL) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS r6_wingman " + n + " assertions");
 }
}
'''


def sources(overrides=None):
    files = dict(S)
    for rel in REAL:
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    files[P + 'ai/tac/R6Probe.java'] = PROBE
    return files


def run(files):
    javac, java = jdk()
    with tempfile.TemporaryDirectory(prefix='r6-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        r = subprocess.run([java, '-ea', '-cp', d, 'com.yourname.radaraddon.ai.tac.R6Probe'], capture_output=True, text=True)
        err = '\n'.join(l for l in r.stderr.splitlines() if not l.startswith('Picked up'))
        return r.returncode, r.stdout + err


def mutate(rel, old, new):
    s = (SRC / rel).read_text(encoding='utf-8')
    assert old in s, (rel, old)
    return {rel: s.replace(old, new)}


def expect_fail(label, overrides, needle):
    code, out = run(sources(overrides))
    assert code == 1 and needle in out, (label, code, out[-3000:])
    print('EXPECTED FAILURE [' + label + ']: ' + needle)


def pin_existing_lines():
    """Every line GaPilot/GaDriver had before R6 is still there, or replaced by the same line plus a support clause."""
    for rel in ('ai/tac/GaPilot.java', 'ai/tac/GaDriver.java', 'ai/tac/GaSense.java', 'ai/tac/GaPlanner.java'):
        diff = subprocess.check_output(['git', 'diff', '-U0', BASE, '--', 'src/main/java/' + P + rel], cwd=ROOT).decode('utf-8')
        removed = [l[1:] for l in diff.splitlines() if l.startswith('-') and not l.startswith('---')]
        added = [l[1:] for l in diff.splitlines() if l.startswith('+') and not l.startswith('+++')]
        if rel in ('ai/tac/GaSense.java', 'ai/tac/GaPlanner.java'):
            assert not removed and not added, rel + ' must not change'
            continue
        for old in removed:
            ok = any(('support' in new or 'SUPPORT' in new) and _same_but_support(old, new) for new in added)
            assert ok, rel + ' changed a pre-R6 line: ' + old.strip()
        # added lines are new support members / clauses; a non-support pilot never reaches them (support == null, SUPPORT empty)
        assert any('support' in a or 'SUPPORT' in a for a in added), rel + ': expected support hooks'
    print('PIN OK: pre-R6 lines of GaPilot/GaDriver unchanged except added support clauses; GaSense/GaPlanner untouched')


def _same_but_support(old, new):
    o, n = old.strip(), new.strip()
    if n == o:
        return True
    # e.g. "... ADOPTED.contains(sid)) continue;" -> "... ADOPTED.contains(sid) || SUPPORT.contains(sid)) continue;"
    stripped = re.sub(r'\s*\|\|\s*(p\.support != null|SUPPORT\.contains\(sid\))', '', n)
    stripped = stripped.replace('support != null ? GaSupport.scan(l, ship, shipId, own, support) : ', '')
    return stripped == o


if __name__ == '__main__':
    code, out = run(sources())
    print(out.strip())
    assert code == 0, out
    pin_existing_lines()
    if '--quick' in sys.argv:
        sys.exit(0)
    gs = (SRC / 'ai/tac/GaSupport.java').read_text(encoding='utf-8')
    gs = gs.replace('\t\t\tif (!near(op, zones, radius)) continue;\n', '').replace('\t\treturn near(at, zones, radius);\n\t}', '\t\treturn true;\n\t}')
    expect_fail('scan ignores marks', {'ai/tac/GaSupport.java': gs}, 'autonomous scan = enemy AI')
    expect_fail('player vehicles allowed', mutate('ai/tac/GaSupport.java', '\t\tif (!aiHull && !pvp) return false;\n', ''), 'player vehicle not a target by default')
    expect_fail('fixed never cleared', mutate('ai/tac/GaSupport.java', '''				callPasses++;
				p.fixed = null;''', '''				callPasses++;'''), 'fixed cleared, back to orbit')
    expect_fail('no AGM budget', mutate('ai/tac/GaSupport.java', '\t\telse if (p.agm.rounds > left) p.agm.rounds = (int) left;\n', ''), 'AGM capped')
    expect_fail('logout full refund', mutate('radionet/AirSupportOps.java', 'int refund = s.state == AirSupportSortie.SPAWNING ? s.cost : s.logoutRefund(now, left, total);', 'int refund = s.cost;'), 'refunds 10 of 20')
    expect_fail('logout by time only', mutate('radionet/AirSupportSortie.java', 'return Math.min(byTime, cost * left / passesTotal);', 'return byTime;'), 'refunds 10 (passes) not 18')
    expect_fail('restart refunds used too', mutate('radionet/AirSupportLedger.java', 'if (!e.used && e.cost > 0) {', 'if (e.cost > 0) {'), 'used one not')
    ciws = (SRC / 'aps/CiwsVsTargeting.java').read_text(encoding='utf-8')
    i_sup = ciws.index('AirSupportHulls.contains(ship.id())'); i_side = ciws.index('TaovAllyIff.isPlayerSideAi(level, ship.id())')
    assert i_sup < i_side and '!AiCombatMass.isTaovAi(ownShipId) && com.yourname.radaraddon.radionet.AirSupportHulls.contains(ship.id()))\n            return unknownSnapshot(' in ciws, 'player CIWS must route support hulls to the player-vehicle rule before the player-side-AI exemption'
    shipiff = (SRC / 'ai/ship/ShipIff.java').read_text(encoding='utf-8')
    assert '&& !com.yourname.radaraddon.radionet.AirSupportHulls.contains(other);' in shipiff
    ecs = (SRC / 'ecs2/EcsAirContacts.java').read_text(encoding='utf-8'); gep = (SRC / 'campaign/CampaignGepardGun.java').read_text(encoding='utf-8')
    assert 'AirSupportHulls' not in ecs and 'AirSupportHulls' not in gep, 'ECS / campaign AA unchanged'
    print('CONTRACT OK: player CIWS and player ship cores judge support hulls as player aircraft; AI-owned CIWS, ECS, campaign AA unchanged')
    print('ALL r6_wingman checks done')
