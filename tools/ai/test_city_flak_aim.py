#!/usr/bin/env python3
"""PL-016 S4b fixes (user 11-06 after testing the town flak: rounds hit the houses by the guns, heavy guns to a timed fuze, 35..90
degrees only, guns in chunks that do not tick fired rounds that stood still and all flew when a player came back).

Part 1 - the real CityFlakAim (pure): elevation gate, the solved shot meets a moving target (checked by an independent tick
simulator written here, not CityFlakAim.at), the timed fuze tick, the path points.
Part 2 - the real CampaignCityFlak + CampaignCityFlakShot + CityFlakVerdict + CityFlakAim + CityGun compiled against stubs of
Minecraft/Forge and of the campaign classes they call (this is also the javac symbol check of those game files), then fired:
  a heavy shot carries CBC's timed fuze set to the solved tick, is made CityFlakAim.OUT out of the muzzle, lives past its fuze;
  under 35 degrees no shot, and the next aircraft up high is taken instead; a gun in a chunk that is not entity-ticking neither
  fires nor builds up rounds (one shot when the chunk ticks again); a wall by the muzzle or a block on the way holds fire, a block
  off the path does not; a path into a chunk that does not tick holds fire; light guns keep the proximity fuze (CampaignGepardGun).
Mutants of the sources must fail. Needs only a JDK.
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
REAL = {
    'com/yourname/radaraddon/campaign/city/CityFlakAim.java': J / 'campaign/city/CityFlakAim.java',
    'com/yourname/radaraddon/campaign/city/CityFlakVerdict.java': J / 'campaign/city/CityFlakVerdict.java',
    'com/yourname/radaraddon/campaign/CampaignCityFlak.java': J / 'campaign/CampaignCityFlak.java',
    'com/yourname/radaraddon/campaign/CampaignCityFlakShot.java': J / 'campaign/CampaignCityFlakShot.java',
    'com/yourname/radaraddon/campaign/CityGun.java': J / 'campaign/CityGun.java',
    'com/yourname/radaraddon/campaign/CampaignStrikeFlak.java': J / 'campaign/CampaignStrikeFlak.java',   # STRIKE-2 (pure Java)
}

STUBS = {
    # ---- Minecraft / Forge (only what the files call; behaviour where the test needs it) ----
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO = new Vec3(0, 0, 0); public final double x, y, z;
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public Vec3 add(Vec3 v) { return new Vec3(x + v.x, y + v.y, z + v.z); }
  public Vec3 add(double a, double b, double c) { return new Vec3(x + a, y + b, z + c); }
  public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }
  public Vec3 scale(double s) { return new Vec3(x * s, y * s, z * s); }
  public double length() { return Math.sqrt(x * x + y * y + z * z); }
  public double lengthSqr() { return x * x + y * y + z * z; }
  public Vec3 normalize() { double l = length(); return l < 1.0e-4 ? ZERO : scale(1 / l); }
  public double distanceTo(Vec3 v) { return subtract(v).length(); }
  public double distanceToSqr(Vec3 v) { return subtract(v).lengthSqr(); }
  public String toString() { return String.format("(%.2f, %.2f, %.2f)", x, y, z); } }''',
    'net/minecraft/world/phys/HitResult.java': '''package net.minecraft.world.phys;
public class HitResult { public enum Type { MISS, BLOCK, ENTITY } final Type t; final Vec3 at;
  public HitResult(Type t, Vec3 at) { this.t = t; this.at = at; }
  public Type getType() { return t; } public Vec3 getLocation() { return at; } }''',
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public class BlockPos { final int x, y, z; public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
  public static BlockPos containing(net.minecraft.world.phys.Vec3 v) { return new BlockPos((int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z)); }
  public int getX() { return x; } public int getY() { return y; } public int getZ() { return z; } }''',
    'net/minecraft/world/level/ClipContext.java': '''package net.minecraft.world.level;
public class ClipContext { public enum Block { COLLIDER, OUTLINE } public enum Fluid { NONE, ANY }
  public final net.minecraft.world.phys.Vec3 from, to;
  public ClipContext(net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, Block k, Fluid f, net.minecraft.world.entity.Entity e) { from = a; to = b; } }''',
    'net/minecraft/world/level/levelgen/Heightmap.java': '''package net.minecraft.world.level.levelgen;
public class Heightmap { public enum Types { MOTION_BLOCKING_NO_LEAVES } }''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
public class CompoundTag { public final java.util.Map<String, Object> m = new java.util.HashMap<>();
  public void putInt(String k, int v) { m.put(k, v); } public void putLong(String k, long v) { m.put(k, v); }
  public int getInt(String k) { Object o = m.get(k); return o instanceof Integer i ? i : 0; } public boolean contains(String k) { return m.containsKey(k); } }''',
    'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public class ResourceLocation { final String s; public ResourceLocation(String a, String b) { s = a + ":" + b; }
  public String toString() { return s; } public boolean equals(Object o) { return o instanceof ResourceLocation r && r.s.equals(s); } public int hashCode() { return s.hashCode(); } }''',
    'net/minecraft/world/item/Item.java': '''package net.minecraft.world.item;
public class Item { public final String id; public Item(String id) { this.id = id; } }''',
    'net/minecraft/world/item/Items.java': '''package net.minecraft.world.item;
public class Items { public static final Item AIR = new Item("minecraft:air"); }''',
    'net/minecraft/world/item/BlockItem.java': '''package net.minecraft.world.item;
public class BlockItem extends Item { final Object block; public BlockItem(String id, Object block) { super(id); this.block = block; }
  public Object getBlock() { return block; } }''',
    'net/minecraft/world/item/ItemStack.java': '''package net.minecraft.world.item;
public class ItemStack { public static final ItemStack EMPTY = new ItemStack((Item) null); public final Item item; net.minecraft.nbt.CompoundTag tag;
  public ItemStack(Item i) { item = i; } public boolean isEmpty() { return item == null; }
  public net.minecraft.nbt.CompoundTag getOrCreateTag() { if (tag == null) tag = new net.minecraft.nbt.CompoundTag(); return tag; }
  public net.minecraft.nbt.CompoundTag getTag() { return tag; } }''',
    'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
public class Entity { public double xo, yo, zo; public net.minecraft.world.phys.Vec3 pos = net.minecraft.world.phys.Vec3.ZERO;
  final net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
  public void setPos(double x, double y, double z) { pos = new net.minecraft.world.phys.Vec3(x, y, z); }
  public net.minecraft.nbt.CompoundTag getPersistentData() { return data; } }''',
    'net/minecraft/world/entity/projectile/Projectile.java': '''package net.minecraft.world.entity.projectile;
public class Projectile extends net.minecraft.world.entity.Entity { public net.minecraft.world.phys.Vec3 shotDir; public float shotSpeed;
  public void shoot(double x, double y, double z, float v, float spread) { shotDir = new net.minecraft.world.phys.Vec3(x, y, z).normalize(); shotSpeed = v; } }''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer { }''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import net.minecraft.world.phys.*;
public class ServerLevel { public long time; public final java.util.List<ServerPlayer> players = new java.util.ArrayList<>();
  public final java.util.Set<Long> solid = new java.util.HashSet<>(); public java.util.function.Predicate<net.minecraft.core.BlockPos> ticking = p -> true;
  public final java.util.List<net.minecraft.world.entity.Entity> added = new java.util.ArrayList<>();
  public static long key(int x, int y, int z) { return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF); }
  public long getGameTime() { return time; } public java.util.List<ServerPlayer> players() { return players; }
  public boolean night; public boolean isNight() { return night; } public int getSeaLevel() { return 63; }   // STRIKE-2 altitude rule (user 11-10)
  public boolean isPositionEntityTicking(net.minecraft.core.BlockPos p) { return ticking.test(p); }
  public boolean isLoaded(net.minecraft.core.BlockPos p) { return true; }
  public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z) { return 64; }
  public boolean addFreshEntity(net.minecraft.world.entity.Entity e) { added.add(e); return true; }
  public HitResult clip(net.minecraft.world.level.ClipContext c) { Vec3 d = c.to.subtract(c.from); int n = (int) Math.ceil(d.length() * 20) + 1;
    for (int i = 0; i <= n; i++) { Vec3 p = c.from.add(d.scale(i / (double) n));
      if (solid.contains(key((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)))) return new HitResult(HitResult.Type.BLOCK, p); }
    return new HitResult(HitResult.Type.MISS, c.to); } }''',
    'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries;
public class ForgeRegistries { public static final Reg ITEMS = new Reg();
  public static class Reg { public final java.util.Map<net.minecraft.resources.ResourceLocation, net.minecraft.world.item.Item> m = new java.util.HashMap<>();
    public net.minecraft.world.item.Item getValue(net.minecraft.resources.ResourceLocation r) { return m.getOrDefault(r, net.minecraft.world.item.Items.AIR); } } }''',
    'net/minecraftforge/fml/ModList.java': '''package net.minecraftforge.fml;
public class ModList { static final ModList I = new ModList(); public static java.util.Set<String> LOADED = new java.util.HashSet<>();
  public static ModList get() { return I; } public boolean isLoaded(String id) { return LOADED.contains(id); } }''',
    'net/minecraftforge/fml/common/Mod.java': '''package net.minecraftforge.fml.common;
public @interface Mod { @interface EventBusSubscriber { String modid(); } }''',
    'net/minecraftforge/eventbus/api/SubscribeEvent.java': '''package net.minecraftforge.eventbus.api;
public @interface SubscribeEvent { }''',
    'net/minecraftforge/event/level/ExplosionEvent.java': '''package net.minecraftforge.event.level;
public class ExplosionEvent { public static class Detonate { public Object getLevel() { return null; } public Ex getExplosion() { return null; } }
  public static class Ex { public net.minecraft.world.phys.Vec3 getPosition() { return null; } } }''',
    'net/minecraftforge/event/level/LevelEvent.java': '''package net.minecraftforge.event.level;
public class LevelEvent { public static class Unload { public Object getLevel() { return null; } } }''',
    # ---- the campaign classes the flak calls ----
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final String MOD_ID = "radaraddon"; public static final Log LOGGER = new Log();
  public static class Log { public final java.util.List<String> lines = new java.util.ArrayList<>(); public void info(String f, Object... a) { lines.add(f + java.util.Arrays.toString(a)); } } }''',
    'com/yourname/radaraddon/aps/CiwsVsTargeting.java': '''package com.yourname.radaraddon.aps;
import net.minecraft.world.phys.Vec3;
public class CiwsVsTargeting { public record Aim(long shipId, Vec3 pos, Vec3 velTick, boolean aircraft, double dist) {} }''',
    'com/yourname/radaraddon/campaign/CampaignSavedData.java': '''package com.yourname.radaraddon.campaign;
public class CampaignSavedData { public long clock; public boolean enabled = true; public static CampaignSavedData D = new CampaignSavedData();
  public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l) { return D; } }''',
    'com/yourname/radaraddon/campaign/CampaignCityData.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCityData { public static final int BUILDING = 1, BUILT = 2, GUNS_UNKNOWN = -1;
  public int[] state = {BUILT}, x = {0}, ey = {64}, z = {0}, radius = {100}, gunState = {1};
  public static CampaignCityData D = new CampaignCityData(); public static CampaignCityData get(net.minecraft.server.level.ServerLevel l) { return D; } }''',
    'com/yourname/radaraddon/campaign/CampaignCityBuild.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCityBuild { public static boolean undoing(int slot) { return false; } }''',
    'com/yourname/radaraddon/campaign/CampaignCitySiege.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCitySiege { public static boolean enabled(CampaignSavedData d) { return true; }
  public static boolean taken(net.minecraft.server.level.ServerLevel l, int s) { return false; }
  public static boolean capital(CampaignCityData cd, int s) { return true; }
  public static int mainOf(net.minecraft.server.level.ServerLevel l, int zone) { return -1; }
  public static int zoneOf(int s) { return s % 4; } public static boolean besieged(int s) { return false; } }''',
    'com/yourname/radaraddon/campaign/CampaignCityGuns.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCityGuns { public static java.util.List<CityGun> GUNS = new java.util.ArrayList<>();
  public static java.util.List<CityGun> all(net.minecraft.server.level.ServerLevel l) { return GUNS; } }''',
    'com/yourname/radaraddon/campaign/CampaignFront.java': '''package com.yourname.radaraddon.campaign;
public class CampaignFront { static double flat(net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); } }''',
    'com/yourname/radaraddon/campaign/CampaignIntel.java': '''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.*;
public class CampaignIntel { public static net.minecraft.world.phys.Vec3 playerPos(ServerPlayer p) { return new net.minecraft.world.phys.Vec3(0, 200, 0); }
  public static boolean exempt(CampaignSavedData d, ServerPlayer p) { return false; } public static long playerShip(ServerPlayer p) { return 7; }
  public static boolean airborne(ServerLevel l, ServerPlayer p) { return true; } }''',
    'com/yourname/radaraddon/campaign/CampaignCiws.java': '''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
public class CampaignCiws { public static java.util.List<CiwsVsTargeting.Aim> AIR = new java.util.ArrayList<>();
  public static CiwsVsTargeting.Aim pickAir(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 m, long keep, double range, java.util.function.Predicate<CiwsVsTargeting.Aim> ok) {
    CiwsVsTargeting.Aim best = null;
    for (CiwsVsTargeting.Aim a0 : AIR) { double d = m.distanceTo(a0.pos()); if (d > range) continue; CiwsVsTargeting.Aim a = new CiwsVsTargeting.Aim(a0.shipId(), a0.pos(), a0.velTick(), a0.aircraft(), d);
      if (!ok.test(a)) continue; if (a.shipId() == keep) return a; if (best == null || a.dist() < best.dist()) best = a; }
    return best; } }''',
    # vs2 loaded-only world ray (spark qShWKCxNww): the stub walks the stub level's solid set like clip() above
    'com/yourname/radaraddon/vs2/WorldShipRayHit.java': '''package com.yourname.radaraddon.vs2;
public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location, boolean hitBlock) { public boolean miss() { return !hitBlock; } }''',
    'com/yourname/radaraddon/vs2/WorldShipRayClip.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*;
public final class WorldShipRayClip { public static WorldShipRayHit clipWorld(net.minecraft.server.level.ServerLevel l, Vec3 a, Vec3 b) {
  HitResult h = l.clip(new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, null));
  return new WorldShipRayHit(h.getLocation(), h.getType() != HitResult.Type.MISS); } }''',
    'com/yourname/radaraddon/campaign/CampaignGepardGun.java': '''package com.yourname.radaraddon.campaign;
import net.minecraft.world.phys.Vec3;
public class CampaignGepardGun { static final double SPEED = 7.0;
  static final net.minecraft.resources.ResourceLocation PROXIMITY = new net.minecraft.resources.ResourceLocation("createbigcannons", "proximity_fuze");
  public static final java.util.List<Vec3[]> LIGHT = new java.util.ArrayList<>();
  static boolean fire(net.minecraft.server.level.ServerLevel l, Vec3 muzzle, Vec3 aim, boolean air, double range, long source) { LIGHT.add(new Vec3[]{muzzle, aim}); return true; }
  public static boolean friendlyInLine(net.minecraft.server.level.ServerLevel l, Vec3 m, Vec3 aim, long t) { return false; }
  public static void effects(net.minecraft.server.level.ServerLevel l, Vec3 m, Vec3 d) { } }''',
}

HARNESS = r'''import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.item.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

public class FlakAimTest {
  static int checks;
  static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

  // ---- an independent CBC-like flight: move, then drag (speed x (1 - c)), then gravity ----
  static double[] fly(double[] u, double s, double g, double c, double t) {
    double x = 0, y = 0, z = 0, vx = u[0] * s, vy = u[1] * s, vz = u[2] * s; int n = (int) t;
    for (int k = 0; k < n; k++) { x += vx; y += vy; z += vz; vx *= 1 - c; vy *= 1 - c; vz *= 1 - c; vy -= g; }
    double f = t - n; return new double[]{x + vx * f, y + vy * f, z + vz * f}; }

  public static class Shell extends net.minecraft.world.entity.projectile.Projectile {
    public ItemStack fuze; public int life; public boolean tracer;
    public void setFuze(ItemStack f) { fuze = f; } public void setLifetime(int n) { life = n; } public void setTracer(boolean b) { tracer = b; } }
  public static class ShellBlock { public Object getProjectile(Object level, ItemStack s) { return new Shell(); } }

  static ServerLevel world() { ServerLevel l = new ServerLevel(); l.players.add(new ServerPlayer()); return l; }
  static void reset(ServerLevel l) { CampaignCityFlak.unload(new net.minecraftforge.event.level.LevelEvent.Unload() { public Object getLevel() { return l; } });
    CampaignGepardGun.LIGHT.clear(); l.added.clear(); l.time = (l.time + 19) / 20 * 20; }   // the next step refreshes the towns
  /** Runs the flak from clock 0 for n ticks (refresh at 0, a step every 5). */
  static void run(ServerLevel l, int n) { for (int i = 0; i < n; i++) { CampaignSavedData.D.clock = l.time; CampaignCityFlak.tick(l, CampaignSavedData.D); l.time++; } }
  static CiwsVsTargeting.Aim air(long id, double x, double y, double z, double vx, double vy, double vz) {
    return new CiwsVsTargeting.Aim(id, new Vec3(x, y, z), new Vec3(vx, vy, vz), true, 0); }

  public static void main(String[] a) {
    // ---------------- part 1: CityFlakAim ----------------
    check(Math.abs(CityFlakAim.elevation(1, 1, 0) - 45) < 1e-9 && Math.abs(CityFlakAim.elevation(0, 5, 0) - 90) < 1e-9, "elevation in degrees");
    double t35 = Math.tan(Math.toRadians(35));
    check(CityFlakAim.elevOk(100, 100 * t35 + 1e-6, 0) && !CityFlakAim.elevOk(100, 100 * t35 - 0.05, 0) && CityFlakAim.ELEV_MIN == 35, "the gate is 35 degrees up");
    check(CityFlakAim.elevOk(0, 50, 0) && !CityFlakAim.elevOk(100, -5, 0), "straight up is fine, under the horizon is not");
    // the solved shot meets the target (heavy: 8 b/t, g 0.04, drag 0.01; light: 7 b/t, g 0.025, drag 0.01)
    double[][] cases = {{100, 200, 30, 1.5, 0, -1}, {40, 250, -10, 0, 0, 0}, {60, 120, 0, 0, 0, 0}, {0, 330, 0, 0, 0, 0}, {-120, 150, 80, 2, 0.2, -1.5}};
    for (double[] k : cases) for (int h = 0; h < 2; h++) {
      double s = h == 0 ? 8 : 7, g = h == 0 ? 0.04 : 0.025;
      double[] sol = CityFlakAim.solve(k[0], k[1], k[2], k[3], k[4], k[5], s, g, 0.01, 200);
      check(sol != null, "a target in reach is solved");
      double al = Math.sqrt(sol[0] * sol[0] + sol[1] * sol[1] + sol[2] * sol[2]);
      double[] r = fly(new double[]{sol[0] / al, sol[1] / al, sol[2] / al}, s, g, 0.01, sol[3]);
      double mx = k[0] + k[3] * sol[3] - r[0], my = k[1] + k[4] * sol[3] - r[1], mz = k[2] + k[5] * sol[3] - r[2];
      double miss = Math.sqrt(mx * mx + my * my + mz * mz);
      check(miss < 1.0, "the round meets the target (miss " + miss + " at t " + sol[3] + ")");
    }
    // out of reach: straight up a heavy round tops out near 360 blocks (8 b/t, drag 0.01, g 0.04); a fast leaver is never caught
    // (a brute-force search over every elevation and bearing comes no nearer than 50 blocks to the second one)
    check(CityFlakAim.solve(0, 400, 0, 0, 0, 0, 8, 0.04, 0.01, 1000) == null, "above the round's ceiling: no shot");
    check(CityFlakAim.solve(180, 200, 60, 3, -0.5, 0, 8, 0.04, 0.01, 110) == null, "a target the round cannot catch: no shot");
    check(CityFlakAim.solve(0, 790, 0, 0, 0, 0, 8, 0, 0.01, 1000) != null && CityFlakAim.solve(0, 820, 0, 0, 0, 0, 8, 0, 0.01, 1000) == null, "drag: never past 800 blocks");
    check(CityFlakAim.solve(0, 500, 0, 0, 0, 0, 8, 0.04, 0.01, 110) == null, "past the longest flight: no shot");
    double tFlat = CityFlakAim.solve(0, 400, 0, 0, 0, 0, 8, 0, 0.01, 1000)[3];
    check(Math.abs(tFlat - Math.log(1 - 400 * 0.01 / 8) / Math.log(0.99)) < 0.05, "flight time with drag: ln(1 - d c / v) / ln(1 - c)");
    // the timed fuze
    check(CityFlakAim.fuze(37.4) == 37 && CityFlakAim.fuze(37.6) == 38, "the fuze: the nearest tick");
    check(CityFlakAim.fuze(0.4) == CityFlakAim.FUZE_MIN && CityFlakAim.fuze(9999) == 495, "the fuze within 3..495");
    // the path
    double[] sol = CityFlakAim.solve(150, 250, 0, 0, 0, 0, 8, 0.04, 0.01, 200);
    double[][] pts = CityFlakAim.path(sol[0], sol[1], sol[2], 8, 0.04, 0.01, sol[3]);
    double al = Math.sqrt(sol[0] * sol[0] + sol[1] * sol[1] + sol[2] * sol[2]);
    check(pts.length > 10 && Math.abs(Math.sqrt(pts[0][0] * pts[0][0] + pts[0][1] * pts[0][1] + pts[0][2] * pts[0][2]) - CityFlakAim.OUT) < 1e-9, "the path starts OUT along the aim");
    double[] last = pts[pts.length - 1], end = fly(new double[]{sol[0] / al, sol[1] / al, sol[2] / al}, 8, 0.04, 0.01, sol[3]);
    double gap = Math.sqrt(Math.pow(end[0] - last[0], 2) + Math.pow(end[1] - last[1], 2) + Math.pow(end[2] - last[2], 2));
    check(gap >= CityFlakAim.CLEAR - 1e-6 && gap < CityFlakAim.CLEAR + 9, "the path stops CLEAR short of the meeting (" + gap + ")");
    for (int i = 1; i < pts.length; i++) { double[] q = pts[i], p0 = pts[i - 1];
      check(Math.sqrt(Math.pow(q[0] - p0[0], 2) + Math.pow(q[1] - p0[1], 2) + Math.pow(q[2] - p0[2], 2)) <= 8.01, "path points a tick apart at most"); }

    // ---------------- part 2: the real flak, fired ----------------
    ForgeRegistries.ITEMS.m.put(new ResourceLocation("cbcmoreshells", "antiair_he_shell"), new BlockItem("cbcmoreshells:antiair_he_shell", new ShellBlock()));
    ForgeRegistries.ITEMS.m.put(new ResourceLocation("createbigcannons", "shrapnel_shell"), new BlockItem("createbigcannons:shrapnel_shell", new ShellBlock()));
    ForgeRegistries.ITEMS.m.put(new ResourceLocation("createbigcannons", "timed_fuze"), new Item("createbigcannons:timed_fuze"));
    ForgeRegistries.ITEMS.m.put(new ResourceLocation("createbigcannons", "proximity_fuze"), new Item("createbigcannons:proximity_fuze"));
    net.minecraftforge.fml.ModList.LOADED.add("cbcmoreshells");
    ServerLevel l = world();
    CityGun heavyGun = new CityGun(0, true, 0, 0, CityGun.HEAVY, 0, 70, 0, true);
    Vec3 m = new Vec3(0.5, 70.5, 0.5);
    CampaignCityGuns.GUNS.clear(); CampaignCityGuns.GUNS.add(heavyGun);

    // A. a heavy shot: CBCMS shell, timed fuze at the solved tick, made OUT out of the muzzle, lives past its fuze
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(11, 100, 270, 30, 1, 0, -0.5));
    run(l, 1);
    check(l.added.size() == 1 && l.added.get(0) instanceof Shell, "the heavy gun fires one shell (" + l.added.size() + ")");
    Shell sh = (Shell) l.added.get(0);
    double[] want = CityFlakAim.solve(100 - m.x, 270 - m.y, 30 - m.z, 1, 0, -0.5, 8, 0.04, 0.01, 110);
    check(sh.fuze != null && sh.fuze.item.id.equals("createbigcannons:timed_fuze"), "the heavy shell carries CBC's timed fuze");
    int timer = sh.fuze.getOrCreateTag().getInt("FuzeTimer");
    check(timer == CityFlakAim.fuze(want[3] - CityFlakAim.OUT / 8), "FuzeTimer = the solved meeting tick less the start offset (" + timer + " vs " + want[3] + ")");
    check(timer > 25 && timer < 80, "the timer is in ticks for a ~210-block shot (" + timer + ")");
    check(sh.life >= timer + 20, "the shell lives past its fuze");
    check(Math.abs(sh.pos.distanceTo(m) - CityFlakAim.OUT) < 1e-6, "the shell is made OUT out of the muzzle (" + sh.pos + ")");
    double cos = sh.shotDir.x * want[0] + sh.shotDir.y * want[1] + sh.shotDir.z * want[2];
    check(cos / Math.sqrt(want[0] * want[0] + want[1] * want[1] + want[2] * want[2]) > 0.99999, "shot along the solved aim");
    check(sh.pos.subtract(m).normalize().subtract(sh.shotDir).length() < 1e-6, "made on the line it is shot along");
    // B. no CBCMS: the shrapnel shell, still timed
    reset(l); net.minecraftforge.fml.ModList.LOADED.clear(); run(l, 1);
    check(l.added.size() == 1 && ((Shell) l.added.get(0)).fuze.item.id.equals("createbigcannons:timed_fuze"), "the shrapnel fallback is timed too");
    net.minecraftforge.fml.ModList.LOADED.add("cbcmoreshells");
    // C. under 35 degrees: no shot; with an aircraft up high as well, that one is taken
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(12, 200, 120, 0, 0, 0, 0));   // ~14 degrees, ~200 out
    run(l, 40);
    check(l.added.isEmpty(), "under 35 degrees up: no shot (" + l.added.size() + ")");
    CampaignCiws.AIR.add(air(13, 40, 330, 0, 0, 0, 0));   // farther (~262) but ~81 degrees up
    reset(l); run(l, 1);
    check(l.added.size() == 1 && ((Shell) l.added.get(0)).shotDir.y > 0.9, "the next aircraft, high up, is taken instead");
    // a target just over 35 degrees diving: its meeting point (the barrel's aim) is under 35 - no shot
    double[] dive = CityFlakAim.solve(150, 113, 0, 0, -2.5, 0, 8, 0.04, 0.01, 110);
    check(dive != null && CityFlakAim.elevOk(150, 113, 0) && !CityFlakAim.elevOk(dive[0], dive[1], dive[2]), "the diving case: target over 35, aim under");
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(14, m.x + 150, m.y + 113, m.z, 0, -2.5, 0)); run(l, 1);
    check(l.added.isEmpty(), "the barrel's aim under 35 degrees: no shot");
    // D. the gun's chunk not ticking: no fire and nothing piles up; when it ticks again, one round, then the normal gap
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(11, 100, 270, 30, 0, 0, 0));
    l.ticking = p -> !(p.getX() >> 4 == 0 && p.getZ() >> 4 == 0);
    run(l, (int) CityFlakVerdict.EVERY + 20);
    check(l.added.isEmpty(), "a gun in a chunk that is not entity-ticking does not fire");
    String said = com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.get(com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.size() - 1);
    check(said.contains("炮位区块未加载 ") && !said.contains("炮位区块未加载 0") && said.contains("有目标 0"), "it does not even look for a target there, and the town's line says why (" + said + ")");
    l.ticking = p -> true;
    run(l, 5);
    check(l.added.size() == 1, "back in a ticking chunk: one round, not the ones it would have fired (" + l.added.size() + ")");
    run(l, 50);
    check(l.added.size() == 1, "then the normal 60-tick gap");
    // E. the path through a chunk that does not tick (the target's): no shot
    reset(l); l.ticking = p -> p.getY() < 150 || p.getY() >= 180; run(l, 40);   // a band on the way; the muzzle and the meeting tick
    check(l.added.isEmpty(), "a round would fly into a chunk that does not tick: held");
    l.ticking = p -> true;
    // F. a wall by the muzzle on the line of fire holds the gun; a block off the line does not
    reset(l);
    double[] s2 = CityFlakAim.solve(100 - m.x, 270 - m.y, 30 - m.z, 0, 0, 0, 8, 0.04, 0.01, 110);
    double sl = Math.sqrt(s2[0] * s2[0] + s2[1] * s2[1] + s2[2] * s2[2]);
    Vec3 wall = m.add(s2[0] / sl * 1.2, s2[1] / sl * 1.2, s2[2] / sl * 1.2);
    l.solid.add(ServerLevel.key((int) Math.floor(wall.x), (int) Math.floor(wall.y), (int) Math.floor(wall.z)));
    run(l, 40);
    check(l.added.isEmpty(), "a block by the muzzle on the line of fire: held");
    l.solid.clear(); l.solid.add(ServerLevel.key(-2, 71, -2)); l.solid.add(ServerLevel.key(-1, 70, 0));
    reset(l); run(l, 1);
    check(l.added.size() == 1, "blocks beside the pit, off the line: it fires");
    // G. a building on the way (40 blocks out along the real path) holds fire
    l.solid.clear(); reset(l);
    double[][] p2 = CityFlakAim.path(s2[0], s2[1], s2[2], 8, 0.04, 0.01, s2[3]);
    double[] q = p2[5];
    l.solid.add(ServerLevel.key((int) Math.floor(m.x + q[0]), (int) Math.floor(m.y + q[1]), (int) Math.floor(m.z + q[2])));
    run(l, 40);
    check(l.added.isEmpty(), "a block on the round's way: held");
    l.solid.clear();
    // H. light guns: proximity (CampaignGepardGun.fire), from OUT out, same elevation gate
    CityGun lightGun = new CityGun(0, true, 1, 1, CityGun.LIGHT, 0, 70, 0, true);
    CampaignCityGuns.GUNS.clear(); CampaignCityGuns.GUNS.add(lightGun);
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(11, 60, 200, 20, 0, 0, 0)); run(l, 1);
    check(CampaignGepardGun.LIGHT.size() == 1 && l.added.isEmpty(), "a light gun fires through CampaignGepardGun (proximity fuze kept)");
    check(Math.abs(CampaignGepardGun.LIGHT.get(0)[0].distanceTo(m) - CityFlakAim.OUT) < 1e-6, "a light round is made OUT out too");
    reset(l); CampaignCiws.AIR.clear(); CampaignCiws.AIR.add(air(12, 300, 120, 0, 0, 0, 0)); run(l, 40);
    check(CampaignGepardGun.LIGHT.isEmpty(), "a light gun under 35 degrees: no shot");
    System.out.println("CityFlakAim + CampaignCityFlak checks=" + checks + " PASS");
  }
}
'''

MUTANTS = {
    'campaign/city/CityFlakAim.java': {
        'gate-0': ('ELEV_MIN = 35;', 'ELEV_MIN = 0;'),
        'gate-wrong-way': ('return elevation(dx, dy, dz) >= ELEV_MIN;', 'return elevation(dx, dy, dz) >= -ELEV_MIN;'),
        'no-drag': ('Math.max(0, 1 - c);', '1;'),
        'no-lead': ('ax += px + vx * t - r[0]; ay += py + vy * t - r[1]; az += pz + vz * t - r[2];', 'ax += px - r[0]; ay += py - r[1]; az += pz - r[2];'),
        'no-drop-fix': ('ax += px + vx * t - r[0]; ay += py + vy * t - r[1]; az += pz + vz * t - r[2];', 'ax = px + vx * t; ay = py + vy * t; az = pz + vz * t;'),
        'fuze-floor': ('long n = Math.round(t);', 'long n = (long) Math.floor(t) + 1;'),
        'out-0': ('OUT = 2.0, CLEAR', 'OUT = 0.0, CLEAR'),
        'path-to-end': ('if (gone > total - CLEAR) break;', 'if (gone > total) break;'),
    },
    'campaign/CampaignCityFlak.java': {
        'fire-unticked': ('if (!l.isPositionEntityTicking(BlockPos.containing(m))) { c[CityFlakVerdict.IDLE]++; continue; }', ''),
        'no-path-check': ('if (path != 0) {', 'if (false) {'),
        'path-ignores-ticking': ('if (!l.isPositionEntityTicking(BlockPos.containing(next))) return CityFlakVerdict.PATH_IDLE;', ''),
        'path-skips-muzzle-leg': ('Vec3 prev = m;', 'Vec3 prev = m.add(pts[0][0], pts[0][1], pts[0][2]);'),
        'no-target-angle': ('int no = !CityFlakAim.elevOk(d.x, d.y, d.z) ? CityFlakVerdict.ANGLE : ', 'int no = '),
        'no-aim-angle': ('if (!CityFlakAim.elevOk(sol[0], sol[1], sol[2])) {', 'if (false) {'),
        'from-muzzle': ('.scale(CityFlakAim.OUT));', '.scale(0));'),
    },
    'campaign/CampaignCityFlakShot.java': {
        'proximity-heavy': ('Item timed = ForgeRegistries.ITEMS.getValue(TIMED);', 'Item timed = null;'),
        'fuze-ignores-out': ('CityFlakAim.fuze(t - CityFlakAim.OUT / HEAVY_SPEED)', 'CityFlakAim.fuze(t + 3)'),
        'short-life': ('Math.max((int) Math.ceil(range / HEAVY_SPEED), timer) + 20', '(int) Math.ceil(range / HEAVY_SPEED / 4)'),
    },
}


def javac():
    home = os.environ.get('JAVA_HOME')
    for c in ([Path(home) / 'bin/javac'] if home else []) + [Path(shutil.which('javac') or 'javac')]:
        if c and (c.exists() or shutil.which(str(c))):
            return str(c)
    sys.exit('needs a JDK (javac)')


def build(tmp, override=None):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    for rel, path in REAL.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        text = path.read_text(encoding='utf-8')
        if override and rel.endswith(override[0]):
            old, new = override[1]
            if old not in text:
                return 'mutant anchor missing: ' + old[:60]
            text = text.replace(old, new, 1)
        p.write_text(text, encoding='utf-8')
    (src / 'FlakAimTest.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    files = [str(f) for f in src.rglob('*.java')]
    r = subprocess.run([javac(), '-Xmaxerrs', '100000', '-Xlint:none', '-encoding', 'UTF-8', '-d', str(out)] + files, capture_output=True, text=True)
    if r.returncode != 0:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))
    java = str(Path(javac()).with_name('java'))
    r = subprocess.run([java, '-ea', '-cp', str(out), 'FlakAimTest'], capture_output=True, text=True, timeout=120)
    if r.returncode == 0:
        return None
    lines = [x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up')]
    return 'FAIL ' + ' | '.join(lines[:3])[:600]


def main():
    with tempfile.TemporaryDirectory() as tmp:
        bad = build(tmp)
        if bad:
            print(bad)
            sys.exit(1)
        print('real sources: PASS')
        survivors = []
        for f, ms in MUTANTS.items():
            for name, edit in ms.items():
                res = build(tmp, (f, edit))
                if res is None:
                    survivors.append(name)
                elif res.startswith('mutant anchor') or res.startswith('COMPILE'):
                    print('mutant', name, 'broken:', res[:400])
                    survivors.append(name + ' (broken)')
                else:
                    print('mutant', name, 'killed')
        if survivors:
            print('SURVIVED:', survivors)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
