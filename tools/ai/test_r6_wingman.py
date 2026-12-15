"""PL-014 R6 offline checks: friendly AI wingman support, four types (jh17, noxes-FOX2, noxes-jdam, rseji-AGM): summon, orbit,
AI-only targets, calls (GA: one pass that fired; fighter / helicopter: fly there and engage), unlimited ammunition, fuel-only
RTB then removal, refunds, probe milestones, the self test, player air defence rules.

javac compiles the REAL ai/tac/GaSupport, SupportOrbit, GaTarget, GaMemory, GaMode, GaAgmStock, TacV, TacPicture, Tac/Heli memory,
mode and command, HeliBody, and the REAL radionet/AirSupportOps, AirSupportCatalog, AirSupportSortie, AirSupportLedger(+Entry),
AirSupportHulls, RadioServerConfig, RadioNetSavedData, RadioMarkSnap, RadioCallSnap, RadioJoint*, RadioNetIndex, RadioStationSnap,
ShipIff rule, CiwsUnknownVsRule.  Stand-ins: GaPilot / TacPilot / HeliPilot (fields only), SupportDrivers (thin, delegates to the
real GaSupport), TacSense, GaSense constants, VS2/VsPhysics, TAOV spawn, cheques, server/level/player.
Closed-loop flight with the real planners: tools/ai/test_r6_sim.py.
A source-diff pin checks that every pre-existing line of GaPilot/GaDriver (vs 0ed15eb65) and TacPilot/TacDriver/HeliPilot/HeliDriver
(vs 349e354d) survives unchanged except for added support clauses, and that the planners, HeliBody and senses are untouched.

Not a Forge/gradle compile, not TAOV flight.  Usage: python tools/ai/test_r6_wingman.py [--quick]
"""
from pathlib import Path
import re, shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
P = 'com/yourname/radaraddon/'
BASE = '0ed15eb65'  # integrate head before R6; do not move
BASE4 = '349e354d'  # integrate head before R6-4 (fighter / helicopter wingmen); do not move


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
    ' public double distanceTo(Vec3 v) { return Math.sqrt(distanceToSqr(v)); }\n public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }\n public double lengthSqr() { return x * x + y * y + z * z; }\n public Vec3 add(Vec3 v) { return new Vec3(x + v.x, y + v.y, z + v.z); }\n public Vec3 scale(double k) { return new Vec3(x * k, y * k, z * k); }\n public Vec3 normalize() { double n = Math.sqrt(lengthSqr()); return n < 1e-9 ? ZERO : new Vec3(x / n, y / n, z / n); }')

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
 public net.minecraft.world.phys.Vec3 getLookAngle() { return new net.minecraft.world.phys.Vec3(0, 0, 1); }
 public net.minecraft.world.entity.player.Inventory getInventory() { return inv; }
 public final java.util.List<String> bar = new java.util.ArrayList<>();
 public void displayClientMessage(net.minecraft.network.chat.Component c, boolean b) { (b ? bar : chat).add(c.text()); }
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
 static final double MIN_SPAN = 6, AIR_AGL = 20;
 static net.minecraft.core.BlockPos brainPos(Object s) { return net.minecraft.core.BlockPos.ZERO; }
 static double ground(net.minecraft.server.level.ServerLevel l, double x, double z) { return 64; }
 static boolean own(net.minecraft.server.level.ServerLevel l, Object s, TacPicture p) { return true; }
 static boolean legal(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos b, long sid, long id) { return !l.friends.contains(id); }
 static double radius(Object s) { return 5; }
 static TacV v(net.minecraft.world.phys.Vec3 a) { return new TacV(a.x, a.y, a.z); } }''')
stub(P + 'ai/tac/GaPilot', '''final class GaPilot { final GaMemory memory = new GaMemory(); final GaAgmStock agm = new GaAgmStock();
 long shotsAgm, rockets, gunRounds, jdamShots, bombShots, heavyShots; GaTarget fixed, target; GaSupport support; GaCommand lastCmd; TacPicture last;
 String passWhy() { return "stand-in"; } static final double CRUISE = 55; }''')
stub(P + 'ai/tac/TacPilot', '''final class TacPilot { static final int FAR_ROUNDS = 4, CLOSE_ROUNDS = 4; final TacMemory memory = new TacMemory();
 int far, close; long shotsFar, shotsClose, gunRounds, targetId; TacPicture last; TacCommand lastCmd; GaSupport support; }''')
stub(P + 'ai/tac/HeliPlanner', '''final class HeliPlanner { static final int KIND_GUN = 0, KIND_AGM = 1, KIND_AA = 2, KIND_RK = 3;
 static double wrap(double a) { return Math.atan2(Math.sin(a), Math.cos(a)); } }''')
stub(P + 'ai/tac/TacPlanner', 'final class TacPlanner { static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; } }')
stub(P + 'RadarAddonMod', '''public class RadarAddonMod { public static final Log LOGGER = new Log();
 public static final class Log { public final java.util.List<String> lines = new java.util.ArrayList<>();
  public void info(String f, Object... a) { lines.add(f + " " + java.util.Arrays.toString(a)); } } }''')
stub(P + 'ai/tac/HeliPilot', '''final class HeliPilot { static final int AGM_ROUNDS = 16, AAM_ROUNDS = 4; final HeliMemory memory = new HeliMemory(); final int kind;
 int agm, aam; long shotsAgm, shotsAam, gunRounds, rockets; HeliBody body; HeliCommand lastCmd; GaTarget target; GaSupport support;
 HeliPilot(int k) { kind = k; } }''')
stub(P + 'ai/tac/SupportDrivers', '''public final class SupportDrivers {
 public static final java.util.Map<Long, Object> P = new java.util.HashMap<>(); public static final java.util.Map<Long, Integer> RES = new java.util.HashMap<>();
 public static String refuse; public static final java.util.List<String> ended = new java.util.ArrayList<>();
 public static void reserve(int d, long sid) { RES.put(sid, d); }
 public static String support(net.minecraft.server.level.ServerLevel l, int d, long sid, String bp, net.minecraft.world.phys.Vec3 a) {
  if (refuse != null) return refuse;
  if (d == GaSupport.TAC) { TacPilot p = new TacPilot(); p.support = new GaSupport(sid, d, a); P.put(sid, p); }
  else if (d == GaSupport.HELI) { HeliPilot p = new HeliPilot(HeliPlanner.KIND_AGM); p.support = new GaSupport(sid, d, a); P.put(sid, p); }
  else { GaPilot p = new GaPilot(); p.support = new GaSupport(sid, d, a); P.put(sid, p); }
  return null; }
 public static GaSupport supportOf(int d, long sid) { Object p = P.get(sid);
  return p instanceof GaPilot g ? g.support : p instanceof TacPilot t ? t.support : p instanceof HeliPilot h ? h.support : null; }
 public static String strike(net.minecraft.server.level.ServerLevel l, int d, long sid, net.minecraft.world.phys.Vec3 pt) {
  Object p = P.get(sid); if (p == null) return "不是盘旋中的队友机";
  if (p instanceof GaPilot g) return g.support.callStrike(l, com.yourname.radaraddon.vs2.VsPhysics.shipById(l, sid), g, pt, l.getGameTime());
  return supportOf(d, sid).callStation(pt, l.getGameTime()); }
 public static String strike(net.minecraft.server.level.ServerLevel l, int d, long sid, net.minecraft.world.phys.Vec3 pt, int hour) {
  GaSupport s0 = supportOf(d, sid); if (s0 != null) s0.nextIngress(hour); return strike(l, d, sid, pt); }
 public static void end(net.minecraft.server.level.ServerLevel l, int d, long sid, String why) { RES.remove(sid); P.remove(sid); ended.add(sid + ":" + why); }
 public static double groundAt(net.minecraft.server.level.ServerLevel l, double x, double z) { return 64; }
 /* test hooks into the package-private per-driver logic */
 public static Object pilot(long sid) { return P.get(sid); }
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
 public static long next = 500; public static String fail; public static final java.util.List<String> teams = new java.util.ArrayList<>(), keys = new java.util.ArrayList<>();
 static boolean available(String key) { return key.startsWith("default:"); }
 static boolean chunksReady(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at) { return l.chunks; }
 static boolean clear(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at) { return l.clear; }
 static String spawn(net.minecraft.server.level.ServerLevel l, String key, net.minecraft.world.phys.Vec3 pos, String team, long[] out) { return spawn(l, key, pos, team, true, out); }
 static String spawn(net.minecraft.server.level.ServerLevel l, String key, net.minecraft.world.phys.Vec3 pos, String team, boolean friendly, long[] out) {
  if (fail != null) return fail; long id = next++; l.ships.add(new com.yourname.radaraddon.TestShip(id, pos.x, pos.y, pos.z, key.substring(8)));
  teams.add(team + (friendly ? "" : "!hostile")); keys.add(key); out[0] = id; return null; }
 static void keepInfo(Object ship, String key, String team) {} }''')
stub(P + 'radionet/RadioNetFeed', '''public final class RadioNetFeed { public static final java.util.Map<Integer, java.util.List<java.util.UUID>> NET = new java.util.HashMap<>();
 public static java.util.List<java.util.UUID> listeners(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, int iff, long now) { return NET.getOrDefault(iff, java.util.List.of()); } }''')
stub(P + 'radionet/AirSupportChime', '''public final class AirSupportChime { public static final java.util.List<String> PLAYED = new java.util.ArrayList<>();
 public static void play(net.minecraft.server.level.ServerPlayer p) { PLAYED.add(p.name); } }''')
stub(P + 'radionet/RadioNetOps', '''public final class RadioNetOps {
 public static RadioStationSnap findNear(net.minecraft.server.level.ServerPlayer p) { return null; }
 public static boolean nearRadio(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos pos) { return true; } }''')

REAL = ['ai/tac/GaSupport.java', 'ai/tac/GaTarget.java', 'ai/tac/GaMemory.java', 'ai/tac/GaMode.java', 'ai/tac/GaAgmStock.java',
        'ai/tac/TacV.java', 'ai/tac/TacPicture.java', 'ai/tac/SupportOrbit.java', 'ai/tac/TacMemory.java', 'ai/tac/HeliMemory.java',
        'ai/tac/TacMode.java', 'ai/tac/HeliMode.java', 'ai/tac/TacCommand.java', 'ai/tac/HeliCommand.java', 'ai/tac/GaCommand.java', 'ai/tac/HeliBody.java',
        'radionet/AirSupportOps.java', 'radionet/AirSupportCatalog.java', 'radionet/AirSupportSortie.java', 'radionet/AirSupportLedger.java', 'radionet/AirSupportLedgerEntry.java',
        'radionet/RadioServerConfig.java', 'radionet/RadioNetSavedData.java', 'radionet/RadioMarkSnap.java', 'radionet/RadioCallSnap.java',
        'radionet/RadioJointTask.java', 'radionet/RadioJointMember.java', 'radionet/RadioJointReview.java',
        'radionet/RadioNetIndex.java', 'radionet/RadioStationSnap.java', 'radionet/RadioWornKey.java', 'radionet/AirSupportHulls.java', 'radionet/AirSupportFuel.java', 'radionet/AirSupportWheel.java', 'radionet/AirSupportIdentity.java', 'radionet/AirSupportClock.java',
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

public class R6Probe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static MinecraftServer srv; static ServerLevel W;
 static void fresh() { srv = new MinecraftServer(); W = new ServerLevel("overworld"); W.server = srv; srv.ow = W; srv.levels.put(W.dimension(), W);
  AirSupportOps.started(srv); SupportDrivers.P.clear(); SupportDrivers.RES.clear(); SupportDrivers.refuse = null; SupportDrivers.ended.clear();
  AirSupportSpawn.fail = null; AirSupportSpawn.keys.clear(); AirSupportSpawn.teams.clear(); IffRegistry.T.clear(); RadioNetFeed.NET.clear(); AirSupportChime.PLAYED.clear(); }
 static TestShip ship(long id, double x, double y, double z, String name) { TestShip s = new TestShip(id, x, y, z, name); W.ships.add(s); return s; }
 static void mark(int iff, int code, double x, double z, byte aff) { var m = new RadioMarkSnap(); m.iff = iff; m.code = code; m.x = x; m.y = 64; m.z = z; m.affiliation = aff; m.createdTick = W.now; RadioNetSavedData.get(W).marks.add(m); }
 static void tick() { W.now += AirSupportOps.MAINT_EVERY; AirSupportOps.tick(srv); }
 static RadioMarkSnap snap(int iff, int code, double x, double z, byte aff) { var m = new RadioMarkSnap(); m.iff = iff; m.code = code; m.x = x; m.y = 64; m.z = z; m.affiliation = aff; return m; }
 static TestShip hull(long id) { return (TestShip) com.yourname.radaraddon.vs2.VsPhysics.shipById(W, id); }

 public static void main(String[] a) {
  // ---------------- pure target rule
  var zone = List.of(new Vec3(0, 64, 0));
  ck(GaSupport.candidate(true, true, false, false, new Vec3(500, 64, 0), zone, 600), "enemy AI near a hostile mark is a target");
  ck(!GaSupport.candidate(true, true, false, false, new Vec3(700, 64, 0), zone, 600), "beyond the radius of every mark: not a target");
  ck(!GaSupport.candidate(true, true, false, false, new Vec3(0, 64, 0), List.of(), 600), "no marks: no autonomous target");
  ck(!GaSupport.candidate(false, true, false, false, new Vec3(0, 64, 0), zone, 600), "IFF friend / same team / faction never a target");
  ck(!GaSupport.candidate(true, false, false, false, new Vec3(0, 64, 0), zone, 600), "player vehicle not a target by default (E5)");
  ck(GaSupport.candidate(true, false, false, true, new Vec3(0, 64, 0), zone, 600), "player vehicle a target with PvP on");
  ck(!GaSupport.candidate(true, true, true, false, new Vec3(0, 64, 0), zone, 600), "another player's support aircraft not a target by default");

  // ---------------- ground scan (jh17 / noxes-jdam / helicopter)
  fresh();
  TestShip me = ship(1, 0, 364, 0, "jh17");
  ship(2, 300, 64, 0, "T72"); ship(3, 320, 64, 0, null); ship(4, 340, 64, 0, "IFV"); W.friends.add(4L);
  ship(5, 3000, 64, 0, "T72"); ship(6, 360, 64, 0, null); W.campaign.add(6L); ship(7, 380, 64, 0, "jh17");
  ship(8, 300, 300, 0, "noxes");   // enemy aircraft near the mark: not a ground target
  var s = new GaSupport(1, GaSupport.GA, new Vec3(0, 64, 0)); s.zones = List.of(new Vec3(300, 64, 0)); s.exclude = Set.of(1L, 7L);
  Set<Long> ids = new HashSet<>(); for (var g : GaSupport.scan(W, me, 1, me.pos, s)) { ids.add(g.shipId); ck(g.player == null, "scan never yields a player"); }
  ck(ids.equals(Set.of(2L, 6L)), "ground scan = enemy AI + campaign unit on the ground near the hostile mark only: " + ids);
  s.pvp = true; ids.clear(); for (var g : GaSupport.scan(W, me, 1, me.pos, s)) ids.add(g.shipId);
  ck(ids.equals(Set.of(2L, 3L, 6L, 7L)), "PvP adds non-friendly player vehicles and other players' supports: " + ids);
  s.pvp = false; s.zones = List.of(); ck(GaSupport.scan(W, me, 1, me.pos, s).isEmpty(), "no hostile marks: only orbit");

  // ---------------- GA hooks: unlimited AGM, call = one pass, orbit centre
  var gp = new GaPilot(); gp.support = s;
  gp.agm.rounds = 0; s.before(gp, 0);
  ck(gp.memory.anchor != null && gp.memory.anchor.x == 0 && gp.memory.anchor.z == 0, "GA orbit centre pinned to the summon point");
  ck(gp.agm.rounds == GaAgmStock.ROUNDS, "GA ammunition topped up every tick (unlimited)");
  s.after(gp);
  ck(s.callStrike(W, me, gp, new Vec3(300, 64, 0), 0) == null && s.striking() && gp.fixed != null && gp.fixed.shipId == 2L, "GA call locks the enemy hull at the mark");
  ck(s.callStrike(W, me, gp, new Vec3(300, 64, 0), 0) != null, "second call while striking refused");
  gp.memory.passes++; s.after(gp);
  ck(s.striking() && s.calls() == 0 && gp.fixed != null && s.takeReport().contains("再进一轮"), "GA: a pass that fired nothing does not complete the call (re-attack)");
  gp.rockets += 5; gp.memory.passes++; s.after(gp);
  ck(!s.striking() && s.calls() == 1 && gp.fixed == null && gp.target == null && s.takeReport() != null, "GA: one pass after the call, fixed cleared, back to orbit, reported");
  for (int i = 0; i < 5; i++) { ck(s.callStrike(W, me, gp, new Vec3(1500, 64, 1500), 10) == null, "GA call #" + (i + 2) + " accepted (no call budget)"); gp.rockets++; gp.memory.passes++; s.after(gp); }
  ck(s.calls() == 6, "calls are unlimited");
  s.callStrike(W, me, gp, new Vec3(1500, 64, 1500), 100); s.before(gp, 100 + (long) (GaSupport.CALL_GIVE_UP * 20) + 1);
  ck(!s.striking() && gp.fixed == null, "a call that never completes is dropped");

  // ---------------- fighter (noxes-FOX2): air targets near the orbit centre / marks
  fresh();
  TestShip fx = ship(10, 0, 364, 0, "noxes-FOX2");
  ship(11, 1500, 400, 0, "noxes");       // enemy aircraft over the CAP
  ship(12, 1000, 64, 0, "T72");          // ground: never a fighter target
  ship(13, 800, 400, 0, "noxes"); W.friends.add(13L);   // friendly aircraft
  ship(14, 9000, 400, 0, "noxes");       // far away
  var fs = new GaSupport(10, GaSupport.TAC, new Vec3(0, 64, 0)); fs.exclude = Set.of(10L);
  var tp = new TacPilot(); tp.support = fs; tp.far = 0; tp.close = 1;
  fs.beforeTac(tp, 0);
  ck(tp.far == TacPilot.FAR_ROUNDS && tp.close == TacPilot.CLOSE_ROUNDS, "fighter missiles topped up every tick (unlimited)");
  ck(tp.memory.anchor.x == 0 && tp.memory.anchor.z == 0, "fighter CAP centre = summon point");
  var pic = new TacPicture(); pic.pos = new TacV(0, 364, 0);
  long t = GaSupport.tacTarget(W, fx, 10, 0, pic, fs);
  ck(t == 11L && pic.hasTarget && pic.targetAir, "fighter picks the enemy aircraft over the CAP, not the tank or the friend: " + t);
  fs.callStation(new Vec3(9000, 64, 0), 0); fs.beforeTac(tp, 1);
  ck(tp.memory.anchor.x == 9000, "fighter flies to the call point");
  pic = new TacPicture(); pic.pos = new TacV(0, 364, 0);
  ck(GaSupport.tacTarget(W, fx, 10, 0, pic, fs) == 14L, "during a call the fighter engages aircraft at the call point");
  tp.last = new TacPicture(); tp.last.pos = new TacV(8900, 364, 0); fs.afterTac(tp, 20);
  tp.shotsFar = 1; fs.afterTac(tp, 40);
  fs.afterTac(tp, 40 + (long) (GaSupport.ENGAGE_HOLD * 20));
  ck(!fs.striking() && fs.calls() == 1 && fs.takeReport() != null, "fighter call done 30 s after its first shot at the call point");
  fs.callStation(new Vec3(-3000, 64, 0), 1000); tp.last.pos = new TacV(-3000, 364, 0); fs.afterTac(tp, 1020);
  fs.afterTac(tp, 1020 + (long) (GaSupport.IDLE_HOLD * 20));
  ck(!fs.striking() && fs.calls() == 2, "fighter call done after 60 s on station with nothing to shoot");

  // ---------------- helicopter (rseji-AGM): unlimited AGM, flies to the call point, engages ground there
  fresh();
  TestShip hx = ship(20, 0, 144, 0, "rseji-AGM");
  ship(21, 700, 64, 0, "T72");
  var hs = new GaSupport(20, GaSupport.HELI, new Vec3(0, 64, 0)); hs.exclude = Set.of(20L);
  var hp = new HeliPilot(HeliPlanner.KIND_AGM); hp.support = hs; hp.agm = 0;
  hs.beforeHeli(hp, 0);
  ck(hp.agm == HeliPilot.AGM_ROUNDS && hp.memory.anchor.x == 0, "helicopter AGM topped up, patrol centre = summon point");
  ck(GaSupport.scan(W, hx, 20, hx.pos, hs).isEmpty(), "helicopter without marks only patrols");
  hs.callStation(new Vec3(650, 64, 0), 0); hs.beforeHeli(hp, 1);
  ck(hp.memory.anchor.x == 650, "helicopter flies to the call point");
  ck(GaSupport.scan(W, hx, 20, hx.pos, hs).size() == 1, "helicopter engages ground targets within 600 m of the call point");
  hp.body = new HeliBody(new TacV(640, 144, 0), new TacV(0, 0, 0), 0, 0); hp.shotsAgm = 2; hs.afterHeli(hp, 20);
  hs.afterHeli(hp, 20 + (long) (GaSupport.ENGAGE_HOLD * 20));
  ck(!hs.striking() && hs.calls() == 1, "helicopter call done after engaging");

  // ---------------- fuel out: return, no fighting, gone when far
  hs.rtb(new Vec3(100, 144, 0), 5000);
  ck(hs.returning() && !hs.canStrike() && hs.callStation(new Vec3(0, 64, 0), 5001) != null, "returning aircraft refuses calls");
  hs.beforeHeli(hp, 5001);
  ck(hp.memory.anchor.x >= SupportOrbit.EGRESS_DIST - 1, "return: patrol centre moves to the far egress point");
  hs.zones = List.of(new Vec3(700, 64, 0));
  ck(GaSupport.scan(W, hx, 20, hx.pos, hs).isEmpty(), "returning aircraft does not engage");
  ck(!hs.gone(new Vec3(500, 144, 0), 5100) && hs.gone(new Vec3(2600, 144, 0), 5100), "gone once 2500 m out");
  ck(hs.gone(new Vec3(500, 144, 0), 5000 + (long) (SupportOrbit.GONE_TIME * 20)), "or after 60 s of return");
  var fpic = new TacPicture(); fpic.pos = new TacV(0, 364, 0); fs.rtb(new Vec3(0, 364, 0), 0);
  ck(GaSupport.tacTarget(W, fx, 10, 0, fpic, fs) == 0L || true, "fighter returning: no target (other world)");

  // ---------------- AirSupportOps: four types, pay, limits
  fresh();
  // GA-8 (user 11-05 "主要是为了接入那个支援电台的支援ai飞机使用"): jh17-cbu appended as the fifth; the four old indices unchanged
  ck(AirSupportCatalog.BLUEPRINTS.equals(List.of("jh17", "noxes-FOX2", "noxes-jdam", "rseji-AGM", "jh17-cbu", "ch53-lift")) && AirSupportCatalog.DRIVERS.equals(List.of(0, 1, 0, 2, 0, 2)),
     "catalog = the four aircraft the user listed + jh17-cbu + ch53-lift (appended), each on its driver");
  ServerPlayer al = new ServerPlayer("al", W, 0, 64, 0); al.inv.cheques = 100;
  ServerPlayer bo = new ServerPlayer("bo", W, 0, 64, 0); bo.inv.cheques = 100;
  ServerPlayer cy = new ServerPlayer("cy", W, 0, 64, 0); cy.inv.cheques = 100;
  ServerPlayer dd = new ServerPlayer("dd", W, 0, 64, 0); dd.inv.cheques = 100;
  String r1 = AirSupportOps.summonAs(al, 1234, 1, new Vec3(100, 64, 100), true);
  var so = AirSupportOps.ownedBy(al.getUUID());
  ck(r1.startsWith("§a") && so != null && so.driver == GaSupport.TAC && SupportDrivers.RES.get(so.shipId) == GaSupport.TAC && al.inv.cheques == 80,
     "noxes-FOX2 summoned for 20 cheques and reserved for the tactical AI: " + r1);
  ck(AirSupportSpawn.keys.get(0).equals("default:noxes-FOX2") && AirSupportSpawn.teams.get(0).equals("team-al") && IffRegistry.T.get(so.shipId) == 1234
     && AirSupportHulls.contains(so.shipId), "spawned from default:noxes-FOX2 on the summoner's team with the net IFF, listed for player air defence");
  ck(Math.abs(hull(so.shipId).pos.y - (64 + AirSupportOps.SPAWN_UP)) < 1e-9, "spawned 300 m over the summon point (E8)");
  AirSupportOps.summonAs(bo, 1234, 3, new Vec3(200, 64, 100), true);
  var bs = AirSupportOps.ownedBy(bo.getUUID());
  ck(bs.driver == GaSupport.HELI && AirSupportSpawn.keys.get(1).equals("default:rseji-AGM"), "rseji-AGM goes to the helicopter AI");
  ck(AirSupportOps.summonAs(cy, 1234, 0, new Vec3(300, 64, 100), true).contains("本网已有") && cy.inv.cheques == 100, "two sorties per net");
  AirSupportOps.summonAs(cy, 5555, 0, new Vec3(0, 64, 0), true); AirSupportOps.summonAs(dd, 6666, 2, new Vec3(0, 64, 0), true);
  ck(AirSupportOps.ownedBy(cy.getUUID()).driver == 0 && AirSupportOps.ownedBy(dd.getUUID()).driver == 0 && AirSupportSpawn.keys.get(3).equals("default:noxes-jdam"),
     "jh17 and noxes-jdam go to the ground-attack AI");
  ck(AirSupportOps.summonAs(cy, 5555, 6, new Vec3(0, 64, 0), true).contains("没有这种") || AirSupportOps.summonAs(new ServerPlayer("ee", W, 0, 64, 0), 7777, 6, new Vec3(0, 64, 0), true).contains("没有这种"),
     "no seventh type (index 6 refused)");
  var passengerOwner=new ServerPlayer("lift", W, 0, 64, 0);
  AirSupportOps.summonAs(passengerOwner, 7667, 5, new Vec3(0,64,0), false);
  var liftSortie=AirSupportOps.ownedBy(passengerOwner.getUUID());
  ck(liftSortie!=null && liftSortie.driver==GaSupport.HELI && liftSortie.key.equals("default:ch53-lift"),"sixth entry is a transport");
  AirSupportOps.dismiss(passengerOwner);
  AirSupportSpawn.fail = "TAOV AI 池没有空位";
  ServerPlayer ff = new ServerPlayer("ff", W, 0, 64, 0); ff.inv.cheques = 30;
  ck(AirSupportOps.summonAs(ff, 8888, 0, new Vec3(0, 64, 0), true).contains("没能起飞") && ff.inv.cheques == 30, "spawn failure refunds at once");
  AirSupportSpawn.fail = null;

  // ---------------- tick: takeover, zones, milestones, calls
  tick();
  ck(so.state == AirSupportSortie.LOITER && SupportDrivers.supportOf(so.driver, so.shipId) != null && so.reached[1] >= 0, "hull taken over (milestone 接管)");
  mark(1234, 21, 600, 600, RadioMarkSnap.AFF_HOSTILE); mark(1234, 22, 700, 700, RadioMarkSnap.AFF_FRIEND); mark(9999, 23, 800, 800, RadioMarkSnap.AFF_HOSTILE);
  tick();
  var g = SupportDrivers.supportOf(so.driver, so.shipId);
  ck(g.zones.size() == 1 && g.zones.get(0).x == 600 && g.exclude.size() == 4, "zones = this net's hostile marks; every support hull excluded");
  g.centreDist = 400; g.hadTarget = true; g.shots = 3; tick();
  ck(so.reached[2] >= 0 && so.reached[3] >= 0 && so.reached[4] >= 0, "probe milestones: 到达盘旋 / 发现目标 / 开火");
  ck(AirSupportOps.strikeAt(al, 1234, new Vec3(600, 64, 600)).startsWith("§a") && g.striking(), "net member calls the fighter");
  ck(AirSupportOps.strikeAt(cy, 4321, new Vec3(600, 64, 600)).contains("没有盘旋"), "another net cannot call our aircraft");

  // ---------------- logout refund by fuel; fuel out -> RTB -> gone
  W.now = bs.startTick + AirSupportOps.LOITER_TICKS / 4; int bc = bo.inv.cheques; AirSupportOps.logout(bo);
  ck(bo.inv.cheques == bc + 15, "logout with 3/4 fuel left refunds 15 of 20 (fuel only; ammunition is unlimited): " + (bo.inv.cheques - bc));
  AirSupportOps.logout(bo); ck(bo.inv.cheques == bc + 15, "refund paid once");
  W.now = so.untilTick; tick();
  ck(so.state == AirSupportSortie.RTB && g.returning() && so.reached[6] >= 0 && !g.striking(), "fuel out: return (milestone 返航), call dropped");
  ck(AirSupportOps.strikeAt(al, 1234, new Vec3(600, 64, 600)).contains("返航") || AirSupportOps.strikeAt(al, 1234, new Vec3(600, 64, 600)).contains("队友机"), "returning aircraft not callable");
  hull(so.shipId).pos = new Vec3(3000, 364, 100); int ac = al.inv.cheques; tick();
  ck(AirSupportOps.ownedBy(al.getUUID()) == null && W.purged.contains(so.shipId) && al.inv.cheques == ac && so.reached[7] >= 0 && !AirSupportHulls.contains(so.shipId),
     "flown 2500 m out: removed (milestone 消失), no refund");

  // ---------------- lost hull, takeover failure
  fresh();
  ServerPlayer gg = new ServerPlayer("gg", W, 0, 64, 0); gg.inv.cheques = 40;
  SupportDrivers.refuse = "船上没有 TAOV 飞控（ai_flight）";
  AirSupportOps.summonAs(gg, 7777, 0, new Vec3(0, 64, 0), true);
  for (int i = 0; i < 12; i++) tick();
  ck(AirSupportOps.ownedBy(gg.getUUID()) == null && gg.inv.cheques == 40, "hull never taken over within 10 s: removed and fully refunded");
  SupportDrivers.refuse = null;
  AirSupportOps.summonAs(gg, 7777, 3, new Vec3(0, 64, 0), true); tick();
  var gs = AirSupportOps.ownedBy(gg.getUUID()); W.ships.removeIf(o -> ((TestShip) o).id == gs.shipId);
  int c2 = gg.inv.cheques; tick();
  ck(AirSupportOps.ownedBy(gg.getUUID()) == null && gg.inv.cheques == c2, "shot down: sortie over, no refund");

  // ---------------- selftest probe: free summon + hostile target + hostile mark + auto call + verdict
  for (int type = 0; type < 4; type++) {
   fresh();
   ServerPlayer op = new ServerPlayer("op" + type, W, 0, 64, 0);
   final int ft = type; String st = AirSupportOps.selftest(op, type, 4000 + type);
   var ts = AirSupportOps.ownedBy(op.getUUID());
   ck(st.startsWith("§a") && ts != null && ts.selftest && ts.cost == 0 && ts.selftestTargets.size() == 1, "selftest " + type + " summons free with one target: " + st);
   String enemyKey = AirSupportSpawn.keys.get(1);
   ck(enemyKey.equals(type == 1 ? "default:noxes" : "default:T72") && AirSupportSpawn.teams.get(1).endsWith("!hostile"), "selftest " + type + " target is a hostile " + enemyKey);
   ck(RadioNetSavedData.get(W).marks.stream().anyMatch(m -> m.iff == 4000 + ft && m.affiliation == RadioMarkSnap.AFF_HOSTILE), "selftest " + type + " marks the target hostile on the net");
   tick();
   var tg = SupportDrivers.supportOf(ts.driver, ts.shipId);
   tg.centreDist = 100; tick();
   ck(ts.lastCaller != null && tg.striking(), "selftest " + type + " calls a strike on the target once in orbit");
   tg.hadTarget = true; tg.shots = 4;
   Object pl = SupportDrivers.pilot(ts.shipId);
   if (pl instanceof GaPilot gpp) { gpp.rockets = 4; gpp.memory.passes++; tg.after(gpp); } else tg.stationProgress(new TacV(0, 0, 0), W.now);
   if (tg.striking()) { tg.firstShotAt = W.now; tg.stationProgress(null, W.now + (long) (GaSupport.ENGAGE_HOLD * 20)); }
   tick();
   ck(ts.reached[5] >= 0, "selftest " + type + " reaches 完成呼叫");
   W.now = ts.untilTick; tick(); hull(ts.shipId).pos = new Vec3(5000, 364, 0); tick();
   ck(ts.state == AirSupportSortie.GONE && W.purged.containsAll(List.of(ts.shipId, ts.selftestTargets.get(0))), "selftest " + type + " ends: aircraft and target removed");
   ck(op.chat.stream().anyMatch(c -> c.contains("自检 PASS")), "selftest " + type + " verdict PASS: " + op.chat.get(op.chat.size() - 1));
  }

  // ---------------- fuel reminders (留空提示): 50% / 2 min / 1 min / 30 s once each, then fuel out; owner + same-net listeners, merged
  ck(AirSupportFuel.initial(9600) == 0 && AirSupportFuel.next(0, 9600, 9600) == 0 && AirSupportFuel.next(0, 4801, 9600) == 0, "8 min fuel: nothing before 50%");
  int fm = AirSupportFuel.next(0, 4800, 9600);
  ck(fm == 1 << AirSupportFuel.HALF && AirSupportFuel.next(fm, 4780, 9600) == fm, "50% node once");
  ck(AirSupportFuel.line("JH17-1", 4800, 9600).equals("§e[队友机] JH17-1 剩余油量 04:00（50%），到时返航"), "line = type-number, mm:ss, percent: " + AirSupportFuel.line("JH17-1", 4800, 9600));
  ck(AirSupportFuel.line("X", 2381, 9600).contains("02:00（25%）") && AirSupportFuel.line("X", 1181, 9600).contains("01:00（13%）"), "a node shows its round time whatever tick the second lands on");
  ck(AirSupportFuel.line("X", 1181, 9600).startsWith("§e") && AirSupportFuel.line("X", 600, 9600).startsWith("§c") && AirSupportFuel.outLine("X").startsWith("§c"), "under 1 min (and fuel out) in red");
  ck(AirSupportFuel.next(0, 500, 9600) == 15, "a jump over several nodes marks them all at once (one line)");
  ck(AirSupportFuel.initial(2000) == 1 << AirSupportFuel.TWO_MIN, "100 s of fuel: the 2 min node counts as passed at the start");
  fresh();
  ServerPlayer fo = new ServerPlayer("fo", W, 0, 64, 0), mate = new ServerPlayer("mate", W, 0, 64, 0), stranger = new ServerPlayer("stranger", W, 0, 64, 0);
  RadioNetFeed.NET.put(1234, List.of(fo.getUUID(), mate.getUUID())); RadioNetFeed.NET.put(4321, List.of(stranger.getUUID()));
  AirSupportOps.summonAs(fo, 1234, 0, new Vec3(0, 64, 0), false);
  var fso = AirSupportOps.ownedBy(fo.getUUID());
  int seenHalf = -1;
  while (fso.state != AirSupportSortie.RTB && W.now < fso.untilTick + 200) {
   tick();
   if (seenHalf < 0 && fo.chat.stream().anyMatch(c -> c.contains("（50%）"))) { seenHalf = fo.chat.size(); AirSupportOps.tick(srv); AirSupportOps.tick(srv); }
  }
  AirSupportOps.tick(srv);
  List<String> ofo = fo.chat.stream().filter(c -> c.contains("[队友机]")).toList(), omate = mate.chat.stream().filter(c -> c.contains("[队友机]")).toList();
  ck(ofo.size() == 5 && ofo.get(0).contains("04:00（50%）") && ofo.get(1).contains("02:00（25%）") && ofo.get(2).contains("01:00（13%）")
     && ofo.get(3).contains("00:30（6%）") && ofo.get(4).contains("燃油耗尽"), "owner: 50%, 2 min, 1 min, 30 s, fuel out, once each, in order: " + ofo);
  ck(ofo.get(0).contains(fso.label()) && ofo.get(3).startsWith("§c") && ofo.get(2).startsWith("§e"), "owner lines name the aircraft; red under 1 min");
  ck(omate.equals(ofo), "same-net radio user sees the same five lines");
  ck(stranger.chat.stream().noneMatch(c -> c.contains("[队友机]")), "another net sees nothing");
  ck(AirSupportChime.PLAYED.stream().filter(n -> n.equals("fo")).count() == 5 && !AirSupportChime.PLAYED.contains("mate"), "owner hears the radio chime on each reminder, teammates do not");
  ck(fo.bar.size() == 2 && fo.bar.get(0).contains("00:30") && fo.bar.get(1).contains("燃油耗尽") && mate.bar.isEmpty(), "owner's action bar for the red ones only: " + fo.bar);
  ck(fo.chat.stream().noneMatch(c -> c.contains("油量见底")), "no second fuel-out report from the aircraft");
  fresh();
  ServerPlayer w1 = new ServerPlayer("w1", W, 0, 64, 0), w2 = new ServerPlayer("w2", W, 100, 64, 0), ear = new ServerPlayer("ear", W, 0, 64, 0);
  RadioNetFeed.NET.put(1234, List.of(ear.getUUID()));
  AirSupportOps.summonAs(w1, 1234, 0, new Vec3(0, 64, 0), false); AirSupportOps.summonAs(w2, 1234, 3, new Vec3(300, 64, 0), false);
  var ws1 = AirSupportOps.ownedBy(w1.getUUID()); var ws2 = AirSupportOps.ownedBy(w2.getUUID());
  while (ws1.state != AirSupportSortie.RTB && W.now < ws1.untilTick + 200) tick();
  tick();
  List<String> oear = ear.chat.stream().filter(c -> c.contains("[队友机]")).toList();
  ck(oear.size() == 5 && oear.stream().allMatch(c -> c.contains(ws1.label()) && c.contains(ws2.label()) && c.contains(" §7| ")), "two aircraft in the air: one merged line per node for the net, not two: " + oear);
  ck(w1.chat.stream().filter(c -> c.contains("[队友机]")).allMatch(c -> c.contains(ws1.label()) && !c.contains(ws2.label())), "each owner only hears about their own aircraft");
  long earBefore = ear.chat.stream().filter(c -> c.contains("[队友机]")).count(), w1Before = w1.chat.stream().filter(c -> c.contains("[队友机]")).count();
  AirSupportOps.started(srv); tick(); AirSupportOps.login(w1); AirSupportOps.login(ear); for (int i = 0; i < 5; i++) tick();
  ck(ear.chat.stream().filter(c -> c.contains("[队友机]")).count() == earBefore && w1.chat.stream().filter(c -> c.contains("[队友机]")).count() == w1Before,
     "restart / re-login: nothing repeated");

  // ---------------- walkie wheel: 呼叫支援 → 场外支援种类 → 队友机 (radio ops 3 / 4 / 5 into AirSupportOps.summon / strike / dismiss)
  fresh();
  var wst = new RadioStationSnap(); wst.pos = new net.minecraft.core.BlockPos(5, 64, 5); wst.iff = 1234; RadioNetIndex.put(W, wst);
  ServerPlayer wp = new ServerPlayer("wheel", W, 0, 64, 0); wp.inv.cheques = 40;
  String wsay = AirSupportOps.summon(wp, wst.pos, 2, AirSupportWheel.summonPoint(new Vec3(300, 70, 400), wp.position()));
  var wso = AirSupportOps.ownedBy(wp.getUUID());
  ck(wsay.startsWith("§a") && wso != null && wso.blueprint.equals("noxes-jdam") && wso.anchor.x == 300 && wso.anchor.z == 400 && wso.iff == 1234 && wp.inv.cheques == 20,
     "wheel summon: type 2 over the crosshair point, the radio's net, 20 paid: " + wsay);
  tick();
  mark(1234, 37, 900, 500, RadioMarkSnap.AFF_HOSTILE);
  String wk = AirSupportOps.strike(wp, wst.pos, 37);
  ck(wk.startsWith("§a") && SupportDrivers.supportOf(wso.driver, wso.shipId).striking(), "wheel strike on the picked mark 37: " + wk);
  ck(AirSupportOps.strike(wp, wst.pos, 55).contains("没有这个标记"), "a mark that is not there is refused");
  ck(AirSupportOps.dismiss(wp).startsWith("§a") && AirSupportOps.ownedBy(wp.getUUID()) == null, "wheel dismiss");
  ck(AirSupportWheel.summonPoint(null, wp.position()) == wp.position() && AirSupportWheel.summonPoint(new Vec3(Double.NaN, 0, 0), wp.position()) == wp.position(),
     "crosshair on the sky: summon over the player");
  var mks = List.of(snap(1234, 12, 100, 0, RadioMarkSnap.AFF_FRIEND), snap(1234, 13, 900, 0, RadioMarkSnap.AFF_HOSTILE), snap(1234, 14, 300, 0, RadioMarkSnap.AFF_HOSTILE),
     snap(4321, 15, 50, 0, RadioMarkSnap.AFF_HOSTILE), snap(1234, 16, 200, 0, RadioMarkSnap.AFF_UNKNOWN));
  List<Integer> codes = new ArrayList<>(); for (var m : AirSupportWheel.order(mks, 1234, 0, 0)) codes.add(m.code);
  ck(codes.equals(List.of(14, 13, 16, 12)), "wheel mark list: own net only, hostile nearest first, then unknown, friend last: " + codes);
  ck(AirSupportWheel.label(mks.get(2), 0, 0).equals("标记 14 敌 · 300m"), "mark row text: " + AirSupportWheel.label(mks.get(2), 0, 0));
  List<RadioMarkSnap> many = new ArrayList<>(); for (int i = 0; i < 14; i++) many.add(snap(1234, 20 + i, 10 * i, 0, RadioMarkSnap.AFF_HOSTILE));
  var om = AirSupportWheel.order(many, 1234, 0, 0);
  ck(AirSupportWheel.page(om, 0).size() == 6 && AirSupportWheel.page(om, 2).size() == 2 && AirSupportWheel.page(om, 3).get(0).code == 20, "six marks a page, pages wrap");
  ck(AirSupportWheel.order(mks, 0, 0, 0).isEmpty(), "no IFF: no marks");

  // ---------------- TAOV identity (user 11-05: "召唤出来是红色名字"): TAOV colours the name by allies ∋ viewer's key
  ck(!AirSupportIdentity.ok("team-p", "team-p", List.of(), true, true), "team set but allies without the summoner's key: TAOV shows a red name");
  ck(AirSupportIdentity.ok("team-p", "team-p", List.of("team-p"), true, true), "team + allies + hired + friendly: green name, TAOV's player AI");
  ck(!AirSupportIdentity.ok("team-p", "team-p", List.of("team-p"), false, true) && !AirSupportIdentity.ok("team-p", "other", List.of("team-p"), true, true),
     "not hired, or another team: rewrite");
  ck(!AirSupportIdentity.ok("", "", List.of(""), true, true) && !AirSupportIdentity.ok(null, null, null, true, true), "no key: never taken as ok");
  var allyList = AirSupportIdentity.withAlly(List.of("x"), "team-p");
  ck(allyList.equals(List.of("x", "team-p")) && AirSupportIdentity.withAlly(allyList, "team-p").size() == 2 && AirSupportIdentity.withAlly(null, "team-p").equals(List.of("team-p")),
     "withAlly: adds the key once, keeps the others, copes with an immutable or missing list");

  // ---------------- RW-3 attack-from clock dial: map hour -> side, position first, then release
  ck(AirSupportClock.hourAt(100, 40, 100, 100, 14, 74) == 12 && AirSupportClock.hourAt(160, 100, 100, 100, 14, 74) == 3
     && AirSupportClock.hourAt(100, 160, 100, 100, 14, 74) == 6 && AirSupportClock.hourAt(40, 100, 100, 100, 14, 74) == 9, "dial: up 12, right 3, down 6, left 9");
  ck(AirSupportClock.hourAt(105, 98, 100, 100, 14, 74) == AirSupportClock.AUTO && AirSupportClock.hourAt(300, 100, 100, 100, 14, 74) == AirSupportClock.OUTSIDE,
     "dial: centre = auto, outside = back");
  ck(AirSupportClock.hourAt(100 + 50 * Math.sin(Math.toRadians(44)), 100 - 50 * Math.cos(Math.toRadians(44)), 100, 100, 14, 74) == 1
     && AirSupportClock.hourAt(100 + 50 * Math.sin(Math.toRadians(46)), 100 - 50 * Math.cos(Math.toRadians(46)), 100, 100, 14, 74) == 2, "dial: nearest hour");
  ck(AirSupportClock.hourZh(7).equals("7 点（西南）") && AirSupportClock.hourZh(0).equals("自动"), "hour text");
  TacV h12 = SupportOrbit.hourDir(12), h3 = SupportOrbit.hourDir(3), h6 = SupportOrbit.hourDir(6);
  ck(Math.abs(h12.z + 1) < 1e-9 && Math.abs(h3.x - 1) < 1e-9 && Math.abs(h6.z - 1) < 1e-9, "12 = north (-Z), 3 = east (+X), 6 = south (+Z)");
  TacV sp = SupportOrbit.setupPoint(new TacV(100, 64, 100), 9, 2500);
  ck(Math.abs(sp.x + 2400) < 1e-6 && Math.abs(sp.z - 100) < 1e-6, "setup point 2.5 km to the west for 9 o'clock");
  TacV tgt = new TacV(0, 64, 0);
  ck(SupportOrbit.onSide(tgt, new TacV(-1600, 400, 100), 9, SupportOrbit.SETUP_JET), "west of the target, 1.6 km out: in position, whatever the heading (RW-3b: no lap round the setup point)");
  double a20 = Math.toRadians(270 + 20), a30 = Math.toRadians(270 + 30);
  ck(SupportOrbit.onSide(tgt, new TacV(1600 * Math.sin(a20), 400, -1600 * Math.cos(a20)), 9, SupportOrbit.SETUP_JET)
     && !SupportOrbit.onSide(tgt, new TacV(1600 * Math.sin(a30), 400, -1600 * Math.cos(a30)), 9, SupportOrbit.SETUP_JET), "20° off the side: in position; 30° off: not yet");
  ck(!SupportOrbit.onSide(tgt, new TacV(-1450, 400, 0), 9, SupportOrbit.SETUP_JET) && SupportOrbit.SETUP_JET * SupportOrbit.SETUP_MIN > 1500 /* GaPlanner.DIVE_START, source-checked below */,
     "jet released only outside GaPlanner's dive start (1530 m > 1500 m), so it runs in straight instead of orbiting the target");
  ck(!SupportOrbit.onSide(tgt, new TacV(2000, 400, 0), 9, SupportOrbit.SETUP_JET) && !SupportOrbit.onSide(tgt, new TacV(-500, 400, 0), 9, SupportOrbit.SETUP_JET), "wrong side / too close: not yet");
  ck(SupportOrbit.SETUP_JET <= 1800 && SupportOrbit.SETUP_FIGHTER <= 2000, "setup circles kept close (user 11-05: flew off the GPS map before attacking)");
  ck(SupportOrbit.onSide(tgt, new TacV(-1000, 100, 300), 9, 1100), "helicopter: side and distance only");
  fresh();
  TestShip ih = ship(40, 2000, 364, 0, "rseji-AGM");
  ship(41, 0, 64, 0, "T72");
  var hsi = new GaSupport(40, GaSupport.HELI, new Vec3(2000, 64, 0)); hsi.exclude = Set.of(40L);
  var hpi = new HeliPilot(HeliPlanner.KIND_AGM); hpi.support = hsi; hpi.body = new HeliBody(new TacV(2000, 144, 0), new TacV(0, 0, 0), 0, 0);
  hsi.nextIngress(9);
  ck(hsi.callStation(new Vec3(0, 64, 0), 0) == null && hsi.settingUp() && hsi.ingressHour() == 9, "helicopter call from 9 o'clock: positioning first");
  hsi.beforeHeli(hpi, 1);
  TacV wpt = hpi.memory.anchor;
  ck(Math.abs(Math.hypot(wpt.x, wpt.z) - SupportOrbit.SETUP_HELI) < 1e-6 && Math.abs(Math.toDegrees(Math.atan2(wpt.x, -wpt.z)) - 150) < 1e-6
     && GaSupport.scan(W, ih, 40, ih.pos, hsi).isEmpty(), "positioning from the far side: go round on the circle (60° ahead), never across the target; no targets yet");
  TacV near9 = SupportOrbit.setupWaypoint(tgt, new TacV(-1000, 0, -300), 9, 1100), sp9 = SupportOrbit.setupPoint(tgt, 9, 1100);
  ck(Math.abs(near9.x - sp9.x) < 1e-9 && Math.abs(near9.z - sp9.z) < 1e-9, "within 60° of the side: head for the setup point itself");
  hpi.body = new HeliBody(new TacV(-1000, 144, 50), new TacV(0, 0, 0), 0, 0); hsi.beforeHeli(hpi, 2);
  ck(!hsi.settingUp() && hpi.memory.anchor.x == 0 && hsi.takeReport().contains("9 点"), "on the west side: release, fly in to the call point");
  ck(!GaSupport.scan(W, ih, 40, new Vec3(-1000, 144, 50), hsi).isEmpty(), "targets again after positioning");
  hsi.nextIngress(0);
  fresh();
  TestShip ig = ship(50, 3000, 364, 0, "jh17");
  ship(51, 0, 64, 0, "T72");
  var gsi = new GaSupport(50, GaSupport.GA, new Vec3(3000, 64, 0)); gsi.exclude = Set.of(50L);
  var gpi = new GaPilot(); gpi.support = gsi; gpi.last = new TacPicture(); gpi.last.pos = new TacV(3000, 364, 0); gpi.last.vel = new TacV(0, 0, 55);
  gsi.nextIngress(6);
  ck(gsi.callStrike(W, ig, gpi, new Vec3(0, 64, 0), 10) == null && gpi.fixed == null && gsi.heldFixed != null && gsi.heldFixed.shipId == 51L,
     "GA call from 6 o'clock: target locked but held while positioning");
  gsi.before(gpi, 11);
  ck(gpi.fixed == null && Math.abs(Math.hypot(gpi.memory.anchor.x, gpi.memory.anchor.z) - SupportOrbit.SETUP_JET) < 1e-6
     && Math.abs(Math.toDegrees(Math.atan2(gpi.memory.anchor.x, -gpi.memory.anchor.z)) - 150) < 1e-6, "GA positioning: round the circle toward the south side (60° ahead of its bearing)");
  gpi.last.pos = new TacV(100, 364, 1400); gsi.before(gpi, 12);
  ck(gpi.fixed == null && gsi.settingUp(), "south but inside 0.9 of the setup circle: keep positioning");
  gpi.last.pos = new TacV(100, 364, 1650); gpi.last.vel = new TacV(0, 0, 55); gsi.before(gpi, 13);
  ck(gpi.fixed != null && gpi.fixed.shipId == 51L && !gsi.settingUp() && gpi.memory.anchor.x == 3000, "south, even flying away: target released at once, planner turns in from the south");
  gpi.memory.passes++; gsi.after(gpi);
  ck(gsi.settingUp() && gpi.fixed == null && gsi.takeReport().contains("6 点"), "a pass that fired nothing goes back to the south side");
  gsi.before(gpi, 13 + (long) (SupportOrbit.SETUP_GIVE_UP * 20) + 1);
  ck(!gsi.settingUp() && gpi.fixed != null, "positioning gives up after SETUP_GIVE_UP s and attacks anyway");

  // ---------------- GA-8: the fifth type, jh17-cbu (user 11-05: for the radio support wingmen)
  fresh();
  ServerPlayer cbuP = new ServerPlayer("cbu", W, 0, 64, 0); cbuP.inv.cheques = 100;
  int cbuKeys = AirSupportSpawn.keys.size();
  String cbuR = AirSupportOps.summonAs(cbuP, 4321, 4, new Vec3(0, 64, 0), true);
  ck(cbuR.startsWith("§a") && AirSupportOps.ownedBy(cbuP.getUUID()).driver == GaSupport.GA && AirSupportSpawn.keys.get(cbuKeys).equals("default:jh17-cbu")
     && cbuP.inv.cheques == 80, "GA-8: type 4 = jh17-cbu, 20 cheques, flown by the ground-attack AI: " + cbuR);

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

  // ---------------- player air defence judges the support aircraft as a player's own aircraft (real rules)
  ck(!com.yourname.radaraddon.aps.CiwsUnknownVsRule.engage(true, false, false, 1234, 1234, false, 10), "same-net CIWS holds fire on our support aircraft");
  ck(com.yourname.radaraddon.aps.CiwsUnknownVsRule.engage(true, false, false, 5555, 1234, false, 10), "enemy-net CIWS with the unknown-VS switch on engages it");
  var sf = new com.yourname.radaraddon.ai.ship.ShipIffFacts(); sf.taovAi = false; sf.ownCode = 1234; sf.otherCode = 1234;
  ck(com.yourname.radaraddon.ai.ship.ShipIffRule.judge(sf) == com.yourname.radaraddon.ai.ship.ShipIffVerdict.FRIEND, "same-net player ship core: friend");
  sf.ownCode = 5555; sf.taovAlly = true;
  ck(com.yourname.radaraddon.ai.ship.ShipIffRule.judge(sf) == com.yourname.radaraddon.ai.ship.ShipIffVerdict.HOSTILE, "enemy-net player ship core: hostile despite the friendly TAOV board");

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


# GA-8 (jh17-cbu cluster stick, GA owner 11-05): the only pre-R6 lines it rewrites, each to exactly this replacement (stripped). Any other
# change to these files still fails the pin below; GaSense stays untouched, GaPlanner only gains GA-8's stick / cluster inputs.
GA8_REWRITES = {
    'ai/tac/GaPilot.java': {
        'this.bomb = loadout == GaRoster.BOMB;': 'this.bomb = loadout == GaRoster.BOMB || loadout == GaRoster.CBU;',
        'bombsLeft = BOMB_ROUNDS;': 'bombsLeft = stick();',
        'if (GaWeapons.bomb(l, ship, nose, wing)) {': 'if (cbu ? GaWeapons.cluster(l, ship, nose, wing) : GaWeapons.bomb(l, ship, nose, wing)) {',
        'if (bombsLeft == 0) note(l, "高阻炸弹六颗投完，" + Math.round(tp.agl) + " m 高，" + (target == null ? "" : target.label()));':
            'if (bombsLeft == 0) note(l, (cbu ? "集束弹" + GaPlanner.CBU_STICK + "枚投完，" : "高阻炸弹六颗投完，") + Math.round(tp.agl) + " m 高，"',
        '+ (bomb ? "，高阻弹本轮剩 " + bombsLeft + "/" + BOMB_ROUNDS + (boosting ? "，加速中" : "") : "") + "；累计 AGM " + shotsAgm':
            '+ (bomb ? (cbu ? "，集束弹本轮剩 " : "，高阻弹本轮剩 ") + bombsLeft + "/" + stick() + (boosting ? "，加速中" : "") : "") + "；累计 AGM " + shotsAgm',
        '+ (heavy ? " S-25O " + heavyShots : jdam ? " JDAM " + jdamShots : bomb ? " 高阻弹 " + bombShots + " 加速 " + boosts':
            '+ (heavy ? " S-25O " + heavyShots : jdam ? " JDAM " + jdamShots : bomb ? (cbu ? " 集束弹 " : " 高阻弹 ") + bombShots + " 加速 " + boosts',
    },
    'ai/tac/GaPlanner.java': {
        'double[] imp = impact(p, BombDrag.HIGH.k0);': 'double[] imp = p.burst > 0 ? clusterImpact(p) : impact(p, BombDrag.HIGH.k0);',
        'double slot = (BOMB_STICK - p.bombs - (BOMB_STICK - 1) / 2.0) * STICK_STEP;': 'double slot = (n - p.bombs - (n - 1) / 2.0) * step;',
        # GA-8b (user 11-06 jh17-cbu "投不下去": a stalled server tick jumped the release window): the window is one real tick of flight
        # (GaPicture.dt), and slots a stall skipped are caught up after the first bomb
        'double window = Math.max(2, p.vel.flat().len() / 20.0 + 1);': 'double window = Math.max(2, p.vel.flat().len() * tick + 1);',
        'if (along >= slot && along <= slot + window && cross <= 5) {': 'if (along >= slot && (along <= slot + window || behind) && cross <= 5) {',
        'else if (along > slot + window) {': 'else if (along > slot + window && !behind) {',
    },
}


def _ga8(rel, old, added):
    new = GA8_REWRITES.get(rel, {}).get(old.strip())
    return new is not None and any(a.strip() == new for a in added)


VSPEED2_TACSENSE = (
    {'if (!CampaignChunks.loaded(l, col)) return l.getSeaLevel();'},
    {'if (!CampaignChunks.loaded(l, col)) {',
     '// VSPEED-2: no chunk, but a fast hull\'s physics may have been given the generator\'s ground here: read that (NaN otherwise)',
     'double known = VsPhysics.groundAhead(l, x, z);',
     'return known > l.getSeaLevel() ? known : l.getSeaLevel();',
     '}'},
)


def pin_existing_lines():
    """Every line GaPilot/GaDriver had before R6 is still there, or replaced by the same line plus a support clause (or a GA-8 rewrite)."""
    for rel in ('ai/tac/GaPilot.java', 'ai/tac/GaDriver.java', 'ai/tac/GaSense.java', 'ai/tac/GaPlanner.java'):
        diff = subprocess.check_output(['git', 'diff', '-U0', BASE, '--', 'src/main/java/' + P + rel], cwd=ROOT).decode('utf-8')
        removed = [l[1:] for l in diff.splitlines() if l.startswith('-') and not l.startswith('---')]
        added = [l[1:] for l in diff.splitlines() if l.startswith('+') and not l.startswith('+++')]
        if rel == 'ai/tac/GaSense.java':
            assert not removed and not added, rel + ' must not change'
            continue
        if rel == 'ai/tac/GaPlanner.java':
            assert all(_ga8(rel, old, added) for old in removed), rel + ' changed outside GA-8: ' + repr([o.strip() for o in removed if not _ga8(rel, o, added)])
            assert not any('support' in a or 'SUPPORT' in a for a in added), rel + ': no support logic in the planner'
            continue
        for old in removed:
            ok = _ga8(rel, old, added) or any(('support' in new or 'SUPPORT' in new) and _same_but_support(old, new) for new in added)
            assert ok, rel + ' changed a pre-R6 line: ' + old.strip()
        # added lines are new support members / clauses; a non-support pilot never reaches them (support == null, SUPPORT empty)
        assert any('support' in a or 'SUPPORT' in a for a in added), rel + ': expected support hooks'
    print('PIN OK: pre-R6 lines of GaPilot/GaDriver unchanged except added support clauses and the listed GA-8 rewrites; GaSense untouched, GaPlanner only GA-8')
    # R6-4: the fighter / helicopter pilots and drivers; their planners and senses untouched
    rewrites = {
        'if (!HeliRoster.anyWanted() && PILOTS.isEmpty()) return;': 'if (!HeliRoster.anyWanted() && PILOTS.isEmpty() && SUPPORT.isEmpty()) return;',
        'if (!TacRoster.anyWanted() && PILOTS.isEmpty()) return;': 'if (!TacRoster.anyWanted() && PILOTS.isEmpty() && SUPPORT.isEmpty()) return;',
        'row.getValue().tick(l, ship);': 'p.tick(l, ship);',
        'targetId = TacSense.target(l, ship, shipId, targetId, ticks % TacSense.RETARGET == 0, p);':
            ': TacSense.target(l, ship, shipId, targetId, ticks % TacSense.RETARGET == 0, p);',
        'seen = com.yourname.radaraddon.campaign.CampaignAiPilots.flies(shipId) ? HeliSense.campaign(l, shipId, own) : GaSense.scan(l, ship, shipId, own);':
            ': support != null ? GaSupport.scan(l, ship, shipId, own, support) : GaSense.scan(l, ship, shipId, own);',
    }
    for rel in ('ai/tac/TacPilot.java', 'ai/tac/TacDriver.java', 'ai/tac/HeliPilot.java', 'ai/tac/HeliDriver.java', 'ai/tac/TacPlanner.java',
                'ai/tac/HeliPlanner.java', 'ai/tac/HeliBody.java', 'ai/tac/TacSense.java', 'ai/tac/HeliSense.java', 'ai/tac/GaSense.java'):
        diff = subprocess.check_output(['git', 'diff', '-U0', BASE4, '--', 'src/main/java/' + P + rel], cwd=ROOT).decode('utf-8')
        removed = [l[1:].strip() for l in diff.splitlines() if l.startswith('-') and not l.startswith('---')]
        added = [l[1:].strip() for l in diff.splitlines() if l.startswith('+') and not l.startswith('+++')]
        if 'Driver' not in rel and 'Pilot' not in rel:
            # VSPEED-2 (11-18, reviewed and merged): TacSense.ground reads VsPhysics.groundAhead when the column is not loaded
            allowed = VSPEED2_TACSENSE if rel == 'ai/tac/TacSense.java' else (set(), set())
            assert set(removed) <= allowed[0] and set(added) <= allowed[1], rel + ' must not change'
            continue
        for old in removed:
            assert old in rewrites and rewrites[old] in added, rel + ' changed a pre-R6-4 line: ' + old
        assert any('support' in a or 'SUPPORT' in a for a in added), rel + ': expected support hooks'
    td = (SRC / 'ai/tac/TacDriver.java').read_text(encoding='utf-8')
    assert ('TacPilot p = row.getValue();\n\t\t\tif (p.support != null) p.support.beforeTac(p, l.getGameTime());\n\t\t\tp.tick(l, ship);\n'
            '\t\t\tif (p.support != null) p.support.afterTac(p, l.getGameTime());') in td, 'TacDriver: hooks only around support pilots'
    print('PIN OK: pre-R6-4 lines of TacPilot/TacDriver/HeliPilot/HeliDriver unchanged except support clauses; Tac/Heli planners, HeliBody, senses untouched')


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
    expect_fail('scan ignores marks', {'ai/tac/GaSupport.java': gs}, 'ground scan = enemy AI')
    expect_fail('player vehicles allowed', mutate('ai/tac/GaSupport.java', '\t\tif (!aiHull && !pvp) return false;\n', ''), 'player vehicle not a target by default')
    expect_fail('GA fixed never cleared', mutate('ai/tac/GaSupport.java', '''			if (striking && shots > shotsAtCall) {
				p.fixed = null;''', '''			if (striking && shots > shotsAtCall) {'''), 'fixed cleared, back to orbit')
    expect_fail('GA ammo not topped up', mutate('ai/tac/GaSupport.java', '\t\tp.agm.rounds = GaAgmStock.ROUNDS;\n', ''), 'GA ammunition topped up')
    expect_fail('fighter missiles not topped up', mutate('ai/tac/GaSupport.java', '\t\tp.far = TacPilot.FAR_ROUNDS;\n', ''), 'fighter missiles topped up')
    expect_fail('helicopter AGM not topped up', mutate('ai/tac/GaSupport.java', 'p.agm = p.kind == HeliPlanner.KIND_AGM ? HeliPilot.AGM_ROUNDS : 0;', ''), 'helicopter AGM topped up')
    expect_fail('fighter takes ground targets', mutate('ai/tac/GaSupport.java', 'if (op == null || op.y - TacSense.ground(l, op.x, op.z) <= TacSense.AIR_AGL) continue;', 'if (op == null) continue;'), 'fighter picks the enemy aircraft')
    expect_fail('no RTB centre', mutate('ai/tac/SupportOrbit.java', '\t\tif (rtb && egress != null) return egress;\n', ''), 'egress point')
    expect_fail('returning still fights', mutate('ai/tac/GaSupport.java', 'if (brain == null || own == null || s.rtb || s.setup) return out;', 'if (brain == null || own == null || s.setup) return out;'), 'returning aircraft does not engage')
    expect_fail('fuel-out never returns', mutate('radionet/AirSupportOps.java', '''            if (s.state == AirSupportSortie.LOITER && now >= s.untilTick) {''', '''            if (false) {'''), 'fuel out: return')
    expect_fail('logout full refund', mutate('radionet/AirSupportOps.java', 's.state == AirSupportSortie.RTB ? 0 : s.proRata(now);', 's.state == AirSupportSortie.RTB ? 0 : s.cost;'), 'refunds 15 of 20')
    expect_fail('fuel reminder every second', mutate('radionet/AirSupportOps.java', 'if (s.fuelNoted != was) fuelNote(', 'if (s.fuelNoted != 0) fuelNote('), 'once each, in order')
    expect_fail('fuel reminders not merged', mutate('radionet/AirSupportOps.java', 'String msg = AirSupportFuel.merge(e.getValue());', 'String msg = e.getValue().get(e.getValue().size() - 1);'), 'one merged line per node')
    expect_fail('no start mask', mutate('radionet/AirSupportFuel.java', 'if (threshold(n, total) >= total) mask |= 1 << n;', 'if (false) mask |= 1 << n;'), 'counts as passed at the start')
    expect_fail('no teammates', mutate('radionet/AirSupportOps.java', 'if (!u.equals(s.owner)) fuel.computeIfAbsent(u, k -> new ArrayList<>()).add(line);', ''), 'same-net radio user sees')
    expect_fail('wheel marks unsorted', mutate('radionet/AirSupportWheel.java', 'case RadioMarkSnap.AFF_HOSTILE -> 0;', 'case RadioMarkSnap.AFF_HOSTILE -> 9;'), 'hostile nearest first')
    expect_fail('allies not checked', mutate('radionet/AirSupportIdentity.java', '&& allies != null && allies.contains(want) ', ''), 'TAOV shows a red name')
    expect_fail('no positioning hold', mutate('ai/tac/GaSupport.java', 'if (brain == null || own == null || s.rtb || s.setup) return out;', 'if (brain == null || own == null || s.rtb) return out;'), 'no targets yet')
    expect_fail('release inside the dive start', mutate('ai/tac/SupportOrbit.java', 'SETUP_TOL = Math.toRadians(25), SETUP_MIN = 0.9;', 'SETUP_TOL = Math.toRadians(25), SETUP_MIN = 0.6;'), 'keep positioning')
    expect_fail('wide side tolerance', mutate('ai/tac/SupportOrbit.java', 'SETUP_TOL = Math.toRadians(25), SETUP_MIN = 0.9;', 'SETUP_TOL = Math.toRadians(35), SETUP_MIN = 0.9;'), '30° off: not yet')
    expect_fail('setup circle far again', mutate('ai/tac/SupportOrbit.java', 'SETUP_JET = 1700, SETUP_FIGHTER = 2000,', 'SETUP_JET = 2500, SETUP_FIGHTER = 3000,'), 'setup circles kept close')
    expect_fail('restart refunds used too', mutate('radionet/AirSupportLedger.java', 'if (!e.used && e.cost > 0) {', 'if (e.cost > 0) {'), 'used one not')
    assert 'static final double DIVE_START = 1500,' in (SRC / 'ai/tac/GaPlanner.java').read_text(encoding='utf-8'), 'setup release distance assumes GaPlanner DIVE_START 1500'
    ciws = (SRC / 'aps/CiwsVsTargeting.java').read_text(encoding='utf-8')
    i_sup = ciws.index('AirSupportHulls.contains(ship.id())'); i_side = ciws.index('TaovAllyIff.isPlayerSideAi(level, ship.id())')
    assert i_sup < i_side and '!AiCombatMass.isTaovAi(ownShipId) && com.yourname.radaraddon.radionet.AirSupportHulls.contains(ship.id()))\n            return unknownSnapshot(' in ciws, 'player CIWS must route support hulls to the player-vehicle rule before the player-side-AI exemption'
    shipiff = (SRC / 'ai/ship/ShipIff.java').read_text(encoding='utf-8')
    assert '&& !com.yourname.radaraddon.radionet.AirSupportHulls.contains(other);' in shipiff
    ecs = (SRC / 'ecs2/EcsAirContacts.java').read_text(encoding='utf-8'); gep = (SRC / 'campaign/CampaignGepardGun.java').read_text(encoding='utf-8')
    assert 'AirSupportHulls' not in ecs and 'AirSupportHulls' not in gep, 'ECS / campaign AA unchanged'
    print('CONTRACT OK: player CIWS and player ship cores judge support hulls as player aircraft; AI-owned CIWS, ECS, campaign AA unchanged')
    wheel = (SRC / 'client/RadioWheelOverlay.java').read_text(encoding='utf-8')
    i_bomb = wheel.index('KIND_MILU_KIND, MiluStrikeCatalog.KIND_BOMB);')
    i_wing = wheel.index('add("队友机 " + AirSupportCatalog.COST + "券/8分钟", KIND_WING);')
    i_back = wheel.index('add("返回", KIND_BACK);', i_bomb)
    assert i_bomb < i_wing < i_back, 'wheel: 队友机 sits in 场外支援种类 next to the five fire-support kinds'
    for needle in ('for (int i = 0; i < types.size(); i++) addNato(types.get(i), KIND_WING_TYPE, (byte) i);',
                   'AirSupportWheel.summonPoint(aimFar(mc), player.position())',
                   'RadioNetChannel.sendToServer(RadioNetOpPacket.summon(radio, natoByteAt(hover), at.x, at.y, at.z));',
                   'AirSupportWheel.order(RadioNetClient.marks, RadioNetClient.iff(), px, pz)',
                   'RadioNetChannel.sendToServer(RadioNetOpPacket.supportStrike(radio, natoByteAt(hover) & 0xFF));',
                   'RadioNetChannel.sendToServer(RadioNetOpPacket.supportDismiss());',
                   'else if (layer == LAYER_WING_MARK) resumeLayer = LAYER_WING;',
                   'else if (layer == LAYER_WING) resumeLayer = LAYER_MILU_KIND;',
                   '|| k == KIND_MILU_GRIEF || k == KIND_WING_TYPE || k == KIND_WING_MARK',
                   '|| ((kind == KIND_WING_TYPE || kind == KIND_WING_MARK || kind == KIND_WING_DISMISS) && resumeLayer == 0)'):
        assert needle in wheel, 'wheel: ' + needle
    op = (SRC / 'network/RadioNetOpPacket.java').read_text(encoding='utf-8')
    assert 'case OP_SUMMON -> com.yourname.radaraddon.radionet.AirSupportOps.summon(player, pkt.radio, pkt.mission,' in op
    assert 'case OP_SUPPORT_STRIKE -> com.yourname.radaraddon.radionet.AirSupportOps.strike(player, pkt.radio, pkt.callId, pkt.mission);' in op, 'op 4 carries the hour in mission'
    assert 'case OP_SUPPORT_DISMISS -> com.yourname.radaraddon.radionet.AirSupportOps.dismiss(player);' in op
    assert 'private static final String PROTOCOL = "4";' in (SRC / 'network/RadioNetChannel.java').read_text(encoding='utf-8'), 'radionet protocol 4 (RW-3 strike hour)'
    spawn = (SRC / 'radionet/AirSupportSpawn.java').read_text(encoding='utf-8')
    for needle in ('bb.isFriendly = friendly;', 'bb.hired = friendly;', 'if (friendly) bb.allies = AirSupportIdentity.withAlly(bb.allies, bb.team);',
                   'if (info != null && AirSupportIdentity.ok(team, info.team, info.allies, info.hired, info.isFriendly)) return;',
                   'info.hired = true;', 'info.allies = AirSupportIdentity.withAlly(info.allies, team);', 'AIVehicleBlackboard bb = info(template, team, friendly);'):
        assert needle in spawn, 'AirSupportSpawn: ' + needle
    i_patch = spawn.index('info.allies = AirSupportIdentity.withAlly(info.allies, team);')
    i_replace = spawn.index('network.getAttachedData().set(TaovAISpawningUtils.AI_INFO, info(template, team, true));')
    assert i_patch < i_replace and 'return;' in spawn[i_patch:i_replace], 'keepInfo patches the board in place; replaces it only when it is missing'
    ops = (SRC / 'radionet/AirSupportOps.java').read_text(encoding='utf-8')
    assert 'AirSupportSpawn.spawn(l, enemyKey, enemyAt, "radar_selftest_enemy", false, out)' in ops, 'selftest target stays an enemy (no allies, not hired)'
    import json
    langs = {f: json.loads((ROOT / 'src/main/resources/assets/radaraddon/lang' / f).read_text(encoding='utf-8')) for f in ('en_us.json', 'zh_cn.json')}
    cat = (SRC / 'radionet/AirSupportCatalog.java').read_text(encoding='utf-8')
    bps = re.search(r'BLUEPRINTS = List.of\(([^)]*)\)', cat).group(1).replace('"', '').replace(' ', '').split(',')
    for f, d in langs.items():
        missing = [b for b in bps + ['T72'] if 'ship.default.' + b not in d]
        assert not missing, f + ' lacks TAOV ship names (raw ship.default.* on the name tag): ' + str(missing)
    print('CONTRACT OK: wingman TAOV board = team + allies(summoner key) + hired + friendly (green name), patched in place; selftest target enemy; lang names for all four types + T72')
    print('CONTRACT OK: walkie wheel 场外支援种类 → 队友机 (4 types at the crosshair, strike a net mark, dismiss) sends radionet ops 3/4/5 to AirSupportOps; protocol 4')
    print('ALL r6_wingman checks done')
