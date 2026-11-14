package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.combat.ShipLostReason;
import java.lang.reflect.Method;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class VS2ShipOps {
   private VS2ShipOps() {
   }

   public static Object getShipObjectWorld(ServerLevel level) {
      if (!VS2ReflectionHelper.isVS2Present() || level == null) {
         return null;
      }
      try {
         Method m = level.getClass().getMethod("getShipObjectWorld");
         Object w = m.invoke(level);
         if (w != null) {
            return w;
         }
      } catch (Exception ignored) {
      }
      try {
         Class<?> iface = Class.forName("org.valkyrienskies.mod.common.IShipObjectWorldProvider");
         Object w = iface.getMethod("getShipObjectWorld").invoke(level);
         if (w != null) {
            return w;
         }
      } catch (Exception ignored) {
      }
      try {
         Class<?> kt = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt");
         try {
            return kt.getMethod("getShipObjectWorld", ServerLevel.class).invoke(null, level);
         } catch (NoSuchMethodException e1) {
            try {
               return kt.getMethod("getShipObjectWorld", net.minecraft.world.level.Level.class).invoke(null, level);
            } catch (NoSuchMethodException e2) {
               if (level.getServer() != null) {
                  return kt.getMethod("getShipObjectWorld", net.minecraft.server.MinecraftServer.class)
                        .invoke(null, level.getServer());
               }
            }
         }
      } catch (Exception ignored) {
      }
      return null;
   }

   public static boolean deleteShip(ServerLevel level, Object ship) {
      return deleteShip(level, ship, ShipLostReason.UNKNOWN);
   }

   public static boolean deleteShip(ServerLevel level, Object ship, ShipLostReason reason) {
      // 删之前取 id：删掉以后反射可能拿不到。保险钩子和 lost 共用这一个值（EW-06）。
      long id = ship == null ? -1L : VS2ReflectionHelper.getShipId(ship);
      if (ship != null && id <= 0L) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] deleteShip: ship id unavailable, insurance hook skipped",
               new IllegalStateException("ship id " + id));
      }
      // #region agent log
      try {
         net.minecraft.world.phys.Vec3 pos = ship == null ? null : VS2ReflectionHelper.getRawPositionInWorld(ship);
         double mass = 0.0;
         try {
            mass = VS2ReflectionHelper.getMass(ship);
         } catch (Throwable ignoredMass) {
         }
         com.yourname.radaraddon.debug.SessionCrashProbe.emit("E", "VS2ShipOps.deleteShip", "delete-ship",
               "{\"id\":" + id
                     + ",\"reason\":\"" + (reason == null ? "null" : reason.name())
                     + "\",\"x\":" + (pos == null ? "null" : pos.x)
                     + ",\"y\":" + (pos == null ? "null" : pos.y)
                     + ",\"z\":" + (pos == null ? "null" : pos.z)
                     + ",\"mass\":" + mass + "}");
      } catch (Throwable ignored) {
      }
      // #endregion
      boolean deleted = deleteLoaded(level, ship);
      if (deleted && id > 0L) {
         afterDeleted(level, id, reason);
      }
      return deleted;
   }

   private static void afterDeleted(ServerLevel level, long id, ShipLostReason reason) {
      try {
         ShipDamageEvents.lost(level, id, reason == null ? ShipLostReason.UNKNOWN : reason);
      } catch (Throwable ignored) {
      }
      try {
         com.yourname.radaraddon.shipyard.InsuranceHooks.onModDeleted(level.getServer(), id);
      } catch (RuntimeException e) {
         // 船已经删了，不能让钩子异常打断调用方（入库、回收会接着写记录）。
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] insurance hook failed for ship #" + id, e);
      }
   }

   /**
    * 能不能删：有 ship world 且这条船已作为服务端船加载。船坞捕获会改世界（拆襟翼、吃胶/装饰），
    * 所以入库/回收先问这里，删不了就一格不动地拒绝，免得捕获后删船失败。
    */
   public static boolean deleteReady(ServerLevel level, Object ship) {
      return level != null && ship != null && getShipObjectWorld(level) != null
            && VS2ReflectionHelper.asLoadedServerShip(ship) != null;
   }

   /**
    * 删船并确认：{@link #deleteShip} 报失败时再查 VS 船表，确实没了按删成功处理（补发同样的钩子）；
    * 还在或查不清返回 false——调用方必须让原船留在世界、不另记一份（防一船两份）。
    */
   public static boolean deleteShipConfirmed(ServerLevel level, Object ship, ShipLostReason reason) {
      long id = ship == null ? -1L : VS2ReflectionHelper.getShipId(ship);
      if (deleteShip(level, ship, reason)) return true;
      if (id <= 0L || level == null || shipPresence(level.getServer(), id) != ShipPresence.ABSENT) return false;
      com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] deleteShip reported failure but ship #{} is gone; treating as deleted", id);
      afterDeleted(level, id, reason);
      return true;
   }

   /**
    * 直接查 VS 的全部船表（含未加载的船，不走 {@code ensureIndex} 缓存）。
    * VS 不在、拿不到 ship world、任何异常都返回 UNKNOWN 并打堆栈。
    */
   public static ShipPresence shipPresence(MinecraftServer server, long shipId) {
      if (server == null || shipId <= 0L || !VS2ReflectionHelper.isVS2Present()) {
         return ShipPresence.UNKNOWN;
      }
      try {
         Object world = getShipObjectWorld(server.overworld());
         if (world == null) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] shipPresence: no ship world",
                  new IllegalStateException("ship world null"));
            return ShipPresence.UNKNOWN;
         }
         Object all = world.getClass().getMethod("getAllShips").invoke(world);
         if (all == null) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] shipPresence: getAllShips returned null",
                  new IllegalStateException("all ships null"));
            return ShipPresence.UNKNOWN;
         }
         if (!(all instanceof Iterable<?> it)) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] shipPresence: unexpected ship table",
                  new IllegalStateException(all.getClass().getName()));
            return ShipPresence.UNKNOWN;
         }
         for (Object s : it) {
            if (s != null && VS2ReflectionHelper.getShipId(s) == shipId) {
               return ShipPresence.PRESENT;
            }
         }
         return ShipPresence.ABSENT;
      } catch (Exception e) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] shipPresence failed for #" + shipId, e);
         return ShipPresence.UNKNOWN;
      }
   }

   public static boolean deleteShipById(ServerLevel level, long shipId) {
      return deleteShipById(level, shipId, ShipLostReason.UNKNOWN);
   }

   public static boolean deleteShipById(ServerLevel level, long shipId, ShipLostReason reason) {
      Object ship = VS2ReflectionHelper.getShipById(level, shipId);
      return deleteShip(level, ship, reason);
   }

   private static boolean deleteLoaded(ServerLevel level, Object ship) {
      Object world = getShipObjectWorld(level);
      if (world != null && ship != null) {
         Object target = VS2ReflectionHelper.asLoadedServerShip(ship);
         if (target == null) {
            target = ship;
         }
         try {
            Method m = world.getClass().getMethod("deleteShip", Class.forName("org.valkyrienskies.core.api.ships.ServerShip"));
            m.invoke(world, target);
            return true;
         } catch (Exception var9) {
            try {
               for (Method mx : world.getClass().getMethods()) {
                  if ("deleteShip".equals(mx.getName()) && mx.getParameterCount() == 1) {
                     mx.invoke(world, target);
                     return true;
                  }
               }
            } catch (Exception var8) {
            }

            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean renameShip(Object ship, String name) {
      if (ship != null && name != null && !name.isBlank()) {
         String n = name.trim();
         if (n.length() > 48) {
            n = n.substring(0, 48);
         }

         Object target = VS2ReflectionHelper.asLoadedServerShip(ship);
         if (target == null) {
            target = ship;
         }
         for (Object o : new Object[]{target, ship}) {
            if (o == null) {
               continue;
            }
            for (String method : new String[]{"setSlug", "setName"}) {
               try {
                  Method m = o.getClass().getMethod(method, String.class);
                  m.invoke(o, n);
                  return true;
               } catch (Exception ignored) {
               }
            }
            try {
               for (Method m : o.getClass().getMethods()) {
                  if ((m.getName().equals("setSlug") || m.getName().equals("setName")) && m.getParameterCount() == 1) {
                     m.invoke(o, n);
                     return true;
                  }
               }
            } catch (Exception ignored) {
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean teleportShip(ServerLevel level, Object ship, Vec3 worldPos) {
      return teleportShipPose(level, ship, worldPos, Double.NaN);
   }

   public static boolean teleportShipPose(ServerLevel level, Object ship, Vec3 worldPos, double yawRad) {
      if (ship == null || worldPos == null) {
         return false;
      } else if (!isReasonableWorldPos(worldPos)) {
         System.err.println("[VS2ShipOps] teleportShipPose refused bad pos " + worldPos);
         return false;
      } else {
         boolean moved = false;
         Object target = VS2ReflectionHelper.asLoadedServerShip(ship);
         if (target == null) {
            target = ship;
         }

         if (teleportViaWorldApi(level, target, worldPos, yawRad)) {
            moved = true;
         } else if (target != ship && teleportViaWorldApi(level, ship, worldPos, yawRad)) {
            moved = true;
         }

         try {
            Class<?> v3d = Class.forName("org.joml.Vector3d");
            Object vec = v3d.getConstructor(double.class, double.class, double.class).newInstance(worldPos.x, worldPos.y, worldPos.z);

            if (!moved) {
            for (String name : new String[]{"teleport", "setPosition", "moveTo"}) {
               try {
                  Method m = target.getClass().getMethod(name, v3d);
                  m.invoke(target, vec);
                  moved = true;
                  break;
               } catch (NoSuchMethodException var15) {
               }
            }
            }

            if (!moved) {
               for (Method m : target.getClass().getMethods()) {
                  if (m.getName().toLowerCase().contains("teleport")) {
                     Class<?>[] pts = m.getParameterTypes();
                     if (pts.length == 1 && pts[0].getName().contains("Vector3")) {
                        m.invoke(target, vec);
                        moved = true;
                        break;
                     }

                     if (pts.length == 2 && pts[1].getName().contains("Vector3")) {
                        m.invoke(target, level, vec);
                        moved = true;
                        break;
                     }
                  }
               }
            }
         } catch (Exception var16) {
            System.err.println("[VS2ShipOps] teleportShip failed: " + var16.getMessage());
         }

         if (!Double.isNaN(yawRad) && applyYawTransform(ship, worldPos, yawRad)) {
            moved = true;
         }

         if (!moved) {
            try {
               Vec3 cur = VS2ReflectionHelper.getShipPos(ship);
               if (cur != null) {
                  Vec3 delta = worldPos.subtract(cur);
                  VS2ReflectionHelper.setShipVelocity(ship, delta.scale(0.05));
               }
            } catch (Exception var14) {
            }
         } else {
            try {
               VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
            } catch (Exception var13) {
            }
         }

         return moved;
      }
   }

   /** VS 2.3 专用服：必须走 {@code ServerShipWorldCore.teleportShip}，船体上没有 teleport。 */
   public static boolean teleportShipRotation(ServerLevel level,Object ship,Vec3 position,org.joml.Quaterniondc rotation){
      if(ship==null||position==null||rotation==null||!isReasonableWorldPos(position))return false;
      return teleportViaWorldApi(level,ship,position,Double.NaN,new org.joml.Quaterniond(rotation));
   }
   private static boolean teleportViaWorldApi(ServerLevel level, Object ship, Vec3 worldPos, double yawRad) {return teleportViaWorldApi(level,ship,worldPos,yawRad,null);}
   private static boolean teleportViaWorldApi(ServerLevel level, Object ship, Vec3 worldPos, double yawRad,Object requestedRotation) {
      Object world = getShipObjectWorld(level);
      if (world == null || ship == null) {
         return false;
      }
      try {
         Class<?> v3d = Class.forName("org.joml.Vector3d");
         Class<?> v3dc = Class.forName("org.joml.Vector3dc");
         Class<?> quatc = Class.forName("org.joml.Quaterniondc");
         Class<?> dataClz = Class.forName("org.valkyrienskies.core.impl.game.ShipTeleportDataImpl");
         Object pos = v3d.getConstructor(double.class, double.class, double.class)
               .newInstance(worldPos.x, worldPos.y, worldPos.z);
         Object rot = requestedRotation!=null?requestedRotation:currentRotation(ship);
         if (!Double.isNaN(yawRad)) {
            rot = yawQuaternion(yawRad);
         }
         if (rot == null) {
            rot = Class.forName("org.joml.Quaterniond").getConstructor().newInstance();
         }
         Object zero = v3d.getConstructor(double.class, double.class, double.class).newInstance(0.0, 0.0, 0.0);
         // VS compares this with the ship's chunk claim dimension, a VS id ("minecraft:dimension:minecraft:overworld").
         // "minecraft:overworld" never matched: every teleport took VS's cross-dimension branch, whose id parser threw
         // after the pose was already written, so callers saw false (campaign bind then re-teleported with an identity
         // rotation: fixed heading, user 10-22). null = stay in the ship's own dimension.
         String dim = vsDimensionId(level);
         Object data = makeTeleportData(dataClz, v3dc, quatc, pos, rot, zero, dim);
         if (data == null) {
            return false;
         }
         for (Method m : world.getClass().getMethods()) {
            if (!"teleportShip".equals(m.getName()) || m.getParameterCount() != 2) {
               continue;
            }
            try {
               m.invoke(world, ship, data);
               return true;
            } catch (Exception ignored) {
            }
         }
      } catch (Exception e) {
         System.err.println("[VS2ShipOps] teleportViaWorldApi: " + e.getMessage());
      }
      return false;
   }

   private static volatile java.lang.reflect.Constructor<?> kinData;
   private static volatile Method kinTeleport;
   private static volatile Class<?> kinWorldClass;

   /**
    * Per-tick kinematic move (campaign shells, user 10-22): pose, full rotation and velocity in the ship's own dimension.
    * VS 2.3 same-dimension teleportShip only bumps the teleport id and writes transform + velocity (the physics thread
    * takes that pose instead of its own on the next frame), so this is cheap; the reflection is resolved once.
    */
   public static boolean teleportKinematic(ServerLevel level, Object ship, Vec3 pos, org.joml.Quaterniondc rot, Vec3 vel) {
      if (level == null || ship == null || pos == null || rot == null || !isReasonableWorldPos(pos)) return false;
      // DIM-1: the teleport data carries this level's dimension id, so a hull of another dimension would take VS's cross-dimension
      // branch and be carried into this level (or out of its own). A per-tick poser never moves a hull between dimensions.
      if (VsPhysics.knownElsewhere(level, ship)) {
         long id = VS2ReflectionHelper.getShipId(ship);
         if (ShipDimGuard.note(id, "teleportKinematic", System.currentTimeMillis()))
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DIM-1] kinematic pose refused: ship {} is in {}, caller level {} ({})", id,
                  VsPhysics.shipDimension(ship), VsPhysics.levelDimension(level), callerFrame());
         return false;
      }
      try {
         Method worldGetter = ReflectCache.publicMethod(level.getClass(), "getShipObjectWorld");
         Object world = worldGetter != null ? worldGetter.invoke(level) : getShipObjectWorld(level);
         if (world == null) return false;
         java.lang.reflect.Constructor<?> ctor = kinData;
         if (ctor == null) {
            ctor = Class.forName("org.valkyrienskies.core.impl.game.ShipTeleportDataImpl").getConstructor(
                  org.joml.Vector3dc.class, org.joml.Quaterniondc.class, org.joml.Vector3dc.class, org.joml.Vector3dc.class,
                  String.class, Double.class);
            kinData = ctor;
         }
         Method tp = kinTeleport;
         if (tp == null || kinWorldClass != world.getClass()) {
            tp = null;
            for (Method m : world.getClass().getMethods()) {
               if ("teleportShip".equals(m.getName()) && m.getParameterCount() == 2) {
                  tp = m;
                  break;
               }
            }
            if (tp == null) return false;
            kinTeleport = tp;
            kinWorldClass = world.getClass();
         }
         Vec3 v = vel == null ? Vec3.ZERO : vel;
         Object data = ctor.newInstance(new org.joml.Vector3d(pos.x, pos.y, pos.z), new org.joml.Quaterniond(rot),
               new org.joml.Vector3d(v.x, v.y, v.z), new org.joml.Vector3d(), vsDimensionId(level), null);
         tp.invoke(world, ship, data);
         return true;
      } catch (Throwable t) {
         return false;
      }
   }

   /** First caller outside vs2 (class.method:line) for a [DIM-1] line. */
   static String callerFrame() {
      for (StackTraceElement f : new Throwable().getStackTrace()) {
         String c = f.getClassName();
         if (c.startsWith("com.yourname.radaraddon.vs2.")) continue;
         return c.substring(c.lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber();
      }
      return "?";
   }

   /** VS's dimension id for this level (DimensionIdProvider, mixed into Level), or null when unavailable. */
   static String vsDimensionId(ServerLevel level) {
      if (level == null) return null;
      Method m = ReflectCache.publicMethod(level.getClass(), "getDimensionId");
      if (m == null) return null;
      try {
         Object id = m.invoke(level);
         return id instanceof String s && !s.isEmpty() ? s : null;
      } catch (Throwable ignored) {
         return null;
      }
   }

   private static Object makeTeleportData(Class<?> dataClz, Class<?> v3dc, Class<?> quatc,
         Object pos, Object rot, Object zero, String dim) {
      Object[][] attempts = {
            {pos, rot, zero, zero, dim, 1.0},
            {pos, rot, zero, zero, null, 1.0},
            {pos, rot, zero, zero, dim, null},
            {pos, rot, zero, zero, null, null}
      };
      for (Object[] args : attempts) {
         try {
            return dataClz.getConstructor(v3dc, quatc, v3dc, v3dc, String.class, double.class)
                  .newInstance(args);
         } catch (Exception ignored) {
         }
         try {
            return dataClz.getConstructor(v3dc, quatc, v3dc, v3dc, String.class, Double.class)
                  .newInstance(args);
         } catch (Exception ignored) {
         }
      }
      for (java.lang.reflect.Constructor<?> c : dataClz.getConstructors()) {
         if (c.getParameterCount() < 2) {
            continue;
         }
         try {
            Class<?>[] pts = c.getParameterTypes();
            Object[] call = new Object[pts.length];
            call[0] = pos;
            if (pts.length > 1) {
               call[1] = rot;
            }
            for (int i = 2; i < pts.length; i++) {
               if (pts[i] == String.class) {
                  call[i] = dim;
               } else if (pts[i] == double.class || pts[i] == Double.class) {
                  call[i] = 1.0;
               } else if (v3dc.isAssignableFrom(pts[i])) {
                  call[i] = zero;
               }
            }
            return c.newInstance(call);
         } catch (Exception ignored) {
         }
      }
      return null;
   }

   public static Object currentRotation(Object ship) {
      try {
         Object t = ship.getClass().getMethod("getTransform").invoke(ship);
         if (t == null) {
            return null;
         }
         try {
            return t.getClass().getMethod("getShipToWorldRotation").invoke(t);
         } catch (NoSuchMethodException ignored) {
            return t.getClass().getMethod("getRotation").invoke(t);
         }
      } catch (Exception e) {
         return null;
      }
   }

   public static boolean applyYawOnly(Object ship, double yawRad) {
      if (ship != null && !Double.isNaN(yawRad)) {
         try {
            Method getTransform = ship.getClass().getMethod("getTransform");
            Object oldT = getTransform.invoke(ship);
            if (oldT == null) {
               return false;
            } else {
               Object posInWorld = oldT.getClass().getMethod("getPositionInWorld").invoke(oldT);
               Object posInShip = oldT.getClass().getMethod("getPositionInShip").invoke(oldT);
               if (posInWorld == null || posInShip == null) {
                  return false;
               } else if (!isReasonableJomlPos(posInWorld)) {
                  System.err.println("[VS2ShipOps] applyYawOnly skipped: transform pos looks like shipyard");
                  return false;
               } else {
                  return writeTransform(ship, posInWorld, posInShip, yawQuaternion(yawRad));
               }
            }
         } catch (Exception var7) {
            System.err.println("[VS2ShipOps] applyYawOnly failed: " + var7.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isReasonableWorldPos(Vec3 p) {
      return p != null
         && Double.isFinite(p.x)
         && Double.isFinite(p.y)
         && Double.isFinite(p.z)
         && Math.abs(p.x) < 4000000.0
         && Math.abs(p.z) < 4000000.0
         && p.y > -2048.0
         && p.y < 4096.0;
   }

   /** VS 船坞坐标常在千万级；世界海图一般到不了。 */
   public static boolean looksLikeShipyardCoord(Vec3 p) {
      return p != null && (Math.abs(p.x) > 8000000.0 || Math.abs(p.z) > 8000000.0);
   }

   public static final class LocatedShip {
      public final ServerLevel level;
      public final Object ship;

      public LocatedShip(ServerLevel level, Object ship) {
         this.level = level;
         this.ship = ship;
      }
   }

   public static LocatedShip findOnServer(MinecraftServer server, long shipId) {
      if (server == null || shipId <= 0) {
         return null;
      }
      for (ServerLevel level : server.getAllLevels()) {
         Object ship = VS2ReflectionHelper.getShipById(level, shipId);
         if (ship != null) {
            return new LocatedShip(level, ship);
         }
      }
      return null;
   }

   public static ServerLevel levelByDim(MinecraftServer server, String dim) {
      if (server == null || dim == null || dim.isBlank()) {
         return null;
      }
      try {
         ResourceLocation loc = ResourceLocation.tryParse(dim);
         if (loc == null) {
            return null;
         }
         return server.getLevel(ResourceKey.create(Registries.DIMENSION, loc));
      } catch (Exception e) {
         return null;
      }
   }

   public static void forceLoadAround(ServerLevel level, double x, double z, int radiusChunks) {
      if (level == null) {
         return;
      }
      int cx = (int) Math.floor(x) >> 4;
      int cz = (int) Math.floor(z) >> 4;
      int r = Math.max(1, Math.min(4, radiusChunks));
      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            level.getChunk(cx + dx, cz + dz);
         }
      }
   }

   /**
    * 把玩家送到船上：跨维查找 → 强制加载 lastKnown 区块再查 → 甲板上方。
    * @return null = 成功；否则是给玩家看的错误句
    */
   public static String teleportPlayerToShip(ServerPlayer player, long shipId,
                                            String lastDim, double lastX, double lastY, double lastZ) {
      if (player == null || shipId <= 0) {
         return "§c无效的船";
      }
      MinecraftServer server = player.server;
      LocatedShip loc = findOnServer(server, shipId);
      if (loc == null && lastDim != null && !lastDim.isBlank()
            && Double.isFinite(lastX) && Double.isFinite(lastZ)
            && (lastX != 0 || lastY != 0 || lastZ != 0)) {
         ServerLevel hint = levelByDim(server, lastDim);
         if (hint != null) {
            forceLoadAround(hint, lastX, lastZ, 3);
            hint.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,
                  new ChunkPos(BlockPos.containing(lastX, lastY, lastZ)), 3, player.getId());
            loc = findOnServer(server, shipId);
         }
      }
      ServerLevel dest = null;
      double x, y, z;
      if (loc != null) {
         dest = loc.level;
         Vec3 pos = VS2ReflectionHelper.getShipPos(loc.ship);
         if (pos == null || !isReasonableWorldPos(pos) || looksLikeShipyardCoord(pos)) {
            if (lastDim != null && !lastDim.isBlank() && isReasonableWorldPos(new Vec3(lastX, lastY, lastZ))) {
               dest = levelByDim(server, lastDim);
               pos = new Vec3(lastX, lastY, lastZ);
            }
         }
         if (pos == null || dest == null || !isReasonableWorldPos(pos)) {
            return "§c无法读取船坐标";
         }
         x = pos.x;
         y = pos.y + 4.0;
         z = pos.z;
         AABB box = VS2ReflectionHelper.getShipAABB(loc.ship);
         if (box != null && isReasonableWorldPos(new Vec3(box.maxX, box.maxY, box.maxZ))) {
            y = Math.max(y, box.maxY + 1.5);
         }
      } else if (lastDim != null && !lastDim.isBlank()
            && isReasonableWorldPos(new Vec3(lastX, lastY, lastZ))) {
         dest = levelByDim(server, lastDim);
         if (dest == null) {
            return "§c绑定船未加载，且上次坐标维度无效";
         }
         x = lastX;
         y = lastY + 4.0;
         z = lastZ;
      } else {
         return "§c绑定船未加载（已按上次坐标尝试强制加载）· 无法传送";
      }
      forceLoadAround(dest, x, z, 2);
      dest.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,
            new ChunkPos(BlockPos.containing(x, y, z)), 2, player.getId());
      float yaw = player.getYRot();
      float pitch = player.getXRot();
      player.teleportTo(dest, x, y, z, yaw, pitch);
      return null;
   }

   /**
    * 出库/拉船前：先按世界坐标强制加载，再拿 LoadedServerShip 走 VS teleportShip。
    */
   public static boolean ensureLoadedThenTeleport(ServerLevel level, Object ship, Vec3 worldPos) {
      if (level == null || ship == null || worldPos == null) {
         return false;
      }
      forceLoadAround(level, worldPos.x, worldPos.z, 2);
      Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
      if (loaded == null) {
         long id = VS2ReflectionHelper.getShipId(ship);
         if (id > 0) {
            Object again = VS2ReflectionHelper.getShipById(level, id);
            loaded = VS2ReflectionHelper.asLoadedServerShip(again != null ? again : ship);
         }
      }
      return teleportShip(level, loaded != null ? loaded : ship, worldPos);
   }

   private static boolean isReasonableJomlPos(Object jomlVec) {
      try {
         double x = ((Number)jomlVec.getClass().getMethod("x").invoke(jomlVec)).doubleValue();
         double y = ((Number)jomlVec.getClass().getMethod("y").invoke(jomlVec)).doubleValue();
         double z = ((Number)jomlVec.getClass().getMethod("z").invoke(jomlVec)).doubleValue();
         return isReasonableWorldPos(new Vec3(x, y, z));
      } catch (Exception var7) {
         return false;
      }
   }

   private static Object yawQuaternion(double yawRad) throws Exception {
      Class<?> v3d = Class.forName("org.joml.Vector3d");
      Class<?> quat = Class.forName("org.joml.Quaterniond");
      Object q = quat.getConstructor().newInstance();

      try {
         Method rotY = quat.getMethod("rotateY", double.class);
         rotY.invoke(q, yawRad);
         return q;
      } catch (NoSuchMethodException var7) {
         Object axis = v3d.getConstructor(double.class, double.class, double.class).newInstance(0.0, 1.0, 0.0);
         return quat.getConstructor(Class.forName("org.joml.Vector3dc"), double.class).newInstance(axis, yawRad);
      }
   }

   private static boolean applyYawTransform(Object ship, Vec3 worldPos, double yawRad) {
      if (!isReasonableWorldPos(worldPos)) {
         System.err.println("[VS2ShipOps] applyYawTransform skipped: bad worldPos " + worldPos);
         return false;
      } else {
         try {
            Method getTransform = ship.getClass().getMethod("getTransform");
            Object oldT = getTransform.invoke(ship);
            if (oldT == null) {
               return false;
            } else {
               Object posInShip = oldT.getClass().getMethod("getPositionInShip").invoke(oldT);
               Class<?> v3d = Class.forName("org.joml.Vector3d");
               Object newPos = v3d.getConstructor(double.class, double.class, double.class)
                  .newInstance(worldPos.x, worldPos.y, worldPos.z);
               return writeTransform(ship, newPos, posInShip, yawQuaternion(yawRad));
            }
         } catch (Exception var9) {
            System.err.println("[VS2ShipOps] applyYawTransform failed: " + var9.getMessage());
            return false;
         }
      }
   }

   private static boolean writeTransform(Object ship, Object posInWorld, Object posInShip, Object quat) throws Exception {
      Class<?> v3d = Class.forName("org.joml.Vector3d");
      Object scale = v3d.getConstructor(double.class, double.class, double.class).newInstance(1.0, 1.0, 1.0);
      Class<?> impl = Class.forName("org.valkyrienskies.core.impl.game.ships.ShipTransformImpl");

      Object neu;
      try {
         neu = impl.getConstructor(
               Class.forName("org.joml.Vector3dc"),
               Class.forName("org.joml.Vector3dc"),
               Class.forName("org.joml.Quaterniondc"),
               Class.forName("org.joml.Vector3dc")
            )
            .newInstance(posInWorld, posInShip, quat, scale);
      } catch (NoSuchMethodException var13) {
         neu = impl.getConstructor(Class.forName("org.joml.Vector3dc"), Class.forName("org.joml.Vector3dc"), Class.forName("org.joml.Quaterniondc"))
            .newInstance(posInWorld, posInShip, quat);
      }

      for (Class<?> c = ship.getClass(); c != null; c = c.getSuperclass()) {
         try {
            Method set = c.getDeclaredMethod("setTransform", Class.forName("org.valkyrienskies.core.api.ships.properties.ShipTransform"));
            set.setAccessible(true);
            set.invoke(ship, neu);

            try {
               VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
            } catch (Exception var12) {
            }

            return true;
         } catch (NoSuchMethodException var14) {
         }
      }

      Method set = ship.getClass().getMethod("setTransform", Class.forName("org.valkyrienskies.core.api.ships.properties.ShipTransform"));
      set.invoke(ship, neu);

      try {
         VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
      } catch (Exception var11) {
      }

      return true;
   }

   public static Object createShipWithBlocks(ServerLevel level, BlockPos center, Collection<BlockPos> positions) {
      if (level != null && center != null && positions != null && !positions.isEmpty()) {
         for(BlockPos pos:positions)if(com.yourname.radaraddon.campaign.CampaignBases.at(level,pos)!=null)return null;
         try {
            Class<?> setCls = Class.forName("org.valkyrienskies.core.util.datastructures.DenseBlockPosSet");
            Object set = setCls.getConstructor().newInstance();
            Method add = setCls.getMethod("add", int.class, int.class, int.class);

            for (BlockPos p : positions) {
               add.invoke(set, p.getX(), p.getY(), p.getZ());
            }

            Class<?> kt = Class.forName("org.valkyrienskies.mod.common.assembly.ShipAssemblyKt");
            Method create = kt.getMethod("createNewShipWithBlocks", BlockPos.class, setCls, ServerLevel.class);
            return create.invoke(null, center, set, level);
         } catch (Exception var8) {
            System.err.println("[AircraftBay] createShipWithBlocks failed: " + var8.getMessage());
            return null;
         }
      } else {
         return null;
      }
   }

   public static AABB getWorldAABB(Object ship) {
      return VS2ReflectionHelper.getShipAABB(ship);
   }
   // ---- CVBG-RAIL-1: a new empty ship and its first pose (new methods only; nothing above changed) ----------------------

   /**
    * A new, empty, not-yet-loaded ship at world block {@code at}: VS {@code ServerShipWorldCore.createNewShipAtBlock(pos,
    * false, 1.0, dimension)} - the same call VS's own assembly makes (RAIL-1 §2.1 V1/V2; {@code true} throws
    * NotImplementedError in 2.3.0-beta.10). Its positionInShip is the centre of its new chunk claim. Null on failure
    * (logged with the stack). Refuses campaign bases (as {@link #createShipWithBlocks}).
    */
   @org.jetbrains.annotations.Nullable
   public static Object createEmptyShipAt(ServerLevel level, BlockPos at) {
      if (level == null || at == null) return null;
      if (com.yourname.radaraddon.campaign.CampaignBases.at(level, at) != null) return null;
      try {
         Object world = getShipObjectWorld(level);
         if (world == null) return null;
         String dim = vsDimensionId(level);
         if (dim == null) return null;
         Method create = null;
         for (Method m : world.getClass().getMethods()) {
            if ("createNewShipAtBlock".equals(m.getName()) && m.getParameterCount() == 4) {
               create = m;
               break;
            }
         }
         if (create == null) return null;
         return create.invoke(world, new org.joml.Vector3i(at.getX(), at.getY(), at.getZ()), false, 1.0, dim);
      } catch (Throwable t) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] createEmptyShipAt {} failed", at, t);
         return null;
      }
   }

   /** The ship's transform positionInShip (shipyard coordinates), or null. */
   @org.jetbrains.annotations.Nullable
   public static net.minecraft.world.phys.Vec3 positionInShip(Object ship) {
      try {
         Object t = ship.getClass().getMethod("getTransform").invoke(ship);
         Object p = t.getClass().getMethod("getPositionInShip").invoke(t);
         if (p instanceof org.joml.Vector3dc v) return new net.minecraft.world.phys.Vec3(v.x(), v.y(), v.z());
      } catch (Throwable t) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] positionInShip failed", t);
      }
      return null;
   }

   /** The ship's centre of mass in shipyard coordinates (inertia data), or null. */
   @org.jetbrains.annotations.Nullable
   public static net.minecraft.world.phys.Vec3 centerOfMassInShip(Object ship) {
      try {
         Object in = ship.getClass().getMethod("getInertiaData").invoke(ship);
         Object c = in.getClass().getMethod("getCenterOfMassInShip").invoke(in);
         if (c instanceof org.joml.Vector3dc v) return new net.minecraft.world.phys.Vec3(v.x(), v.y(), v.z());
      } catch (Throwable t) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] centerOfMassInShip failed", t);
      }
      return null;
   }

   /**
    * First pose of a ship that VS has not loaded yet (RAIL-1 §2.1 V1/V4, as VS's own assembly does): transform =
    * (posInWorld, posInShip, rotation, scale 1), previous tick transform = the same, physics velocity and omega. False
    * on failure (logged with the stack).
    */
   public static boolean setUnloadedShipPose(Object ship, net.minecraft.world.phys.Vec3 posInWorld, net.minecraft.world.phys.Vec3 posInShip,
         org.joml.Quaterniondc rot, net.minecraft.world.phys.Vec3 vel, net.minecraft.world.phys.Vec3 omega) {
      if (ship == null || posInWorld == null || posInShip == null || rot == null || !isReasonableWorldPos(posInWorld)) return false;
      try {
         Class<?> impl = Class.forName("org.valkyrienskies.core.impl.game.ships.ShipTransformImpl");
         java.lang.reflect.Constructor<?> ctor = impl.getConstructor(org.joml.Vector3dc.class, org.joml.Vector3dc.class,
               org.joml.Quaterniondc.class, org.joml.Vector3dc.class);
         Object t = ctor.newInstance(new org.joml.Vector3d(posInWorld.x, posInWorld.y, posInWorld.z),
               new org.joml.Vector3d(posInShip.x, posInShip.y, posInShip.z), new org.joml.Quaterniond(rot), new org.joml.Vector3d(1, 1, 1));
         Class<?> tIface = Class.forName("org.valkyrienskies.core.api.ships.properties.ShipTransform");
         ship.getClass().getMethod("setTransform", tIface).invoke(ship, t);
         ship.getClass().getMethod("updatePrevTickShipTransform").invoke(ship);
         Object phys = ship.getClass().getMethod("getPhysicsData").invoke(ship);
         Vec3 v = vel == null ? Vec3.ZERO : vel, w = omega == null ? Vec3.ZERO : omega;
         phys.getClass().getMethod("setLinearVelocity", org.joml.Vector3dc.class).invoke(phys, new org.joml.Vector3d(v.x, v.y, v.z));
         phys.getClass().getMethod("setAngularVelocity", org.joml.Vector3dc.class).invoke(phys, new org.joml.Vector3d(w.x, w.y, w.z));
         return true;
      } catch (Throwable t) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] setUnloadedShipPose failed", t);
         return false;
      }
   }

   /**
    * CVBG-RAIL-1: is the ship at scale 1 (transform {@code getShipToWorldScaling}, or {@code getScaling})? False when it
    * is scaled or the scale cannot be read (logged) - callers refuse rather than guess.
    */
   public static boolean hasUnitScale(Object ship) {
      if (ship == null) return false;
      try {
         Object t = ship.getClass().getMethod("getTransform").invoke(ship);
         Method m = null;
         for (String name : new String[] {"getShipToWorldScaling", "getScaling"}) {
            try {
               m = t.getClass().getMethod(name);
               break;
            } catch (NoSuchMethodException ignored) {
               // try the next name
            }
         }
         Object v = m == null ? null : m.invoke(t);
         if (v instanceof org.joml.Vector3dc s) {
            return Math.abs(s.x() - 1.0) < 1.0e-6 && Math.abs(s.y() - 1.0) < 1.0e-6 && Math.abs(s.z() - 1.0) < 1.0e-6;
         }
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] hasUnitScale: no scaling on {}", t.getClass().getName());
      } catch (Throwable e) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VS2ShipOps] hasUnitScale failed", e);
      }
      return false;
   }

   /** Give a ship a name (slug). False on failure (logged). */
   public static boolean setShipSlug(Object ship, String slug) {
      if (ship == null || slug == null || slug.isBlank()) return false;
      try {
         ship.getClass().getMethod("setSlug", String.class).invoke(ship, slug);
         return true;
      } catch (Throwable t) {
         com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[VS2ShipOps] setShipSlug failed", t);
         return false;
      }
   }
}
