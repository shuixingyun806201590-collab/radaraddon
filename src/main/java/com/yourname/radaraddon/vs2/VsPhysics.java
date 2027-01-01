package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vs2.facade.ForceBus;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class VsPhysics {
   public static boolean craftAero(Object subject,Object value,int phase){return CraftAeroImplicit.bridge(subject,value,phase);}
   public static double craftAeroResponse(long id,int axis){return CraftAeroImplicit.response(id,axis);}
   public static double craftAeroArm(long id,int axis){return CraftAeroImplicit.arm(id,axis);}
   public static void craftAeroLease(long shipId,boolean live){CraftAeroImplicit.lease(shipId,live);}

   private static final String[] SET_STATIC_NAMES = new String[]{"setStatic", "setIsStatic", "setPhysicallyStatic"};
   private static final String[] NESTED_SHIP_GETTERS = new String[]{"getPhysShip", "getShipData", "asPhysShip"};
   /** 每个具体类解析一次 setStatic 系列方法（含未命中），不再每次调用都抛 NoSuchMethodException。 */
   private static final ClassValue<Method[]> SET_STATIC_METHODS = new ClassValue<>() {
      @Override
      protected Method[] computeValue(Class<?> type) {
         return resolveSetStaticMethods(type);
      }
   };
   /**
    * 外部显式 {@link #setStatic}(true) 的船（活动冻结 / 竞技场 AI 待命等）。
    * 施力唤醒（{@link #wake}、{@link ShipQosManager#ensureAwakeForControl}）与 QoS 自动解冻都不得清这些船的 static；
    * 只有外部 setStatic(false) 或管理员一键解冻会释放。
    */
   private static final Set<Long> STATIC_HOLDS = ConcurrentHashMap.newKeySet();

   private VsPhysics() {
   }

   /**
    * IB-1 按方块状态给 VS 方块质量 kg（{@code mass} 返回 null = 不管，交给 VS 数据包 / 默认）：模组构造时调（VS 在注册表齐了以后才排序）。
    * 注册失败（VS 版本不对等）只记日志，方块照默认质量。
    */
   public static void registerBlockMass(String id, java.util.function.Function<net.minecraft.world.level.block.state.BlockState, Double> mass) {
      try {
         VsBlockMass.register(id, mass);
      } catch (Throwable t) {
         org.slf4j.LoggerFactory.getLogger("radaraddon").warn("VS block mass provider '{}' not registered: {}", id, t.toString());
      }
   }

   /** GT-1 R3：同上，另给 {@code noShipCollision} 命中的状态在 VS 物理里当空气（只管船体碰撞；原版实体碰撞 / 质量照旧）。 */
   public static void registerBlockMass(String id, java.util.function.Function<net.minecraft.world.level.block.state.BlockState, Double> mass,
         @Nullable java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> noShipCollision) {
      try {
         VsBlockMass.register(id, mass, noShipCollision);
      } catch (Throwable t) {
         org.slf4j.LoggerFactory.getLogger("radaraddon").warn("VS block mass provider '{}' not registered: {}", id, t.toString());
      }
   }

   /** Current VS seat or deck contact; unlike shipAt, this accepts entities in world coordinates. */
   @Nullable
   public static Object entityShip(net.minecraft.world.entity.Entity entity) {
      return VsEntityShip.of(entity);
   }

   /** Exact VS riding association, without the position/AABB fallbacks used by entityShip. */
   @Nullable
   public static Object mountedShip(net.minecraft.world.entity.Entity entity) {
      if (entity == null || !isLiveLevel(entity.level())) return null;
      Object ship = VsMountedShip.of(entity);
      return ship != null && shipId(ship) > 0 && !knownElsewhere(entity.level(), ship) ? ship : null;
   }

   /** Test-control authority must come from the current seat, never deck contact or a nearby world AABB. */
   @Nullable
   public static Object seatedShip(net.minecraft.world.entity.Entity rider) {
      if (rider == null || !isLiveLevel(rider.level())) return null;
      net.minecraft.world.entity.Entity passenger = rider;
      // Guard malformed mount cycles. Normal Create/VS seats take one edge; nested contraptions may take several.
      for (int depth = 0; depth < 32; depth++) {
         net.minecraft.world.entity.Entity seat = passenger.getVehicle();
         if (seat == null || seat.isRemoved() || seat.level() != rider.level()) return null;
         Object ship = VsMountedShip.of(passenger);
         if (ship == null && isShipyardBlock(rider.level(), seat.blockPosition())) {
            ship = shipAt(rider.level(), seat.blockPosition());
         }
         if (ship != null) {
            Object loaded = loadedShipById(rider.level(), shipId(ship));
            if (loaded != null && isShipInDimension(rider.level(), loaded)) return loaded;
         }
         passenger = seat;
      }
      return null;
   }

   /** World origin for visual packets. A Create seat can retain a shipyard position while the rider crosses regions. */
   public static Vec3 viewerPosition(net.minecraft.world.entity.player.Player viewer) {
      var seat = viewer.getVehicle();
      if (seat != null && isShipyardBlock(viewer.level(), seat.blockPosition())) {
         var ship = shipAt(viewer.level(), seat.blockPosition());
         Vec3 at = pointToWorld(ship, seat.position(), false);
         if (at != null) return at;
      }
      return viewer.position();
   }

   @Nullable
   public static Object shipAt(Level level, BlockPos pos) {
      Object loaded = VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
      return loaded != null ? loaded : VS2ReflectionHelper.getShipManagingPos(level, pos);
   }

   public static List<Object> allShips(Level level) {
      List<Object> list = VS2ReflectionHelper.getAllShips(level);
      return list == null ? Collections.emptyList() : list;
   }

   // Unlike a best-effort diagnostic snapshot, an unavailable world must never mean "no ships".
   static boolean terrainFootprint(ServerLevel level, it.unimi.dsi.fastutil.longs.LongOpenHashSet set, int margin) {
      try {
         var dimension = org.valkyrienskies.mod.common.VSGameUtilsKt.getDimensionId(level);
         for (var ship : org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips()) {
            if (!dimension.equals(ship.getChunkClaimDimension()) || isStaticNow(ship)) continue;
            if (!GiantTerrain.cover(set,worldBounds(ship),ship.getVelocity().length(),margin)) return false;
         }
         return true;
      } catch (RuntimeException | LinkageError unavailable) {
         return false;
      }
   }

   /** Read the current dimension's loaded hulls without touching terrain or the global saved-ship index. */
   public static List<Object> loadedShips(Level level) {
      List<Object> ships = VS2ReflectionHelper.loadedShipSnapshot(level);
      if (ships.isEmpty()) return ships;
      String dimension = levelDimension(level);
      ships.removeIf(ship -> dimension == null || !dimension.equals(shipDimension(ship)));
      return ships;
   }

   private static final java.util.concurrent.atomic.AtomicLong wheelSkips = new java.util.concurrent.atomic.AtomicLong();

   public static void wheelSkipped() { wheelSkips.incrementAndGet(); }
   static long skippedWheels() { return wheelSkips.get(); }

   // The downstream ray requires FULL columns. A visible but unloading holder is not enough.
   private static boolean wheelColumns(net.minecraft.server.level.ServerLevel level, Vec3 a, Vec3 b) {
      if (a == null || b == null || !(a.distanceToSqr(b) <= 64 * 64)) return false;
      int x0 = net.minecraft.util.Mth.floor(Math.min(a.x, b.x) - .001) >> 4;
      int z0 = net.minecraft.util.Mth.floor(Math.min(a.z, b.z) - .001) >> 4;
      int x1 = net.minecraft.util.Mth.floor(Math.max(a.x, b.x) + .001) >> 4;
      int z1 = net.minecraft.util.Mth.floor(Math.max(a.z, b.z) + .001) >> 4;
      for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++)
         if (level.getChunkSource().getChunkNow(x, z) == null) return false;
      return true;
   }

   public static boolean wheelRayReady(net.minecraft.server.level.ServerLevel level, Vec3 from, Vec3 to) {
      if (!wheelColumns(level, from, to)) return false;
      int count = VS2ReflectionHelper.prepareRayShips(level, from, to);
      for (int i = 0; i < count; i++) {
         if (!(VS2ReflectionHelper.rayShip(i) instanceof org.valkyrienskies.core.api.ships.Ship ship)) return false;
         var inverse = ship.getWorldToShip();
         var a = inverse.transformPosition(from.x, from.y, from.z, new org.joml.Vector3d());
         var b = inverse.transformPosition(to.x, to.y, to.z, new org.joml.Vector3d());
         if (!wheelColumns(level, new Vec3(a.x, a.y, a.z), new Vec3(b.x, b.y, b.z))) return false;
      }
      return true;
   }

   /** Current dimension only. Return one extra count on overflow, never copy the saved-ship list.
    * A rotating window keeps the expensive identity/velocity work bounded in busy areas. */
   public static int loadedShipsIn(net.minecraft.server.level.ServerLevel level, AABB area, long[] out, int start) {
      if (!isLiveLevel(level) || area == null || out.length == 0) return 0;
      var dimension = org.valkyrienskies.mod.common.VSGameUtilsKt.getDimensionId(level);
      int seen = 0, count = 0;
      for (var ship : org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips()) {
         if (!dimension.equals(ship.getChunkClaimDimension())) continue;
         var b = ship.getWorldAABB();
         if (b == null || b.maxX() < area.minX || b.minX() > area.maxX || b.maxY() < area.minY
               || b.minY() > area.maxY || b.maxZ() < area.minZ || b.minZ() > area.maxZ) continue;
         if (seen++ < start) continue;
         if (count == out.length) return count + 1;
         out[count++] = ship.getId();
      }
      return count;
   }

   /** Shared VS spatial broadphase, copied because the helper's scratch view is reused. */
   public static List<Object> rayShips(Level level, Vec3 from, Vec3 to) {
      return rayShips(level, from, to, 0);
   }

   public static List<Object> rayShips(Level level, Vec3 from, Vec3 to, double margin) {
      if (!isLiveLevel(level)) return Collections.emptyList();
      int count = VS2ReflectionHelper.prepareRayShips(level, from, to, margin);
      List<Object> ships = new java.util.ArrayList<>(count);
      for (int i = 0; i < count; i++) {
         Object ship = VS2ReflectionHelper.rayShip(i); if (ship != null) ships.add(ship);
      }
      return ships;
   }

   public static long shipId(@Nullable Object ship) {
      return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
   }

   public static double mass(@Nullable Object ship) {
      return VSCompat.getShipMass(ship);
   }

   private static final java.util.concurrent.atomic.AtomicBoolean INERTIA_MASS_WARNED = new java.util.concurrent.atomic.AtomicBoolean();

   /**
    * CVBG-RAIL-1 (review H8): the real mass (kg) like {@link #inertiaMass}, but NaN when it cannot be read instead of
    * falling back to {@link #mass}'s constant 100 t - for callers that must refuse rather than guess. Read only.
    */
   public static double inertiaMassOrNaN(@Nullable Object ship) {
      if (ship == null) return Double.NaN;
      try {
         Method gi = ReflectCache.publicMethod(ship.getClass(), "getInertiaData");
         Object in = gi == null ? null : gi.invoke(ship);
         Method gm = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getMass");
         if (gm == null && in != null) gm = ReflectCache.publicMethod(in.getClass(), "getShipMass");
         Object m = gm == null ? null : gm.invoke(in);
         if (m instanceof Number n && n.doubleValue() > 0 && Double.isFinite(n.doubleValue())) return n.doubleValue();
      } catch (ReflectiveOperationException | RuntimeException e) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsPhysics] inertiaMassOrNaN unreadable on {}", ship.getClass().getName(), e);
      }
      return Double.NaN;
   }

   /**
    * 船的真实质量 kg：VS 2.3 {@code ServerShip.getInertiaData().getMass()}。{@link #mass} 先走 {@code Ship.getMass()}——VS 2.3 没有这个方法，
    * 恒回默认 100000（GV-9 {@code 07ba87c1} 同一处坑）；车轮应力按它分摊就永远按 100 t 算。读不到（不是 VS 船 / API 变了）→ {@link #mass}，
    * 第一次记日志。服务端。
    */
   public static double inertiaMass(@Nullable Object ship) {
      if (ship == null) return mass(null);
      try {
         Method gi = ReflectCache.publicMethod(ship.getClass(), "getInertiaData");
         Object in = gi == null ? null : gi.invoke(ship);
         Method gm = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getMass");
         if (gm == null && in != null) gm = ReflectCache.publicMethod(in.getClass(), "getShipMass");
         Object m = gm == null ? null : gm.invoke(in);
         if (m instanceof Number n && n.doubleValue() > 0 && Double.isFinite(n.doubleValue())) return n.doubleValue();
      } catch (ReflectiveOperationException | RuntimeException e) {
         if (INERTIA_MASS_WARNED.compareAndSet(false, true)) {
            com.mojang.logging.LogUtils.getLogger().warn("[RadarWheel] inertia mass unreadable on {}: {}", ship.getClass().getName(), e.toString());
         }
      }
      return mass(ship);
   }

   @Nullable
   public static Vec3 worldPos(@Nullable Object ship) {
      return ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
   }

   public static org.joml.Quaterniond rotation(Object ship){
      Object rotation=ship==null?null:VS2ShipOps.currentRotation(ship);return rotation instanceof org.joml.Quaterniondc q?new org.joml.Quaterniond(q):new org.joml.Quaterniond();
   }
   public static boolean teleportPose(ServerLevel level,Object ship,Vec3 position,org.joml.Quaterniondc rotation){return VS2ShipOps.teleportShipRotation(level,ship,position,rotation);}

   public static boolean isLiveLevel(Level level) {
      return level != null && VS2ReflectionHelper.isLiveMinecraftLevel(level);
   }

   /** A subscribed rig only. Sample the hull on the same server tick as its live joints. */
   @Nullable
   public static com.yourname.radaraddon.director.NativeHull recordedRig(Level level, long id) {
      if (!isLiveLevel(level) || level.isClientSide || id <= 0) return null;
      var ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips().getById(id);
      if (ship == null || !org.valkyrienskies.mod.common.VSGameUtilsKt.getDimensionId(level).equals(ship.getChunkClaimDimension())) return null;
      var transform = ship.getTransform();
      var p = transform.getPositionInWorld();
      var q = transform.getShipToWorldRotation();
      var pivot=transform.getPositionInShip();
      var scale=transform.getShipToWorldScaling();
      var pose=new com.yourname.radaraddon.director.NativePose(new Vec3(p.x(),p.y(),p.z()),q.x(),q.y(),q.z(),q.w());
      return new com.yourname.radaraddon.director.NativeHull(pose,new Vec3(pivot.x(),pivot.y(),pivot.z()),
            new Vec3(scale.x(),scale.y(),scale.z()));
   }

   /** Indexed local lookup for ticked devices. The Level overload is safe on both sides. */
   @Nullable
   public static org.valkyrienskies.core.api.ships.LoadedShip deviceCarrier(Level level, BlockPos pos) {
      if (!isLiveLevel(level)) return null;
      return org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectManagingPos(level, pos);
   }

   public static Vec3 deviceWorldPoint(org.valkyrienskies.core.api.ships.LoadedShip ship, double x, double y, double z) {
      var p = ship.getTransform().getShipToWorld().transformPosition(x, y, z, new org.joml.Vector3d());
      return new Vec3(p.x, p.y, p.z);
   }

   // Director read path. Use the Level overloads to keep Minecraft client types off this common class.
   // No reflective ship adapter or all-ships snapshot is involved.
   @Nullable
   public static org.valkyrienskies.core.api.ships.ClientShip clientShip(Level level, long id) {
      if (!isLiveLevel(level) || !level.isClientSide || id <= 0) return null;
      var ships = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips();
      return ships.getById(id) instanceof org.valkyrienskies.core.api.ships.ClientShip ship
            && org.valkyrienskies.mod.common.VSGameUtilsKt.getDimensionId(level).equals(ship.getChunkClaimDimension())
            ? ship : null;
   }

   @Nullable
   public static org.valkyrienskies.core.api.ships.ClientShip clientCarrier(net.minecraft.world.entity.Entity rider) {
      if (rider == null || !isLiveLevel(rider.level()) || !rider.level().isClientSide) return null;
      var seat = rider.getVehicle();
      if (seat == null) return null;
      // Query the seat directly. getShipMountedToData would also invoke the detached camera hook.
      if (seat instanceof org.valkyrienskies.mod.common.entity.ShipMountedToDataProvider provider) {
         var mount = provider.provideShipMountedToData(rider, null);
         if (mount != null) return clientShip(rider.level(), mount.getShipMountedTo().getId());
      }
      var ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectManagingPos(
            rider.level(), seat.blockPosition());
      if (ship == null && seat.isPassenger()) ship = org.valkyrienskies.mod.common.VSGameUtilsKt
            .getShipObjectManagingPos(rider.level(), seat.getRootVehicle().blockPosition());
      return ship == null ? null : clientShip(rider.level(), ship.getId());
   }

   @Nullable
   public static org.valkyrienskies.core.api.ships.ClientShip clientShipAt(Level level, BlockPos pos) {
      if (!isLiveLevel(level) || !level.isClientSide) return null;
      var ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectManagingPos(level, pos);
      return ship == null ? null : clientShip(level, ship.getId());
   }

   public static boolean clientShipyard(Level level, Vec3 point) {
      return level != null && level.isClientSide && inShipyard(level,point);
   }

   public static boolean inShipyard(Level level, Vec3 point) {
      return isLiveLevel(level) && org.valkyrienskies.mod.common.VSGameUtilsKt.isBlockInShipyard(level, point);
   }

   /** VS 2.3 getIntersecting copies every match after a full scan. Limit the live iterator at the caller instead. */
   public static Iterable<org.valkyrienskies.core.api.ships.LoadedShip> clientShips(Level level) {
      if (!isLiveLevel(level) || !level.isClientSide) return List.of();
      return org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips();
   }

   @Nullable
   public static Object shipById(Level level, long id) {
      return isLiveLevel(level) && id > 0 ? VS2ReflectionHelper.getShipById(level, id) : null;
   }

   @Nullable
   public static Object loadedShipById(Level level, long id) {
      if (!isLiveLevel(level) || id <= 0) return null;
      Object ship = VS2ReflectionHelper.getLoadedShipById(level, id);
      return isShipInDimension(level, ship) ? ship : null;
   }

   /** ShipWorld spans dimensions. Destructive queries and observer access require a known matching identity. */
   public static boolean isShipInDimension(Level level, @Nullable Object ship) {
      if (!isLiveLevel(level) || ship == null) return false;
      try {
         Method claim = ReflectCache.publicMethod(ship.getClass(), "getChunkClaimDimension");
         Method current = ReflectCache.publicMethod(level.getClass(), "getDimensionId");
         if (claim == null || current == null) return false;
         Object a = claim.invoke(ship), b = current.invoke(level);
         return a instanceof String && b instanceof String && a.equals(b);
      } catch (ReflectiveOperationException | RuntimeException unavailable) { return false; }
   }

   /** VS dimension id of the ship's chunk claim, or null when unknown. */
   @Nullable
   public static String shipDimension(@Nullable Object ship) {
      if (ship == null) return null;
      try {
         Method claim = ReflectCache.publicMethod(ship.getClass(), "getChunkClaimDimension");
         Object a = claim == null ? null : claim.invoke(ship);
         return a == null ? null : String.valueOf(a);
      } catch (ReflectiveOperationException | RuntimeException unavailable) { return null; }
   }

   /** VS dimension id of this level, else its registry key, or null. */
   @Nullable
   public static String levelDimension(@Nullable Level level) {
      if (level == null) return null;
      try {
         Method current = ReflectCache.publicMethod(level.getClass(), "getDimensionId");
         Object b = current == null ? null : current.invoke(level);
         if (b instanceof String s && !s.isEmpty()) return s;
      } catch (ReflectiveOperationException | RuntimeException unavailable) { }
      return level.dimension() == null ? null : level.dimension().location().toString();
   }

   /** DIM-1: the ship is known to be in another dimension than {@code level} (unknown is not elsewhere; see ShipDimGuard). */
   public static boolean knownElsewhere(@Nullable Level level, @Nullable Object ship) {
      return level != null && ship != null && ShipDimGuard.foreign(shipDimension(ship), levelDimension(level));
   }

   public static String shipName(Object ship) { return ship == null ? "" : VS2ReflectionHelper.getShipSlug(ship); }

   @Nullable
   public static AABB worldBounds(Object ship) { return ship == null ? null : VS2ReflectionHelper.getShipAABB(ship); }
   /** Rebuild a server hull's world box from its local bounds and current simulation pose. */
   @Nullable
   public static AABB transformedHullBounds(Object ship) {
      AABB local = localBounds(ship);
      if (local == null) return null;
      try {
         Method getter = ReflectCache.publicMethod(ship.getClass(), "getTransform");
         if (getter == null || !(getter.invoke(ship) instanceof org.valkyrienskies.core.api.ships.properties.ShipTransform pose)) return null;
         org.joml.Vector3d min = new org.joml.Vector3d(), max = new org.joml.Vector3d();
         pose.getShipToWorld().transformAab(local.minX, local.minY, local.minZ,
               local.maxX, local.maxY, local.maxZ, min, max);
         if (!min.isFinite() || !max.isFinite()) return null;
         return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
      } catch (ReflectiveOperationException | RuntimeException unavailable) {
         return null;
      }
   }

   public static boolean isShipyardBlock(Level level, BlockPos pos) {
      return pos != null && VS2ReflectionHelper.isOfficialShipyardChunk(level, pos.getX() >> 4, pos.getZ() >> 4);
   }
   /** Keep the original integer bounds for schematic callbacks. The MC box
    * deliberately widens zero extents and cannot prove a single-block hull. */
   public static Object localVoxelBounds(Object ship) throws ReflectiveOperationException {
      return ship==null ? null : ReflectCache.publicMethod(ship.getClass(),"getShipAABB").invoke(ship);
   }

   @Nullable
   public static AABB localBounds(Object ship) { return ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship); }
   public static Level shipLevel(Level fallback, Object ship) {
      ServerLevel yard = ship == null ? null : VS2ReflectionHelper.getShipyardLevel(ship);
      return yard != null ? yard : fallback;
   }
   static int budgetForMotion(Object ship, double distance, int pressure) {
      try {
         Method v = ReflectCache.publicMethod(ship.getClass(), "getVelocity");
         Method w = ReflectCache.publicMethod(ship.getClass(), "getOmega");
         if (v != null && w != null && v.invoke(ship) instanceof org.joml.Vector3dc velocity
               && w.invoke(ship) instanceof org.joml.Vector3dc omega)
            return IslandScheduler.tier(distance,velocity.length(),omega.length(),pressure);
      } catch (ReflectiveOperationException | RuntimeException ignored) {}
      return 0;
   }

   /** Sleep requires both actual readings. A compatibility fallback of ZERO is not evidence of rest. */
   static boolean stationaryForSleep(Object ship) {
      return stationaryForSleep(ship, false);
   }

   static boolean stationaryForSleep(Object ship, boolean far) {
      try {
         if (ship instanceof org.valkyrienskies.core.api.ships.Ship live) {
            double speed = live.getVelocity().lengthSquared(), omega = live.getOmega().lengthSquared();
            return far ? IdleProof.farBobbingForSleep(speed, omega) : IdleProof.stationary(speed, omega);
         }
         Method v = ReflectCache.publicMethod(ship.getClass(), "getVelocity");
         Method w = ReflectCache.publicMethod(ship.getClass(), "getOmega");
         return v != null && w != null && v.invoke(ship) instanceof org.joml.Vector3dc velocity
               && w.invoke(ship) instanceof org.joml.Vector3dc omega
               && (far ? IdleProof.farBobbingForSleep(velocity.lengthSquared(), omega.lengthSquared())
                       : IdleProof.stationary(velocity.lengthSquared(), omega.lengthSquared()));
      } catch (ReflectiveOperationException | RuntimeException ignored) {
         return false;
      }
   }

   /** Centre-of-mass linear velocity (world, blocks/s); ZERO when unknown. */
   public static Vec3 linearVelocity(@Nullable Object ship) {
      Vec3 v = ship == null ? null : VS2ReflectionHelper.getShipVelocity(ship);
      return v == null ? Vec3.ZERO : v;
   }
   /**
    * LIMB-3 R3d: the ship's centre of mass as a shipyard point (a block's centre at its position + 0.5); null when unknown.
    * VS's inertia data counts a block's integer position as its centre (the transform's positionInShip is that + 0.5, as
    * ReleasePortImpl#setShipPose): real client, a symmetric hexapod's mass read 0.49 off its middle across.
    */
   @Nullable
   public static Vec3 centerOfMassInShip(@Nullable Object ship) {
      Vec3 raw = ship == null ? null : VS2ShipOps.centerOfMassInShip(ship);
      return raw == null ? null : raw.add(0.5, 0.5, 0.5);
   }
   /** Angular velocity (world, rad/s); ZERO when unknown. */
   public static Vec3 angularVelocity(@Nullable Object ship) {
      Vec3 w = ship == null ? null : VS2ReflectionHelper.getShipOmega(ship);
      return w == null ? Vec3.ZERO : w;
   }
   /**
    * RP-1 r2: VS stops carrying {@code e} with the ship it last stood on (its EntityDragger would move a player held by a
    * rope a second time). Both sides; call it every tick while the rope holds the player.
    */
   public static boolean clearShipDrag(net.minecraft.world.entity.Entity e) {
      return VS2ReflectionHelper.clearEntityShipDrag(e);
   }

   public static Vec3 pointVelocity(Object ship, Vec3 worldPoint) {
      return ship == null ? Vec3.ZERO : VS2ReflectionHelper.getPointWorldVelocity(ship, worldPoint);
   }

   /** Client visuals only. The caller owns dest, whose contents are unspecified on failure. */
   public static boolean renderPointToWorld(Object ship, Vec3 local, org.joml.Vector3d dest) {
      return local != null && renderPointToWorld(ship, local.x, local.y, local.z, dest);
   }

   /** Client visuals only. Does not retain the caller's destination or a snapshot of the ship. */
   public static boolean renderPointToWorld(Object ship, double x, double y, double z, org.joml.Vector3d dest) {
      return VS2ReflectionHelper.renderPointToWorld(ship, x, y, z, dest);
   }

   /** render=false uses the simulation transform on both sides of the conversion. */
   @Nullable
   public static Vec3 pointToWorld(Object ship, Vec3 local, boolean render) {
      if (ship == null || local == null) return null;
      if (render) return VS2ReflectionHelper.shipyardPosToWorld(ship, local.x, local.y, local.z);
      Vec3 anchor = worldPos(ship);
      if (anchor == null) return null;
      // Centre the inverse around the ship, not world zero: shipyard coordinates can be huge.
      Vec3 o = VS2ReflectionHelper.worldPosToShipyard(ship, anchor.x, anchor.y, anchor.z);
      Vec3 x = VS2ReflectionHelper.worldPosToShipyard(ship, anchor.x + 1, anchor.y, anchor.z);
      Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship, anchor.x, anchor.y + 1, anchor.z);
      Vec3 z = VS2ReflectionHelper.worldPosToShipyard(ship, anchor.x, anchor.y, anchor.z + 1);
      if (o == null || x == null || y == null || z == null) return null;
      Vec3 relative = inverseBasis(local.subtract(o), x.subtract(o), y.subtract(o), z.subtract(o));
      return relative == null ? null : anchor.add(relative);
   }
   @Nullable
   public static Vec3 pointToLocal(Object ship, Vec3 world, boolean render) {
      if (ship == null || world == null) return null;
      if (!render) return VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
      AABB box = localBounds(ship);
      Vec3 anchor = box == null ? Vec3.ZERO : box.getCenter();
      Vec3 o = pointToWorld(ship, anchor, true);
      Vec3 x = pointToWorld(ship, anchor.add(1, 0, 0), true);
      Vec3 y = pointToWorld(ship, anchor.add(0, 1, 0), true);
      Vec3 z = pointToWorld(ship, anchor.add(0, 0, 1), true);
      if (o == null || x == null || y == null || z == null) return null;
      Vec3 p = inverseBasis(world.subtract(o), x.subtract(o), y.subtract(o), z.subtract(o));
      return p == null ? null : anchor.add(p);
   }
   @Nullable
   public static Vec3 directionToWorld(Object ship, Vec3 local, boolean render) {
      AABB box = localBounds(ship);
      Vec3 anchor = box == null ? Vec3.ZERO : box.getCenter();
      Vec3 a = pointToWorld(ship, anchor, render);
      Vec3 b = local == null ? null : pointToWorld(ship, anchor.add(local), render);
      return a == null || b == null ? null : b.subtract(a);
   }
   @Nullable
   public static Vec3 directionToLocal(Object ship, Vec3 world, boolean render) {
      Vec3 anchor = worldPos(ship);
      if (anchor == null || world == null) return null;
      Vec3 a = pointToLocal(ship, anchor, render), b = pointToLocal(ship, anchor.add(world), render);
      return a == null || b == null ? null : b.subtract(a);
   }
   private static Vec3 inverseBasis(Vec3 p, Vec3 x, Vec3 y, Vec3 z) {
      double det = x.dot(y.cross(z));
      if (!Double.isFinite(det) || Math.abs(det) < 1e-12) return null;
      return new Vec3(p.dot(y.cross(z)) / det, p.dot(z.cross(x)) / det, p.dot(x.cross(y)) / det);
   }

   /**
    * 外部显式切换 static：true 记入静态锁（施力/自动解冻不再清），false 释放静态锁。
    * QoS 通过不持有外部锁的重载同步静态标志。
    */
   public static boolean setStatic(@Nullable Object ship, boolean value) {
      if (ship != null && IdleShipGate.hasSleepers()) IdleShipGate.releaseForTransition(shipId(ship));
      return setStatic(ship, value, true);
   }

   static boolean setStatic(@Nullable Object ship, boolean value, boolean explicitHold) {
      if (!explicitHold) return applyStatic(ship, value);
      if (ship == null) {
         return false;
      } else {
         long id = shipId(ship);
         if (id > 0L) {
            if (value) {
               STATIC_HOLDS.add(id);
            } else {
               STATIC_HOLDS.remove(id);
            }
         }

         return applyStatic(ship, value);
      }
   }

   static Object constraintWorld(Level level) {
      return org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level);
   }

   public static void beforeShipUnload(long id) {
      IdleShipGate.releaseForTransition(id);
   }

   public static boolean isStaticHeld(long shipId) {
      return shipId > 0L && STATIC_HOLDS.contains(shipId);
   }

   /**
    * 11-09 (user: every ground AI, ours and TAOV's own /cai spawn, stood still): the hull went back to TAOV's AI pool (AIPool.discard
    * returned, MixinAIPoolArenaKeep), and TAOV hands its id to the next AI it spawns. A static hold is keyed by ship id and only its
    * owner (a campaign shell, an ace, a heli pilot, the arena, an activity) lets go; if the hull was pooled while held, the next AI
    * on that id inherited the hold, and while held neither the force path nor QoS ever clears static (ShipQosManager.mayClearStatic):
    * the new vehicle could never move. The hold is let go here; the ship's own static flag is left to TAOV and VS. True when one was
    * held. Same class of bug as GV-12 / MS-ID (state kept under a pooled id).
    */
   public static boolean releaseHoldOnPool(long shipId) {
      if (shipId > 0L) for (java.util.function.LongConsumer l : POOLED) {
         try {
            l.accept(shipId);
         } catch (RuntimeException e) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsPhysics] a listener of ship {} going back to the pool failed", shipId, e);
         }
      }
      if (shipId <= 0L || !STATIC_HOLDS.remove(shipId)) return false;
      com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[VsPhysics] ship {} went back to TAOV's pool under a static hold: hold released (the next AI on this id may move)", shipId);
      return true;
   }

   /** 关服：忘掉内存里的外部静态锁（不动船；船的 static 由 VS 存档保留，锁的主人重启后自己管）。 */
   static void releaseAllStaticHolds() {
      STATIC_HOLDS.clear();
   }

   /** 管理员一键解冻用：释放全部外部静态锁，返回原先被锁的船 id（调用方负责放开这些船）。 */
   static List<Long> releaseAllStaticHoldIds() {
      List<Long> ids = new ArrayList<>(STATIC_HOLDS);
      STATIC_HOLDS.removeAll(ids);
      return ids;
   }

   /** VS 侧当前是否 static（读不到按 false）。GRP-1 钩锁绳用它判"固定端"，故公开。 */
   public static boolean isStaticNow(@Nullable Object ship) {
      if (ship == null) return false;
      if (ship instanceof org.valkyrienskies.core.api.ships.ServerShip server) return server.isStatic();
      Method m = ReflectCache.publicMethod(ship.getClass(), "isStatic");
      if (m == null) return false;
      try {
         return Boolean.TRUE.equals(m.invoke(ship));
      } catch (Throwable ignored) {
         return false;
      }
   }

   /** 只切 VS 侧 static（船 + PhysShip + 施力器），不改静态锁。 */
   static boolean applyStatic(@Nullable Object ship, boolean value) {
      if (ship == null) {
         return false;
      } else {
         boolean refill = !value && GiantTerrain.tracking() && isStaticNow(ship);
         boolean ok = invokeSetStatic(ship, value);

         for (String getter : NESTED_SHIP_GETTERS) {
            Method g = ReflectCache.publicMethod(ship.getClass(), getter);
            if (g == null) {
               continue;
            }
            try {
               Object nested = g.invoke(ship);
               if (nested != null && nested != ship && invokeSetStatic(nested, value)) {
                  ok = true;
               }
            } catch (Throwable var9) {
            }
         }

         if (syncForceApplierStatic(ship, value)) {
            ok = true;
         }

         if (ok && refill) GiantTerrain.activated(ship);
         return ok;
      }
   }

   /**
    * 施力前唤醒。手动冻结 / 非法隔离 / 外部静态锁一律不清 static，返回 false（不应继续施力）。
    * 自动冻结与残留 static 由 {@link ShipQosManager#ensureAwakeForControl} 负责（每船节流；非服务端线程只排队）。
    */
   public static boolean wake(@Nullable Object ship) {
      if (ship == null) {
         return false;
      } else {
         long id = shipId(ship);
         if (id > 0L) {
            return ShipQosManager.ensureAwakeForControl(id);
         } else {
            applyStatic(ship, false);
            return true;
         }
      }
   }

   public static boolean wakeById(long shipId) {
      if (shipId <= 0L) {
         return true;
      } else if (!ShipQosManager.ensureAwakeForControl(shipId)) {
         return false;
      } else {
         // A worker only queued the wake. Let the server release all members together.
         if (IdleShipGate.sleeping(shipId)) return true;
         Object ship = resolveShip(shipId);
         if (ship != null) {
            applyStatic(ship, false);
         }

         return true;
      }
   }

   @Nullable
   public static Object attachApplier(@Nullable Object ship) {
      return VSCompat.attachGameTickForceApplier(ship);
   }

   public static void applyForce(@Nullable Object ship, Vec3 forceNewtons) {
      if (ship != null && forceNewtons != null) {
         Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
         if (loaded != null) {
            ship = loaded;
         }
         Object applier = attachApplier(ship);
         VSCompat.applyForceToShip(ship, applier, forceNewtons);
      }
   }

   public static void applyForce(@Nullable Object ship, @Nullable Object applier, Vec3 forceNewtons) {
      if (forceNewtons != null) {
         if (ship != null) {
            Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
            VSCompat.applyForceToShip(loaded != null ? loaded : ship, applier, forceNewtons);
         } else if (applier != null) {
            VSCompat.applyForceViaApplier(applier, forceNewtons);
         }
      }
   }

   /** A blast is one finite impulse, never a thrust command held over consecutive physics frames. */
   public static void applyBlastForce(@Nullable Object ship, Vec3 force) {
      if (ship == null || force == null || !Double.isFinite(force.lengthSqr()) || force.lengthSqr() <= 0) return;
      long id = shipId(ship);
      if (id <= 0 || !wake(ship) || ShipQosManager.shouldBlockForces(id) || !ShipQosManager.mayClearStatic(id)) return;
      RadarShipForceInducer.addBlast(ship, force.x, force.y, force.z);
   }

   public static void applyForceY(@Nullable Object ship, double forceY) {
      applyForce(ship, new Vec3(0.0, forceY, 0.0));
   }

   public static void applyTorque(@Nullable Object ship, @Nullable Object applier, Vec3 torque) {
      if (torque != null) {
         if (ship != null) {
            Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
            if (loaded != null) {
               ship = loaded;
            }
            wake(ship);
            if (applier == null) {
               applier = attachApplier(ship);
            } else {
               ShipForceLedger.bindApplier(applier, ship);
            }
         }

         ForceBus.applyInvariantTorque(ship, applier, torque);
      }
   }

   public static void applyTorque(@Nullable Object ship, Vec3 torque) {
      applyTorque(ship, null, torque);
   }

   private static final java.util.List<java.util.function.LongConsumer> POOLED = new java.util.concurrent.CopyOnWriteArrayList<>();

   private static final java.util.List<java.util.function.Consumer<Object>> DELETING = new java.util.concurrent.CopyOnWriteArrayList<>();

   /**
    * CREW-P1 (card 3.3b): told of every server ship VS is about to delete, while it still exists (transform and claim usable).
    * Called by MixinVsServerDeleteShip at the HEAD of VS's ShipObjectServerWorld.deleteShip, on whatever thread called it.
    */
   public static void onShipDeleting(java.util.function.Consumer<Object> listener) {
      if (listener != null) DELETING.add(listener);
   }

   private static volatile Boolean deleteHookInstalled;

   /**
    * CREW-P1 code review 4: true when MixinVsServerDeleteShip's handler was merged into VS's ship world (Mixin keeps the handler
    * name as a suffix). Looked up once by reflection; false when VS is absent or the class differs - callers then keep polling.
    */
   public static boolean deleteHookInstalled() {
      Boolean b = deleteHookInstalled;
      if (b != null) return b;
      boolean found = false;
      try {
         Class<?> c = Class.forName("org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld", false, VsPhysics.class.getClassLoader());
         for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
            if (m.getName().endsWith("radar$beforeDelete")) {
               found = true;
               break;
            }
         }
      } catch (ClassNotFoundException e) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[VsPhysics] VS ship world class not present: no ship-delete hook");
      } catch (ReflectiveOperationException | LinkageError e) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsPhysics] cannot look for the ship-delete hook", e);
      }
      com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[VsPhysics] ship-delete hook installed: {}", found);
      deleteHookInstalled = found;
      return found;
   }

   /** CREW-P1: the hook's entry. Listener failures are logged with their stack and never stop VS deleting the ship. */
   public static void shipDeleting(@Nullable Object ship) {
      if (ship == null) return;
      for (java.util.function.Consumer<Object> l : DELETING) {
         try {
            l.accept(ship);
         } catch (RuntimeException e) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsPhysics] a listener of ship {} being deleted failed", shipId(ship), e);
         }
      }
   }

   /**
    * AIRC: told of every hull that goes back to TAOV's AI pool (its id is handed to the next AI spawned, so whatever is kept under
    * the id must go: here the water in its chambers). Called where {@link #releaseHoldOnPool} is, on that thread.
    */
   public static void onShipPooled(java.util.function.LongConsumer listener) {
      if (listener != null) POOLED.add(listener);
   }

   /**
    * AIRC-3: the water inside the ship's chambers weighs `weightNewtons` and its centroid lies at (x, y, z) of the shipyard; said
    * once a tick while there is water, and with no weight when it has gone. Put on the ship every physics step by its own inducer
    * (VsFloodInducer): added to whatever else pushes the ship, never waking one that is static. False: the ship is not loaded.
    */
   public static boolean floodLoad(@Nullable Object ship, double weightNewtons, double x, double y, double z) {
      VsFloodInducer f = weightNewtons > 0 ? VsFloodInducer.getOrCreate(ship) : VsFloodInducer.peek(ship);
      if (f == null) return false;
      f.load(weightNewtons, x, y, z);
      return true;
   }

   /**
    * VS speed test (user 11-20, {@code /radar_cruise}): hold this ship at horizontal velocity (vx, vz) m/s with gravity
    * cancelled and spin damped, every physics step, until {@link #cruiseStop}. False: the ship is not loaded.
    */
   public static boolean cruise(@Nullable Object ship, double vx, double vz) {
      if (testFlightActive(shipId(ship))) return false;
      VsCruiseInducer f = VsCruiseInducer.getOrCreate(ship);
      if (f == null) return false;
      f.set(vx, vz);
      return true;
   }

   /** Physics steps the cruising ship got in the last second; -1 when it has no cruise on. */
   public static int cruiseStepsPerSecond(@Nullable Object ship) {
      VsCruiseInducer f = VsCruiseInducer.peek(ship);
      return f == null || !f.active() ? -1 : f.stepsLastSecond();
   }

   /** Ends {@link #cruise}: normal physics (gravity, drag) from the next step. False: no cruise was on. */
   public static boolean cruiseStop(@Nullable Object ship) {
      VsCruiseInducer f = VsCruiseInducer.peek(ship);
      if (f == null || !f.active()) return false;
      f.stop();
      return true;
   }

   /** A test must capture a real pose, never rotation()'s historical identity fallback. */
   @Nullable
   public static org.joml.Quaterniond testFlightRotation(@Nullable Object ship) {
      Object rotation = ship == null ? null : VS2ShipOps.currentRotation(ship);
      if (!(rotation instanceof org.joml.Quaterniondc q)) return null;
      double[] normalized = com.yourname.radaraddon.testflight.TestFlightMath.normalizeQuaternion(
            new double[]{q.x(), q.y(), q.z(), q.w()});
      return normalized == null ? null : new org.joml.Quaterniond(normalized[0], normalized[1], normalized[2], normalized[3]);
   }

   /** Seated test pilot: velocity in world m/s, fixed body-to-world attitude, optional world hover anchor. */
   public static boolean testFlight(@Nullable Object ship, long token, Vec3 velocity,
         org.joml.Quaterniondc attitude, @Nullable Vec3 holdPosition) {
      long id = shipId(ship);
      if (ship == null || id <= 0 || token <= 0 || isStaticHeld(id) || cruiseStepsPerSecond(ship) >= 0) return false;
      if (!wake(ship) || isStaticNow(ship)) return false;
      VsTestFlightInducer controller = VsTestFlightInducer.getOrCreate(ship);
      return controller != null && controller.command(id, token, velocity, attitude, holdPosition);
   }

   /** Only the matching session may release its controller; never clears another rider's newer lease. */
   public static boolean testFlightStop(@Nullable Object ship, long token) {
      VsTestFlightInducer controller = VsTestFlightInducer.peek(ship);
      return controller != null && controller.stop(token);
   }

   /** Physics-thread-safe, bounded-lifetime check used by the opt-in ControlCraft compatibility gate. */
   public static VsRotorInducer rotorController(Object ship) {
      return VsRotorInducer.acquire(ship);
   }

   public static boolean testFlightActive(long shipId) { return VsTestFlightInducer.active(shipId); }

   public static String testFlightError(@Nullable Object ship, long token) {
      long id = shipId(ship);
      if (ship == null || id <= 0) return "未找到已加载的 VS 船体";
      if (isStaticHeld(id) || isStaticNow(ship)) return "船体被固定，请先解除固定或运动学控制";
      if (cruiseStepsPerSecond(ship) >= 0) return "此船正在定向巡航，请先执行 /radar_cruise stop";
      VsTestFlightInducer controller = VsTestFlightInducer.peek(ship);
      return controller == null ? "无法连接 VS 测试控制器" : controller.error(token);
   }

   /** Server stop / world switch: no test lease or native-control suppression survives. */
   public static void clearTestFlights() { VsTestFlightInducer.clear(); }

   /**
    * TURRET-P5: the share of an active turret's weight said under `key` (a ring's or a trunnion's position as a long) weighs
    * `weightNewtons` and its centre lies at (x, y, z) of the shipyard; said once a tick while it holds, and with no weight the
    * moment it does not. Put on the ship every physics step by VsTurretLoadInducer (many keys on one ship; a static ship is
    * never woken). False: nothing was written or taken back - the ship is not loaded, or a share was taken back from a ship
    * that never had one said on it (not an error).
    */
   public static boolean turretLoad(@Nullable Object ship, long key, double weightNewtons, double x, double y, double z) {
      VsTurretLoadInducer f = weightNewtons > 0 ? VsTurretLoadInducer.getOrCreate(ship) : VsTurretLoadInducer.peek(ship);
      if (f == null) return false;
      f.load(key, weightNewtons, x, y, z);
      return true;
   }

   /** The aircraft guard only borrows the VS terrain feed already running for this live hull. */
   public static boolean aircraftTerrainReady(ServerLevel level, long id) {
      if (!isLiveLevel(level) || !VsAheadConfig.noNewChunks()) return false;
      VsAheadWorld w = VsTerrainAhead.peek(level);
      if (w == null || w.retiring) return false;
      long age = level.getGameTime() - w.coveredAt.getOrDefault(id, Long.MIN_VALUE / 2);
      return age >= 0 && age <= 2;
   }

   /**
    * VSPEED-2: is this ship, right now, too fast for chunks to be made about it, its physics ground given ahead of it by
    * VsTerrainAhead instead (config noNewChunksSpeed, and two seconds after)? Whoever keeps world chunks about a ship for its
    * physics' sake asks only for saved ones then (world/ChunkDemand.saved). Server thread.
    */
   public static boolean tooFastForChunks(@Nullable net.minecraft.server.level.ServerLevel level, long shipId) {
      return VsTerrainAhead.carries(level, shipId);
   }

   /**
    * VSPEED-2b: the square of the speed over the ground (m/s) of the ship that carries this entity right now (it stands on
    * it, or sits in a seat of it), or -1 when none does. Server thread.
    */
   public static double carrierSpeed2(net.minecraft.world.entity.Entity entity) {
      return entity == null ? -1 : VsCarried.speed2(entity);
   }

   @Nullable
   public static Vec3 carrierVelocity(net.minecraft.world.entity.Entity entity) {
      return entity == null ? null : VsCarried.velocity(entity);
   }

   /**
    * VSPEED-2: the ground at (x, z) as the physics of a fast ship was given it ahead of the chunks (VsTerrainAhead.groundKnown):
    * the first free y over the generator's bare ground, or NaN where nothing is known. For AI ground readings where no chunk
    * is loaded. Server thread.
    */
   public static double groundAhead(@Nullable net.minecraft.server.level.ServerLevel level, double x, double z) {
      return VsTerrainAhead.groundKnown(level, x, z);
   }

   /**
    * AIRC: the dry room of the ship's chambers under the sea lifts it with `lift` newtons at (x, y, z) of the shipyard (see
    * VsFloodInducer.lift for the rest); said once a tick, and with `most` 0 when there is none. False: the ship is not loaded.
    */
   public static boolean airLift(@Nullable Object ship, double lift, double x, double y, double z, double perMetre, double height, double most) {
      VsFloodInducer f = most > 0 ? VsFloodInducer.getOrCreate(ship) : VsFloodInducer.peek(ship);
      if (f == null) return false;
      f.lift(lift, x, y, z, perMetre, height, most);
      return true;
   }

   /**
    * 车轮物理控制器（VW-0）：物理线程逐子步施力，不进存档。非 LoadedServerShip 返回 null。
    * 车轮/履带/起落架业务只经此取得，不另开反射。
    */
   @Nullable
   public static VsWheelInducer wheelController(@Nullable Object ship) {
      return VsWheelInducer.getOrCreate(ship);
   }

   /** 只查不建。 */
   @Nullable
   public static VsWheelInducer wheelControllerIfPresent(@Nullable Object ship) {
      return VsWheelInducer.peek(ship);
   }

   /**
    * GV-1：给这艘船写地面 AI 驱动覆盖（主线程；车轮方块实体构造 WheelCommand 时读，物理线程不读）。
    * 船上没有车轮控制器（没有车轮 / 履带）→ false。
    */
   public static boolean groundDrive(@Nullable Object ship, @Nullable com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride o) {
      VsWheelInducer ind = VsWheelInducer.peek(ship);
      if (ind == null) return false;
      ind.setGroundDrive(o);
      return true;
   }

   /**
    * LIMB-3：步行机脚掌的接地力（VsFootInducer，物理线程逐子步施力，不进存档）。机械肢腿只经此取得。非 LoadedServerShip 返回 null。
    */
   @Nullable
   public static VsFootInducer footController(@Nullable Object ship) {
      return VsFootInducer.getOrCreate(ship);
   }

   /** 只查不建。 */
   @Nullable
   public static VsFootInducer footControllerIfPresent(@Nullable Object ship) {
      return VsFootInducer.peek(ship);
   }

   /** EM-1：让这艘船发布甲板快照、接收反作用力（弹射器轨道所在船 / 有飞机站上来的船）。 */
   @Nullable
   public static VsDeckInducer deckController(@Nullable Object ship) {
      return VsDeckInducer.getOrCreate(ship);
   }

   /** Explicit diagnostic: bounded native read on physics thread, no world loading or force changes. */
   /** Queries a possibly static target using an already active driver's physics callback. */
   public static ShipVoxelReadback probeShipVoxelVia(@Nullable Object driver, long targetShip, int x, int y, int z) {
      return ShipVoxelReadbackInducer.request(driver, targetShip, x, y, z);
   }

   private static final ImpactWatchLeaseBook IMPACT_WATCHES = new ImpactWatchLeaseBook();

   /** Called by VS's normal player adapter; preserve every watch owned by other code. */
   public static java.util.HashSet<Long> impactWatches(java.util.UUID player, java.util.HashSet<Long> original) {
      return IMPACT_WATCHES.merge(player, original, System.nanoTime());
   }

   public static void clearImpactWatches() { IMPACT_WATCHES.clear(); NativeShipRayBatch.clear(); }

   /** Exact hull contact only: use a real player's VS adapter, never a fake IPlayer or shipyard ticket. */
   public static boolean requestImpactWatch(ServerLevel level, net.minecraft.world.entity.Entity projectile, long target) {
      Object ship = shipById(level, target);
      if (ship == null || !isShipInDimension(level, ship)) return false;
      net.minecraft.server.level.ServerPlayer viewer = null;
      if (projectile instanceof net.minecraft.world.entity.projectile.Projectile round
            && round.getOwner() instanceof net.minecraft.server.level.ServerPlayer owner && owner.level() == level)
         viewer = owner;
      if (viewer == null) {
         double best = Double.POSITIVE_INFINITY;
         for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (player.level() != level) continue;
            double distance = player.distanceToSqr(projectile);
            if (distance < best) { best = distance; viewer = player; }
         }
      }
      return viewer != null && IMPACT_WATCHES.request(viewer.getUUID(), target, System.nanoTime());
   }

   /** Dimension-scoped physics-phase query; older unsupported VS keeps its carrier attachment path. */
   public static NativeShipRayRequest traceNativeShip(ServerLevel level, @Nullable Object driver, long targetShip,
         double ax,double ay,double az,double bx,double by,double bz) {
      Object target = shipById(level, targetShip);
      if (!isShipInDimension(level, target)) {
         var refused = new NativeShipRayRequest(targetShip,ax,ay,az,bx,by,bz);
         refused.fail("invalid-target-dimension");
         return refused;
      }
      NativeShipRayFrame frame;
      try {
         if (!(target instanceof org.valkyrienskies.core.api.ships.Ship ship)) {
            var refused=new NativeShipRayRequest(targetShip,ax,ay,az,bx,by,bz);
            refused.fail("unsupported-target-pose"); return refused;
         }
         var previous=(org.valkyrienskies.core.api.ships.properties.ShipTransform)
               ReflectCache.publicMethod(ship.getClass(),"getPrevTickTransform").invoke(ship);
         var current=(org.valkyrienskies.core.api.ships.properties.ShipTransform)
               ReflectCache.publicMethod(ship.getClass(),"getTransform").invoke(ship);
         frame=NativeShipRayFrame.capture(previous.getWorldToShip(),current.getWorldToShip(),
               ax,ay,az,bx,by,bz);
      } catch (ReflectiveOperationException | RuntimeException failure) {
         var refused=new NativeShipRayRequest(targetShip,ax,ay,az,bx,by,bz);
         refused.fail("invalid-target-pose"); return refused;
      }
      return submitNativeShip(target,driver,new NativeShipRayRequest(targetShip,ax,ay,az,bx,by,bz,frame));
   }

   /** A retry must preserve the original tick's relative segment, not capture today's pose. */
   public static NativeShipRayRequest retryNativeShip(ServerLevel level,@Nullable Object driver,NativeShipRayRequest original) {
      var request=new NativeShipRayRequest(original.targetShip,original.ax,original.ay,original.az,
            original.bx,original.by,original.bz,original.frame);
      Object target=shipById(level,original.targetShip);
      if(!isShipInDimension(level,target)){request.fail("invalid-target-dimension");return request;}
      return submitNativeShip(target,driver,request);
   }

   private static NativeShipRayRequest submitNativeShip(Object target,@Nullable Object driver,NativeShipRayRequest request) {
      if (NativeShipRayBatch.available()) {
         try {
            Method dimension = ReflectCache.publicMethod(target.getClass(), "getChunkClaimDimension");
            Object key = dimension == null ? null : dimension.invoke(target);
            if (key instanceof String name)
               return NativeShipRayBatch.submit(name,request);
         } catch (ReflectiveOperationException failure) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[HSE-FLY-1] native ray dimension lookup failed", failure);
         }
      }
      return NativeShipRayInducer.submit(driver,request);
   }

   /** Submit on server thread; poll immutable result there. Never waits for physics or loads chunks. */
   public static NativeShipRayRequest traceNativeShipVia(@Nullable Object driver,long targetShip,
         double ax,double ay,double az,double bx,double by,double bz) {
      return NativeShipRayInducer.submit(driver,targetShip,ax,ay,az,bx,by,bz);
   }

   public static ShipVoxelReadback probeShipVoxel(@Nullable Object ship, int x, int y, int z) {
      return ShipVoxelReadbackInducer.request(ship, x, y, z);
   }

   /** GRP-1：钩锁绳两端的船发布快照与反作用力；业务代码只经此取得。 */
   @Nullable
   public static VsTetherInducer tetherController(@Nullable Object ship) {
      return VsTetherInducer.getOrCreate(ship);
   }

   /** SH-2：舰船 AI 一体核心的舵机物理（VsHelmInducer，物理线程）；舰船 AI 只经此取得。 */
   @Nullable
   public static VsHelmInducer helmController(@Nullable Object ship) {
      return VsHelmInducer.getOrCreate(ship);
   }

   /** 只查不建。 */
   @Nullable
   public static VsHelmInducer helmControllerIfPresent(@Nullable Object ship) {
      return VsHelmInducer.peek(ship);
   }

   public static boolean applyDeltaV(@Nullable Object ship, Vec3 deltaV) {
      if (ship != null && deltaV != null) {
         wake(ship);
         return VS2RecoilHelper.applyRecoilQuiet(ship, deltaV);
      } else {
         return false;
      }
   }

   @Nullable
   private static Object resolveShip(long shipId) {
      try {
         MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
         if (server == null) {
            return null;
         }

         for (ServerLevel level : server.getAllLevels()) {
            Object ship = VS2ReflectionHelper.getShipById(level, shipId);
            if (ship != null) {
               return ship;
            }
         }
      } catch (Throwable var6) {
      }

      return null;
   }

   private static boolean invokeSetStatic(Object target, boolean value) {
      if (target == null) {
         return false;
      } else {
         boolean ok = false;

         for (Method m : SET_STATIC_METHODS.get(target.getClass())) {
            try {
               m.invoke(target, value);
               ok = true;
               if (value) {
                  return true;
               }
            } catch (Throwable var10) {
            }
         }

         return ok;
      }
   }

   /**
    * VSR-1: shipyard chunks VS keeps active for this ship, as {@code ChunkPos.asLong}; client or server. Read through
    * {@code IShipActiveChunksSet.forEach(IntBinaryConsumer)} so VS's own key packing is not assumed. Empty when unknown.
    * Unlike {@link #localBounds} this stays current on the client: VS 2.3 core keeps the client ship AABB at its
    * creation value (the delta handler restores the old one) while the active set follows the server.
    */
   public static long[] activeChunks(@Nullable Object ship) {
      return ShipActiveChunksReader.read(ship);
   }

   /** VSR-1: is the chunk inside the ship's VS chunk claim (false when unknown). */
   public static boolean inChunkClaim(@Nullable Object ship, int chunkX, int chunkZ) {
      return ship != null && VS2ReflectionHelper.chunkClaimContains(ship, chunkX, chunkZ);
   }

   /**
    * VS 2.3 beta.10 places a one-block assembly at the next claim centre.
    * Read a Kotlin data-class copy. This never reserves an ID, predicts a
    * dimension or increments the world's claim counter. Re-check before use.
    */
   @Nullable
   public static net.minecraft.world.level.ChunkPos previewBlankClaim(ServerLevel level)
         throws ReflectiveOperationException {
      if (!isLiveLevel(level) || !level.getServer().isSameThread()) return null;
      Object world = level.getClass().getMethod("getShipObjectWorld").invoke(level);
      Object dim = level.getClass().getMethod("getDimensionId").invoke(level);
      if (!(dim instanceof String id) || id.isBlank() || world == null) return null;
      Method allocators = world.getClass().getMethod("getChunkAllocators");
      Object map = allocators.invoke(world);
      Method read = allocators.getReturnType().getMethod("a", String.class);
      Class<?> type = read.getReturnType();
      if (!type.getName().equals("org.valkyrienskies.core.impl.game.ChunkAllocator")) return null;
      Object live = read.invoke(map, id);
      Object copy = type.getMethod("copy$default", type, int.class, int.class, long.class, int.class, Object.class)
            .invoke(null, live, 0, 0, 0L, 7, null);
      if (copy == null || copy == live) return null;
      Object claim = type.getMethod("allocateNewChunkClaim").invoke(copy);
      if (!(claim instanceof org.valkyrienskies.core.api.ships.properties.ChunkClaim area)) return null;
      int x = area.getXMiddle(), z = area.getZMiddle();
      if (!VS2ReflectionHelper.isOfficialShipyardChunk(level, x, z)) return null;
      return new net.minecraft.world.level.ChunkPos(x, z);
   }

   /** VSR-1: players VS core counts as watching this shipyard chunk (server only); empty when unknown. */
   public static List<net.minecraft.server.level.ServerPlayer> playersWatchingShipChunk(ServerLevel level, int chunkX,
                                                                                        int chunkZ) {
      if (!isLiveLevel(level)) return Collections.emptyList();
      try {
         Method world = ReflectCache.publicMethod(level.getClass(), "getShipObjectWorld");
         Object shipWorld = world == null ? null : world.invoke(level);
         String dim = levelDimension(level);
         Method watching = shipWorld == null ? null : ReflectCache.publicMethod(shipWorld.getClass(),
            "getIPlayersWatchingShipChunk", int.class, int.class, String.class);
         Object it = watching == null || dim == null ? null : watching.invoke(shipWorld, chunkX, chunkZ, dim);
         if (!(it instanceof java.util.Iterator<?> iter)) return Collections.emptyList();
         List<net.minecraft.server.level.ServerPlayer> out = new ArrayList<>();
         while (iter.hasNext()) {
            Object player = iter.next();
            Method ref = player == null ? null : ReflectCache.publicMethod(player.getClass(), "getPlayerEntityReference");
            Object r = ref == null ? null : ref.invoke(player);
            Object entity = r instanceof java.lang.ref.Reference<?> weak ? weak.get() : null;
            if (entity instanceof net.minecraft.server.level.ServerPlayer sp) out.add(sp);
         }
         return out;
      } catch (ReflectiveOperationException | RuntimeException unavailable) {
         return Collections.emptyList();
      }
   }

   /** 与旧版逐类 getDeclaredMethod(+setAccessible) / getMethod 的查找顺序一致，去重后缓存。 */
   private static Method[] resolveSetStaticMethods(Class<?> type) {
      Set<Method> found = new LinkedHashSet<>();

      for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
         for (String name : SET_STATIC_NAMES) {
            try {
               Method m = c.getDeclaredMethod(name, boolean.class);
               m.setAccessible(true);
               found.add(m);
            } catch (Throwable var8) {
            }

            try {
               found.add(c.getMethod(name, boolean.class));
            } catch (Throwable var7) {
            }
         }
      }

      return new ArrayList<>(found).toArray(new Method[0]);
   }

   private static boolean syncForceApplierStatic(Object ship, boolean value) {
      try {
         ForceBus.syncStatic(ship, value);
         return true;
      } catch (Throwable var3) {
         return false;
      }
   }
}
