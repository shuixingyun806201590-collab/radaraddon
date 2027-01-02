"""PL-014 R6 closed-loop sortie simulation (user 11-05: "4种飞机 ... 要做模拟测试和探针 确保跑通"; "弹药量是无限的 但是只有油量限制
也是到了时间就自动远离然后消失").

Each of the four support aircraft flies one whole sortie, then the in-game self test (/radar_support selftest), with
  REAL  radionet/AirSupportOps (+Sortie, Catalog, Ledger, Hulls, marks), ai/tac/GaSupport, SupportOrbit, GaTarget, GaAgmStock,
        the three planners GaPlanner / TacPlanner / HeliPlanner and HeliBody (the helicopter's own flight model, as in the game),
        GaPicture / TacPicture / HeliPicture, the memories and commands, BombBallistics / BombDrag / TaovFlightEnvelope;
  STAND-INS  the pilots' Minecraft side (picture building, target pick and weapon counting mirror GaPilot / TacPilot / HeliPilot),
        a point-mass jet for TAOV's ai_flight (turn-rate and g limited, speed lag), a flat world at y 64, TAOV spawn, VS ships.
Sortie: summon -> takeover -> orbit the summon point with no marks (no target, no shot) -> hostile mark on the net next to an enemy AI
(friendly AI and a player vehicle beside it as decoys) -> attacks it on its own -> enemy destroyed, mark gone, back to orbit -> call on a
second enemy far from any mark -> GA: next pass on it, helicopter / fighter: flies there and engages -> call complete -> back to orbit,
no more shots -> fuel (8 min) out -> flies away from the summon point, no shot -> removed (消失), ledger settled.
Gates per type: milestone order and times, orbit radius, targets only the enemies (never the decoys), every shot inside the weapon's
envelope, magazines full at every plan (unlimited), fire pacing (no spam with unlimited rounds), never into the ground, no NaN,
call from a chosen clock hour (RW-3) complete within 240 s and really attacked / entered from that side (≤ 40°), back in orbit within 120 s, RTB gone within 61 s and at least 800 m further out, /radar_support probe text,
fuel reminders (50% / 2 min / 1 min / 30 s / out) once each to the owner and a same-net radio user.
Self test per type: PASS verdict in chat (milestones 生成..完成呼叫), aircraft and target removed.
Mutants (each must fail a gate): no positioning for a chosen direction, straight across the target to the far side, no egress on RTB, fuel-out never returns, fighter magazine not topped up, GA call target kept after the
pass, player vehicles allowed as targets.

NOT_RUN: TAOV ai_flight / VS physics, real weapons and hits, Forge.  Usage: python tools/ai/test_r6_sim.py [--quick]
"""
from pathlib import Path
import subprocess, sys, tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import test_r6_wingman as R6  # noqa: E402

SRC, P = R6.SRC, R6.P

PLANNERS = ['ai/tac/GaPlanner.java', 'ai/tac/GaPicture.java', 'ai/tac/GaDropOrder.java', 'ai/tac/GaDropRun.java', 'radionet/AirdropCatalog.java', 'ai/tac/TacPlanner.java', 'ai/tac/HeliPlanner.java', 'ai/tac/HeliPicture.java',
            'compat/taov/TaovFlightEnvelope.java', 'munition/BombBallistics.java', 'munition/BombDrag.java']

SIM = r'''
package com.yourname.radaraddon.ai.tac;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.radionet.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public class R6Sim {
 static int n; static final List<String> FAIL = new ArrayList<>(); static final StringBuilder OUT = new StringBuilder();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static MinecraftServer srv; static ServerLevel W;
 static final double GROUND = 64, DT = 0.05;
 /** GA-8b: main-thread stalls (every STALL_EVERY GA ticks VS flies the hull STALL_STEPS more 50 ms steps); NEXT_DT is what GaPilot measures next tick. */
 static int STALL_EVERY, STALL_STEPS; static double NEXT_DT; static String TAG = "";
 static final String[] NAME = {"jh17", "noxes-FOX2", "noxes-jdam", "rseji-AGM", "jh17-cbu"}; // GA-8 appended jh17-cbu
 static final double[] ORBIT = {1100, 1100, 1100, 500, 1100};
 /** RW-3: the called enemy is attacked from the side opposite to where each type would come from on its own. */
 static final int[] HOUR = {7, 9, 7, 7, 7};

 static TacV tv(Vec3 v) { return new TacV(v.x, v.y, v.z); }
 static Vec3 vv(TacV t) { return new Vec3(t.x, t.y, t.z); }
 static double flat(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

 static void fresh() { srv = new MinecraftServer(); W = new ServerLevel("overworld"); W.server = srv; srv.ow = W; srv.levels.put(W.dimension(), W);
  AirSupportOps.started(srv); SupportDrivers.P.clear(); SupportDrivers.RES.clear(); SupportDrivers.refuse = null; SupportDrivers.ended.clear();
  AirSupportSpawn.fail = null; AirSupportSpawn.keys.clear(); AirSupportSpawn.teams.clear(); IffRegistry.T.clear(); RadioNetFeed.NET.clear(); AirSupportChime.PLAYED.clear(); }
 static TestShip ship(long id, double x, double y, double z, String name) { TestShip s = new TestShip(id, x, y, z, name); W.ships.add(s); return s; }
 static TestShip byId(long id) { return (TestShip) com.yourname.radaraddon.vs2.VsPhysics.shipById(W, id); }

 /** A target: still, or circling (r m, speed m/s) round where it was put. */
 static final class Mover { final TestShip s; final double cx, cy, cz, r, w; double a;
  Mover(TestShip s, double r, double speed) { this.s = s; cx = s.pos.x; cy = s.pos.y; cz = s.pos.z; this.r = r; w = r > 0 ? speed / r : 0; step(0); }
  void step(double dt) { if (r <= 0) return; a += w * dt;
   s.pos = new Vec3(cx + r * Math.cos(a), cy, cz + r * Math.sin(a)); s.vel = new Vec3(-r * w * Math.sin(a), 0, r * w * Math.cos(a)); } }

 /** TAOV ai_flight stand-in: flies the asked direction at the asked speed, turn rate and lateral g limited, speed lags. */
 static final class Jet { TacV pos, vel; final double turn, glat, acc, vmin, vmax;
  Jet(TacV pos, TacV vel, double turnDeg, double glat, double acc, double vmin, double vmax) { this.pos = pos; this.vel = vel;
   turn = turnDeg * Math.PI / 180; this.glat = glat; this.acc = acc; this.vmin = vmin; this.vmax = vmax; }
  void step(TacV dir, double speed) {
   double s = vel.len(); TacV u = s > 1e-6 ? vel.scale(1 / s) : new TacV(0, 0, 1);
   TacV d = dir != null && dir.len() > 1e-9 ? dir.unit() : u;
   double ang = u.angle(d), max = Math.min(turn, glat / Math.max(s, 20)) * DT;
   TacV nu;
   if (!(ang > max)) nu = d;
   else { TacV ax = u.cross(d); ax = ax.len() < 1e-9 ? new TacV(0, 1, 0) : ax.unit();
    nu = u.scale(Math.cos(max)).add(ax.cross(u).scale(Math.sin(max))).add(ax.scale(ax.dot(u) * (1 - Math.cos(max)))); }
   double ns = TacPlanner.clamp(s + TacPlanner.clamp(speed - s, -acc * DT, acc * DT), vmin, vmax);
   vel = nu.unit().scale(ns); pos = pos.add(vel.scale(DT)); } }

 /** One flown sortie and what it did. */
 static final class Run { int type; boolean jdam, cbu; GaMode lastPhase = GaMode.PATROL; int left = GaPlanner.CBU_STICK; AirSupportSortie s; long sid; TestShip hull; Jet jet; long ticks;
  List<GaTarget> seen = List.of(); long tacTarget;
  final Set<Long> picked = new LinkedHashSet<>(); final List<String> shots = new ArrayList<>();
  long lastShotTick = Long.MIN_VALUE / 4; final Map<String, Long> lastOf = new HashMap<>(); final Map<String, Double> minGap = new TreeMap<>();
  boolean fullMag = true, nan; double minAgl = 1e9;
  final List<String> wrongTarget = new ArrayList<>(), outside = new ArrayList<>();
  final Set<Long> enemies = new HashSet<>(), decoys = new HashSet<>();
  /** RW-3: where the aircraft was at its first shot on the called enemy (904). */
  TacV firstOnE2, airEntry; }

 static double secs(Run r) { return (W.now - r.s.startTick) / 20.0; }
 /** The planner's own gap between two shots of a kind (s). */
 static double gap(String kind, int driver) {
  return switch (kind) { case "AAM-radar" -> TacPlanner.FAR_GAP; case "AAM-IR" -> TacPlanner.CLOSE_GAP;
   case "AGM" -> driver == GaSupport.HELI ? HeliPlanner.AGM_GAP : GaPlanner.AGM_GAP; default -> 4; }; }

 static void shot(Run r, String kind, long target, TacV at, double range, double maxRange, boolean missile) {
  r.shots.add(String.format(Locale.ROOT, "%.1f %s %d %.0f", secs(r), kind, target, range));
  if (target == 904 && r.firstOnE2 == null) r.firstOnE2 = at;
  r.lastShotTick = W.now;
  if (!(target == 0 || r.enemies.contains(target))) r.wrongTarget.add(kind + "->" + target + "@" + secs(r));
  if (!(range <= maxRange)) r.outside.add(kind + " " + Math.round(range) + ">" + Math.round(maxRange) + "@" + secs(r));
  if (missile) { Long was = r.lastOf.put(kind, W.now); if (was != null) r.minGap.merge(kind, (W.now - was) / 20.0, Math::min); }
 }

 static GaTarget now(GaTarget t, Vec3 own) {
  if (t == null) return null;
  if (t.shipId <= 0) return GaTarget.point(t.pos, own.distanceTo(t.pos));
  TestShip s = byId(t.shipId);
  return s == null ? null : new GaTarget(s.id, null, s.pos, s.vel, own.distanceTo(s.pos));
 }

 static double aglAhead(TacV pos, TacV vel, int look) { double least = pos.y - GROUND;
  for (int s = 1; s <= look; s++) least = Math.min(least, pos.y + vel.y * s - GROUND); return least; }

 // ---------------- the three pilots' tick, Minecraft side replaced by the sim world
 static void flyGa(Run r, GaPilot p) {
  long now = W.now; GaSupport g = p.support; r.ticks++;
  g.before(p, now);
  r.fullMag &= p.agm.rounds == GaAgmStock.ROUNDS;
  Vec3 own = vv(r.jet.pos);
  if (r.ticks % 10 == 1) r.seen = GaSupport.scan(W, r.hull, r.sid, own, g);
  if (p.fixed != null) p.target = now(p.fixed, own);
  else { GaMode ph = p.memory.phase;
   boolean inPass = ph == GaMode.DIVE || ph == GaMode.EGRESS || ph == GaMode.LOFT || ph == GaMode.UTURN || ph == GaMode.TOSS;
   GaTarget keep = null, first = null;
   for (GaTarget t : r.seen) { if (first == null) first = t; if (p.target != null && t.same(p.target)) keep = t; }
   p.target = now(inPass && keep != null ? keep : first, own); }
  if (p.target != null && p.target.shipId > 0) r.picked.add(p.target.shipId);
  GaTarget agmT = p.target != null && p.target.shipId > 0 ? p.target : null;
  for (GaTarget t : r.seen) { if (agmT != null) break; if (t.shipId > 0 && t.dist <= GaPlanner.AGM_MAX) agmT = now(t, own); }
  GaPicture pic = new GaPicture(); pic.t = now / 20.0; pic.pos = r.jet.pos; pic.vel = r.jet.vel; pic.nose = r.jet.vel.unit();
  if (r.jdam || r.cbu) { pic.bombPos = r.jet.pos.add(new TacV(0, -2, 0)); pic.bombVel = r.jet.vel; }
  // GA-8: GaPilot's cluster stick (reloaded when a pass begins), handed to the planner as GaPilot does
  if (r.cbu && p.memory.phase == GaMode.DIVE && r.lastPhase != GaMode.DIVE) r.left = GaPlanner.CBU_STICK;
  r.lastPhase = p.memory.phase;
  pic.agl = r.jet.pos.y - GROUND; pic.aglAhead = aglAhead(r.jet.pos, r.jet.vel, 5); pic.aglNear = pic.agl; pic.cruise = GaPilot.CRUISE;
  pic.hasTarget = p.target != null;
  if (p.target != null) { pic.tpos = tv(p.target.pos); pic.tvel = tv(p.target.vel); }
  pic.hasAgm = agmT != null && !r.jdam; if (agmT != null) pic.apos = tv(agmT.pos);
  pic.agm = r.jdam ? 0 : p.agm.rounds; pic.light = !r.jdam; pic.jdam = r.jdam; pic.gun = !r.jdam;
  if (r.cbu) { pic.hasAgm = false; pic.agm = 0; pic.light = false; pic.gun = false; pic.bomb = true; pic.bombs = r.left;
   pic.stick = GaPlanner.CBU_STICK; pic.stickStep = GaPlanner.CBU_STEP; pic.burst = 30; }
  pic.dt = NEXT_DT; // GaPilot: real seconds since its last tick (0 on time)
  GaCommand c = GaPlanner.plan(pic, p.memory);
  p.lastCmd = c; TacPicture tp = new TacPicture(); tp.pos = r.jet.pos; tp.vel = r.jet.vel; p.last = tp; // GaPilot keeps TacSense.own's picture (pos + vel)
  double range = p.target == null ? 1e9 : r.jet.pos.sub(tv(p.target.pos)).len();
  long tid = p.target == null ? 0 : p.target.shipId;
  if (c.fireAgm && p.agm.rounds > 0 && agmT != null) { p.shotsAgm++; p.agm.rounds--; shot(r, "AGM", agmT.shipId, r.jet.pos, r.jet.pos.sub(tv(agmT.pos)).len(), GaPlanner.AGM_MAX + 50, true); }
  if (c.fireRockets && r.ticks % GaPilot.ROCKET_EVERY == 0) { p.rockets++; shot(r, "rocket", tid, r.jet.pos, range, 2500, false); }
  if (c.fireGun) { p.gunRounds++; shot(r, "gun", tid, r.jet.pos, range, 2000, false); }
  if (c.fireJdam) { p.jdamShots++; shot(r, "JDAM", tid, r.jet.pos, range, 8000, true); }
  if (c.fireBomb && (!r.cbu || r.left > 0)) { p.bombShots++; if (r.cbu) r.left--; shot(r, "bomb", tid, r.jet.pos, range, 3000, false); }
  r.jet.step(c.dir, c.speed);
  NEXT_DT = 0;
  if (STALL_EVERY > 0 && r.ticks % STALL_EVERY == 0) { for (int k = 0; k < STALL_STEPS; k++) r.jet.step(c.dir, c.speed); NEXT_DT = (1 + STALL_STEPS) * DT; }
  r.hull.pos = vv(r.jet.pos); r.hull.vel = vv(r.jet.vel);
  g.after(p);
 }

 static void flyTac(Run r, TacPilot p) {
  long now = W.now; GaSupport g = p.support; r.ticks++;
  g.beforeTac(p, now);
  r.fullMag &= p.far == TacPilot.FAR_ROUNDS && p.close == TacPilot.CLOSE_ROUNDS;
  TacPicture pic = new TacPicture(); pic.t = now / 20.0; pic.pos = r.jet.pos; pic.vel = r.jet.vel; pic.nose = r.jet.vel.unit();
  pic.agl = r.jet.pos.y - GROUND; pic.aglAhead = aglAhead(r.jet.pos, r.jet.vel, 5); pic.cruise = 70;
  p.targetId = GaSupport.tacTarget(W, r.hull, r.sid, p.targetId, pic, g);
  if (p.targetId != 0) r.picked.add(p.targetId);
  pic.far = p.far; pic.close = p.close;
  TacCommand c = TacPlanner.plan(pic, p.memory);
  p.lastCmd = c; p.last = pic;
  double range = pic.hasTarget ? r.jet.pos.sub(pic.tpos).len() : 1e9;
  if (c.fireFar && p.far > 0 && pic.hasTarget) { p.far--; p.shotsFar++; shot(r, "AAM-radar", p.targetId, r.jet.pos, range, TacPlanner.FAR_MAX + 50, true); }
  if (c.fireClose && p.close > 0 && pic.hasTarget) { p.close--; p.shotsClose++; shot(r, "AAM-IR", p.targetId, r.jet.pos, range, TacPlanner.CLOSE_MAX + 50, true); }
  if (c.fireGun && pic.hasTarget) { p.gunRounds++; shot(r, "gun", p.targetId, r.jet.pos, range, 1500, false); }
  r.jet.step(c.dir, c.speed);
  r.hull.pos = vv(r.jet.pos); r.hull.vel = vv(r.jet.vel);
  g.afterTac(p, now);
 }

 static void flyHeli(Run r, HeliPilot p) {
  long now = W.now; GaSupport g = p.support; r.ticks++;
  if (p.body == null) p.body = new HeliBody(tv(r.hull.pos), TacV.ZERO, 0, 0);
  g.beforeHeli(p, now);
  r.fullMag &= p.agm == HeliPilot.AGM_ROUNDS;
  Vec3 own = vv(p.body.pos);
  if (r.ticks % 10 == 1) r.seen = GaSupport.scan(W, r.hull, r.sid, own, g);
  GaTarget want = null;
  for (GaTarget t : r.seen) { if (t.shipId <= 0) continue; if (p.target != null && t.same(p.target)) { want = t; break; } if (want == null) want = t; }
  p.target = now(want, own);
  if (p.target != null) r.picked.add(p.target.shipId);
  HeliPicture pic = new HeliPicture(); pic.t = now / 20.0; pic.pos = p.body.pos; pic.vel = p.body.vel; pic.yaw = p.body.yaw; pic.pitch = p.body.pitch;
  pic.agl = p.body.pos.y - GROUND; pic.aglAhead = aglAhead(p.body.pos, p.body.vel, (int) HeliPlanner.LOOK); pic.kind = p.kind;
  pic.hasTarget = p.target != null; if (p.target != null) { pic.tpos = tv(p.target.pos); pic.tvel = tv(p.target.vel); pic.tSpan = 6; }
  pic.los = true; pic.agm = p.agm; pic.aam = p.aam;
  HeliCommand c = HeliPlanner.plan(pic, p.memory);
  p.lastCmd = c;
  double range = p.target == null ? 1e9 : p.body.pos.sub(pic.tpos).len();
  long tid = p.target == null ? 0 : p.target.shipId;
  if (c.fireAgm && p.agm > 0 && p.target != null) { p.agm--; p.shotsAgm++; shot(r, "AGM", tid, p.body.pos, range, HeliPlanner.AGM_MAX + 50, true); }
  if (c.fireGun && p.target != null) { p.gunRounds++; shot(r, "gun", tid, p.body.pos, range, 1500, false); }
  if (c.fireRockets && p.target != null) { p.rockets++; shot(r, "rocket", tid, p.body.pos, range, 1500, false); }
  p.body.step(c.vel, c.yaw, c.pitch);
  double floor = GROUND + HeliPilot.FLOOR_CLEAR;
  if (p.body.pos.y < floor) { p.body.pos = new TacV(p.body.pos.x, floor, p.body.pos.z); if (p.body.vel.y < 0) p.body.vel = new TacV(p.body.vel.x, 0, p.body.vel.z); }
  r.hull.pos = vv(p.body.pos); r.hull.vel = vv(p.body.vel);
  g.afterHeli(p, now);
 }

 static Jet jet(int driver, Vec3 at) {
  return driver == GaSupport.TAC ? new Jet(tv(at), new TacV(0, 0, 70), 25, 60, 10, 45, 200) : new Jet(tv(at), new TacV(0, 0, GaPilot.CRUISE), 20, 45, 8, 30, 140);
 }

 /** One game tick: the server's 1 s maintenance on the second, then the pilot, then the targets. */
 static void tick(Run r, List<Mover> movers) {
  W.now++;
  if (W.now % AirSupportOps.MAINT_EVERY == 0) AirSupportOps.tick(srv);
  Object pl = SupportDrivers.pilot(r.sid);
  if (pl != null && r.s.state != AirSupportSortie.GONE) {
   if (r.jet == null && !(pl instanceof HeliPilot)) r.jet = jet(r.s.driver, r.hull.pos);
   if (pl instanceof GaPilot gp) flyGa(r, gp); else if (pl instanceof TacPilot tp) flyTac(r, tp); else if (pl instanceof HeliPilot hp) flyHeli(r, hp);
   Vec3 at = r.hull.pos; r.minAgl = Math.min(r.minAgl, at.y - GROUND);
   r.nan |= !Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z);
  }
  for (Mover m : movers) if (W.ships.contains(m.s)) m.step(DT);
 }

 static void mark(int iff, int code, Vec3 at) { var m = new RadioMarkSnap(); m.iff = iff; m.code = code; m.x = at.x; m.y = at.y; m.z = at.z;
  m.affiliation = RadioMarkSnap.AFF_HOSTILE; m.createdTick = W.now; RadioNetSavedData.get(W).marks.add(m); }

 // ---------------- one whole sortie
 static void sortie(int type) {
  fresh();
  String N = NAME[type] + TAG;
  ServerPlayer pl = new ServerPlayer("pilot" + type, W, 0, 64, 0); pl.inv.cheques = 100;
  ServerPlayer mate = new ServerPlayer("mate" + type, W, 50, 64, 0); RadioNetFeed.NET.put(1234, List.of(mate.getUUID()));
  Vec3 home = new Vec3(0, 64, 0);
  String say = AirSupportOps.summonAs(pl, 1234, type, home, true);
  Run r = new Run(); r.type = type; r.s = AirSupportOps.ownedBy(pl.getUUID());
  ck(say.startsWith("§a") && r.s != null && pl.inv.cheques == 80, N + " summoned, 20 paid: " + say);
  if (r.s == null) return;
  r.sid = r.s.shipId; r.hull = byId(r.sid); r.jdam = r.s.blueprint.equals("noxes-jdam"); r.cbu = r.s.blueprint.equals("jh17-cbu");
  boolean air = r.s.driver == GaSupport.TAC;
  ck(r.hull != null && Math.abs(r.hull.pos.y - (64 + AirSupportOps.SPAWN_UP)) < 1e-6, N + " spawned 300 m over the summon point");
  // the world: enemy 1 (marked later) with two decoys between it and home, enemy 2 far from every mark (call only)
  List<Mover> movers = new ArrayList<>();
  TestShip e1, e2, friend, player;
  if (air) {
   e1 = ship(901, 3300, 430, 1500, "noxes"); friend = ship(902, 3050, 420, 1350, "noxes"); W.friends.add(902L); player = ship(903, 3100, 440, 1420, null);
   e2 = ship(904, -4200, 460, -1500, "noxes");
   movers.add(new Mover(e1, 350, 60)); movers.add(new Mover(friend, 250, 60)); movers.add(new Mover(player, 200, 55)); movers.add(new Mover(e2, 300, 60));
  } else {
   e1 = ship(901, 800, 66, 450, "T72"); friend = ship(902, 690, 66, 380, "IFV"); W.friends.add(902L); player = ship(903, 660, 66, 340, null);
   e2 = ship(904, -1100, 66, -900, "T72");
   movers.add(new Mover(e1, 30, 3)); movers.add(new Mover(e2, 25, 2));
  }
  r.enemies.addAll(List.of(901L, 904L)); r.decoys.addAll(List.of(902L, 903L));
  Vec3 mark1 = e1.pos;
  long t0 = r.s.startTick; double orbitMax = 0; double tMark = 60, tFirstE1 = -1, tKill = -1, tCall = -1, tCallDone = -1, tBack = -1, tRtb = -1;
  Vec3 callPoint = null; double setupClosest = 1e9, startDist = -1, setupEnd = -1, setupFar = 0, setupHome = 0;
  double rtbDist = -1, goneDist = -1, goneAt = -1; int shotsAtRtb = -1, shotsAtDone = -1; String probe = null, callSay = null;
  String quiet = null, afterCall = null, rtbFire = null;
  int limit = (int) (AirSupportOps.LOITER_TICKS + 20 * 120);
  for (int k = 0; k < limit && r.s.state != AirSupportSortie.GONE; k++) {
   tick(r, movers);
   double t = secs(r);
   GaSupport g = SupportDrivers.supportOf(r.s.driver, r.sid);
   if (g == null) continue;
   if (t < tMark) {
    if (quiet == null && !(g.shots == 0 && r.picked.isEmpty())) quiet = t + " s";
    if (r.s.reached[2] >= 0 && t > 45) orbitMax = Math.max(orbitMax, g.centreDist);
   }
   if (Math.abs(t - tMark) < 1e-9) mark(1234, 11, mark1);
   if (tFirstE1 < 0 && t >= tMark && !r.shots.isEmpty()) tFirstE1 = t;
   // enemy 1 destroyed 25 s after the first shot at it (or at 260 s): it and its mark go away
   if (tKill < 0 && (tFirstE1 >= 0 && t >= tFirstE1 + 25 || t >= 260)) {
    tKill = t; W.ships.remove(e1); RadioNetSavedData.get(W).marks.removeIf(m -> m.code == 11);
    ck(tFirstE1 >= 0, N + " attacked the marked enemy on its own before 260 s");
    ck(r.picked.contains(901L), N + " picked the marked enemy: " + r.picked);
   }
   if (tKill >= 0 && tCall < 0 && t >= tKill + 15) {
    tCall = t; callPoint = e2.pos; startDist = flat(r.hull.pos, e2.pos); callSay = AirSupportOps.strikeAt(pl, 1234, e2.pos, HOUR[type]);
    ck(callSay.startsWith("§a") && g.striking(), N + " takes the call on enemy 2: " + callSay);
   }
   if (tCall >= 0 && tCallDone < 0 && g.calls() > 0) { tCallDone = t; shotsAtDone = r.shots.size(); }
   // RW-3, fighter: where it enters 2.5 km of the call point once positioned (a dogfight's first shot says little about the ingress)
   if (air && tCall >= 0 && r.airEntry == null && !g.settingUp() && callPoint != null && flat(r.hull.pos, callPoint) <= 2500) r.airEntry = tv(r.hull.pos);
   if (g.settingUp() && callPoint != null) {
    setupClosest = Math.min(setupClosest, flat(r.hull.pos, callPoint));
    setupFar = Math.max(setupFar, flat(r.hull.pos, callPoint)); setupHome = Math.max(setupHome, flat(r.hull.pos, home));
   }
   if (tCall >= 0 && setupEnd < 0 && !g.settingUp()) setupEnd = t;
   if (tCallDone >= 0 && tBack < 0 && t >= tCallDone + 2 && g.centreDist >= 0 && g.centreDist <= ORBIT[type]) tBack = t;
   if (afterCall == null && tCallDone >= 0 && t > tCallDone + 15 && r.s.state == AirSupportSortie.LOITER && r.lastShotTick == W.now) afterCall = t + " s";
   if (probe == null && tCall >= 0 && t >= tCall + 10) probe = AirSupportOps.status(srv, true);
   if (tRtb < 0 && r.s.state == AirSupportSortie.RTB) { tRtb = t; rtbDist = flat(r.hull.pos, home); shotsAtRtb = r.shots.size(); }
   if (tRtb >= 0 && r.s.state != AirSupportSortie.GONE) {
    if (rtbFire == null && r.shots.size() != shotsAtRtb) rtbFire = t + " s";
    goneDist = flat(r.hull.pos, home); goneAt = t;
   }
  }
  // ---- gates
  ck(quiet == null, N + " no marks: orbit only, no target, no shot" + (quiet == null ? "" : " (broke at " + quiet + ")"));
  ck(afterCall == null, N + " after the call: no more shots (nothing marked)" + (afterCall == null ? "" : " (shot at " + afterCall + ")"));
  ck(rtbFire == null, N + " returning: no shot" + (rtbFire == null ? "" : " (shot at " + rtbFire + ")"));
  ck(r.wrongTarget.isEmpty(), N + " every shot at an enemy: " + r.wrongTarget);
  ck(r.outside.isEmpty(), N + " every shot inside its weapon envelope: " + (r.outside.size() > 5 ? r.outside.subList(0, 5) : r.outside));
  ck(r.s.state == AirSupportSortie.GONE && "返航离场".equals(r.s.endWhy), N + " sortie ended by flying away: " + r.s.endWhy);
  for (int i = 0; i < AirSupportSortie.MILESTONES.size(); i++) ck(r.s.reached[i] >= 0, N + " milestone " + AirSupportSortie.MILESTONES.get(i));
  ck(r.s.reached[5] >= r.s.reached[4], N + " call completes after the first shot");
  for (int i = 1; i < AirSupportSortie.MILESTONES.size(); i++) if (r.s.reached[i] >= 0 && r.s.reached[i - 1] >= 0 && i != 3 && i != 4)
   ck(r.s.reached[i] >= r.s.reached[i - 1], N + " milestone order " + AirSupportSortie.MILESTONES.get(i - 1) + " -> " + AirSupportSortie.MILESTONES.get(i));
  double arrive = (r.s.reached[2] - t0) / 20.0;
  ck(arrive <= 45, N + " in orbit within 45 s: " + arrive);
  ck(orbitMax <= ORBIT[type], N + " orbit stays within " + ORBIT[type] + " m of the summon point: " + Math.round(orbitMax));
  ck(Collections.disjoint(r.picked, r.decoys), N + " never picks the friendly AI or the player vehicle: " + r.picked);
  ck(r.picked.contains(904L), N + " picked the called enemy");
  ck(tCallDone >= 0 && tCallDone - tCall <= 240, N + " call from " + HOUR[type] + " o'clock complete within 240 s (positioning first): " + (tCallDone - tCall));
  // RW-3: it really came in from the chosen side (bearing from the called enemy to the aircraft when it first fired on it)
  TacV ingAt = air ? r.airEntry : r.firstOnE2;
  double ingErr = ingAt == null || callPoint == null ? 999
      : Math.toDegrees(ingAt.sub(tv(callPoint)).flat().unit().angle(SupportOrbit.hourDir(HOUR[type])));
  ck(ingErr <= 40, N + (air ? " entered the call area from " : " attacked from ") + HOUR[type] + " o'clock: off by " + Math.round(ingErr) + "°");
  double setupR = r.s.driver == GaSupport.HELI ? SupportOrbit.SETUP_HELI : air ? SupportOrbit.SETUP_FIGHTER : SupportOrbit.SETUP_JET;
  ck(setupClosest >= Math.min(0.5 * setupR, startDist) - 100, N + " went round, not over the target, while positioning: closest " + Math.round(setupClosest)
     + " m (started " + Math.round(startDist) + " m out)");
  // RW-3b (user 11-05 "飞的超级远，GPS 上都看不到，过了很久才飞回来"): quick and close positioning
  double setupT = setupEnd < 0 ? 999 : setupEnd - tCall;
  ck(setupT < SupportOrbit.SETUP_GIVE_UP - 1, N + " reached the " + HOUR[type] + " o'clock side before the give-up: " + Math.round(setupT) + " s");
  if (!air) ck(setupT <= 60, N + " positioned within 60 s: " + Math.round(setupT) + " s");
  if (!air) ck(tCallDone >= 0 && tCallDone - tCall <= 90, N + " directed call done within 90 s: " + Math.round(tCallDone - tCall) + " s");
  double setupLimit = r.jdam ? 1750 : Math.max(startDist, setupR) + 300;
  ck(setupFar <= setupLimit, N + " positioning range limit " + Math.round(setupLimit) + " m: "
     + Math.round(setupFar) + " m (start " + Math.round(startDist) + ", circle " + Math.round(setupR) + ")");
  boolean shotE2 = false; for (String s : r.shots) if (s.split(" ")[2].equals("904")) shotE2 = true;
  ck(shotE2, N + " fired on the called enemy");
  ck(tBack >= 0 && tBack - tCallDone <= 120, N + " back in orbit within 120 s after the call: " + (tBack < 0 ? "never" : String.valueOf(tBack - tCallDone)));
  ck(Math.abs(tRtb - AirSupportOps.LOITER_TICKS / 20.0) <= 1.01, N + " fuel out at 8 min: " + tRtb);
  ck(goneAt - tRtb <= SupportOrbit.GONE_TIME + 1, N + " gone within 61 s of fuel out: " + (goneAt - tRtb));
  ck(goneDist >= rtbDist + 800, N + " flew away: " + Math.round(rtbDist) + " -> " + Math.round(goneDist) + " m from the summon point");
  ck(W.purged.contains(r.sid) && !AirSupportHulls.contains(r.sid) && AirSupportOps.ownedBy(pl.getUUID()) == null, N + " hull removed, no longer a support hull");
  ck(AirSupportLedger.get(W).open.isEmpty() && pl.inv.cheques == 80, N + " ledger settled, no refund after a full sortie");
  ck(pl.chat.stream().anyMatch(c -> c.contains("返航离场")), N + " owner told it left");
  ck(r.fullMag, N + " magazine full at every plan (unlimited ammunition)");
  for (var e : r.minGap.entrySet()) ck(e.getValue() >= gap(e.getKey(), r.s.driver) - 0.05,
    N + " " + e.getKey() + " paced by its planner despite unlimited rounds: closest " + e.getValue() + " s >= " + gap(e.getKey(), r.s.driver));
  ck(!r.nan && r.minAgl >= (r.s.driver == GaSupport.HELI ? HeliPilot.FLOOR_CLEAR - 1e-6 : 20), N + " never into the ground (lowest " + Math.round(r.minAgl) + " m AGL), no NaN");
  List<String> fuel = pl.chat.stream().filter(c -> c.contains("[队友机]")).toList();
  ck(fuel.size() == 5 && fuel.get(0).contains("04:00（50%）") && fuel.get(1).contains("02:00（25%）") && fuel.get(2).contains("01:00（13%）")
     && fuel.get(3).contains("00:30（6%）") && fuel.get(4).contains("燃油耗尽") && fuel.stream().allMatch(c -> c.contains(r.s.label())),
     N + " fuel reminders 50% / 2 min / 1 min / 30 s / out, once each: " + fuel);
  ck(mate.chat.stream().filter(c -> c.contains("[队友机]")).toList().equals(fuel), N + " same-net radio user gets the same reminders");
  ck(probe != null && probe.contains("累计开火") && probe.contains("到达盘旋✓") && probe.contains(r.s.label()), N + " /radar_support probe shows milestones and fire: " + probe);
  int nShots = r.shots.size();
  Map<String, Integer> kinds = new TreeMap<>(); for (String s : r.shots) kinds.merge(s.split(" ")[1], 1, Integer::sum);
  // GA-8b (user 11-06 log: server 40-56 ticks behind, "这一轮没打出去" twice then the call void): two full sticks even so
  if (STALL_EVERY > 0 && r.cbu) ck(kinds.getOrDefault("bomb", 0) >= 2 * GaPlanner.CBU_STICK - 2, N + " lays its sticks through server stalls: " + kinds);
  OUT.append(String.format(Locale.ROOT, "%-11s orbit<=%4.0fm arrive %3.0fs | E1 first shot %5.1fs | call %5.1fs from %2d o'clock (start %4.0fm) -> positioned %+5.1fs (<=%4.0fm from target, <=%4.0fm from home) -> done %+5.1fs (ingress off %3.0f°) -> orbit %+5.1fs | RTB %5.1fs -> gone %+5.1fs at %4.0fm | shots %s%n",
    N, orbitMax, arrive, tFirstE1, tCall, HOUR[type], startDist, setupEnd - tCall, setupFar, setupHome, tCallDone - tCall, ingErr, tBack - tCallDone, tRtb, goneAt - tRtb, goneDist, kinds));
 }

 // ---------------- the in-game self test, flown
 static void selftest(int type) {
  fresh();
  String N = NAME[type];
  ServerPlayer op = new ServerPlayer("op" + type, W, 0, 64, 0);
  String say = AirSupportOps.selftest(op, type, 4000 + type);
  Run r = new Run(); r.type = type; r.s = AirSupportOps.ownedBy(op.getUUID());
  ck(say.startsWith("§a") && r.s != null && r.s.selftest, N + " selftest starts: " + say);
  if (r.s == null) return;
  r.sid = r.s.shipId; r.hull = byId(r.sid); r.jdam = r.s.blueprint.equals("noxes-jdam"); r.cbu = r.s.blueprint.equals("jh17-cbu");
  long target = r.s.selftestTargets.get(0); r.enemies.add(target);
  List<Mover> movers = new ArrayList<>();
  if (r.s.driver == GaSupport.TAC) movers.add(new Mover(byId(target), 250, 60));
  int limit = (int) (AirSupportOps.SELFTEST_TICKS + 20 * 120);
  for (int k = 0; k < limit && r.s.state != AirSupportSortie.GONE; k++) tick(r, movers);
  String verdict = op.chat.isEmpty() ? "" : op.chat.get(op.chat.size() - 1);
  ck(verdict.contains("自检 PASS"), N + " selftest verdict PASS: " + verdict);
  List<String> fuel = op.chat.stream().filter(c -> c.contains("[队友机]")).toList();
  ck(fuel.size() == 5 && fuel.get(0).contains("02:00（67%）") && fuel.get(1).contains("01:30（50%）") && fuel.get(2).contains("01:00（33%）")
     && fuel.get(3).contains("00:30（17%）") && fuel.get(4).contains("燃油耗尽"), N + " 3 min selftest fuel reminders in order, once each: " + fuel);
  ck(W.purged.contains(r.sid) && W.purged.contains(target), N + " selftest removes aircraft and target");
  ck(r.wrongTarget.isEmpty() && r.outside.isEmpty(), N + " selftest shots at the target inside the envelope: " + r.wrongTarget + r.outside);
  long fired = r.s.reached[4], done = r.s.reached[5];
  ck(fired >= 0 && done >= fired, N + " selftest call completes only after it fired: fire " + fired + " done " + done);
  OUT.append(String.format(Locale.ROOT, "%-11s selftest: %s%n", N, verdict.replace("§a", "").replace("§c", "")));
 }

 public static void main(String[] a) {
  for (int type = 0; type < NAME.length; type++) { sortie(type); selftest(type); }
  // GA-8b: jh17-cbu again with the main thread stalling 0.3 s every 0.5 s (VS keeps flying the hull)
  STALL_EVERY = 10; STALL_STEPS = 6; TAG = " stalled"; sortie(4); STALL_EVERY = 0; TAG = "";
  System.out.print(OUT);
  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : new LinkedHashSet<>(FAIL)) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS r6_sim " + n + " assertions");
 }
}
'''


def sources(overrides=None):
    files = dict(R6.S)
    for k in ('ai/tac/HeliPlanner.java', 'ai/tac/TacPlanner.java'):
        files.pop(P + k, None)
    # targets that move: the hull's velocity is what the planners lead
    files[P + 'TestShip.java'] = ('package com.yourname.radaraddon;\npublic class TestShip { public final long id; public net.minecraft.world.phys.Vec3 pos, '
                                  'vel = net.minecraft.world.phys.Vec3.ZERO; public String name;\n public TestShip(long id, double x, double y, double z, String name) '
                                  '{ this.id = id; pos = new net.minecraft.world.phys.Vec3(x, y, z); this.name = name; } }')
    files[P + 'vs2/VsPhysics.java'] = files[P + 'vs2/VsPhysics.java'].replace(
        'public static net.minecraft.world.phys.Vec3 pointVelocity(Object s, net.minecraft.world.phys.Vec3 p) { return net.minecraft.world.phys.Vec3.ZERO; }',
        'public static net.minecraft.world.phys.Vec3 pointVelocity(Object s, net.minecraft.world.phys.Vec3 p) { return s == null ? net.minecraft.world.phys.Vec3.ZERO : ((com.yourname.radaraddon.TestShip) s).vel; }')
    assert '.vel; }' in files[P + 'vs2/VsPhysics.java']
    files[P + 'ai/tac/GaPilot.java'] = files[P + 'ai/tac/GaPilot.java'].replace('static final double CRUISE = 55; }', 'static final double CRUISE = 55; static final int ROCKET_EVERY = 3; }')
    files[P + 'ai/tac/HeliPilot.java'] = files[P + 'ai/tac/HeliPilot.java'].replace('HeliPilot(int k)', 'static final double FLOOR_CLEAR = 6; HeliPilot(int k)')
    for rel in R6.REAL + PLANNERS:
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    files[P + 'ai/tac/R6Sim.java'] = SIM
    return files


def run(files):
    javac, java = R6.jdk()
    with tempfile.TemporaryDirectory(prefix='r6sim-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        r = subprocess.run([java, '-ea', '-cp', d, 'com.yourname.radaraddon.ai.tac.R6Sim'], capture_output=True, text=True)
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


if __name__ == '__main__':
    code, out = run(sources())
    print(out.strip())
    assert code == 0, out
    if '--quick' in sys.argv:
        sys.exit(0)
    expect_fail('no egress on RTB', mutate('ai/tac/SupportOrbit.java', '\t\tif (rtb && egress != null) return egress;\n', ''), 'flew away')
    expect_fail('fuel-out never returns', mutate('radionet/AirSupportOps.java', '            if (s.state == AirSupportSortie.LOITER && now >= s.untilTick) {',
                                                 '            if (false) {'), 'sortie ended by flying away')
    expect_fail('fighter magazine not topped up', mutate('ai/tac/GaSupport.java', '\t\tp.far = TacPilot.FAR_ROUNDS;\n', ''), 'noxes-FOX2 magazine full')
    expect_fail('GA call target kept after the pass', mutate('ai/tac/GaSupport.java', '''			if (striking && shots > shotsAtCall) {
				p.fixed = null;''', '''			if (striking && shots > shotsAtCall) {'''), 'jh17 after the call: no more shots')
    expect_fail('aborted pass ends the call', mutate('ai/tac/GaSupport.java', 'if (striking && shots > shotsAtCall) {', 'if (striking) {'), 'jh17 selftest call completes only after it fired')
    expect_fail('no positioning for a direction', mutate('ai/tac/GaSupport.java', 'setup = SupportOrbit.validHour(ingressHour);', 'setup = false;'), 'attacked from 7')
    expect_fail('GA-8b reverted (1/20 s window, no catch-up)', mutate('ai/tac/GaPlanner.java', 'boolean behind = p.bombs < n && along > slot + window && along <= (n - 1) / 2.0 * step + window;', 'boolean behind = false; window = Math.max(2, p.vel.flat().len() / 20.0 + 1);'), 'lays its sticks through server stalls')
    expect_fail('setup circle far again', mutate('ai/tac/SupportOrbit.java', 'SETUP_JET = 1250, SETUP_FIGHTER = 2000,', 'SETUP_JET = 2500, SETUP_FIGHTER = 3000,'), 'directed call done within 90 s')
    expect_fail('straight across the target', mutate('ai/tac/SupportOrbit.java', 'if (Math.abs(d) <= SETUP_STEP) return setupPoint(target, hour, dist);', 'if (true) return setupPoint(target, hour, dist);'), 'went round, not over the target')
    expect_fail('player vehicles allowed', mutate('ai/tac/GaSupport.java', '\t\tif (!aiHull && !pvp) return false;\n', ''), 'never picks the friendly AI or the player vehicle')
    print('ALL r6_sim checks done')
