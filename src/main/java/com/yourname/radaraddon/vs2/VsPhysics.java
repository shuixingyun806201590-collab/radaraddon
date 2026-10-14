package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vs2.facade.ForceBus;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class VsPhysics {
   private VsPhysics() {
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

   /** Shared VS spatial broadphase, copied because the helper's scratch view is reused. */
   public static List<Object> rayShips(Level level, Vec3 from, Vec3 to) {
      if (!isLiveLevel(level)) return Collections.emptyList();
      int count = VS2ReflectionHelper.prepareRayShips(level, from, to);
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

   @Nullable
   public static Vec3 worldPos(@Nullable Object ship) {
      return ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
   }

   public static boolean isLiveLevel(Level level) {
      return level != null && VS2ReflectionHelper.isLiveMinecraftLevel(level);
   }

   @Nullable
   public static Object shipById(Level level, long id) {
      return isLiveLevel(level) && id > 0 ? VS2ReflectionHelper.getShipById(level, id) : null;
   }

   @Nullable
   public static AABB worldBounds(Object ship) { return ship == null ? null : VS2ReflectionHelper.getShipAABB(ship); }
   @Nullable
   public static AABB localBounds(Object ship) { return ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship); }
   public static Level shipLevel(Level fallback, Object ship) {
      ServerLevel yard = ship == null ? null : VS2ReflectionHelper.getShipyardLevel(ship);
      return yard != null ? yard : fallback;
   }
   public static Vec3 pointVelocity(Object ship, Vec3 worldPoint) {
      return ship == null ? Vec3.ZERO : VS2ReflectionHelper.getPointWorldVelocity(ship, worldPoint);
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

   public static boolean setStatic(@Nullable Object ship, boolean value) {
      if (ship == null) {
         return false;
      } else {
         boolean ok = invokeSetStatic(ship, value);

         for (String getter : new String[]{"getPhysShip", "getShipData", "asPhysShip"}) {
            try {
               Method g = ship.getClass().getMethod(getter);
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

         return ok;
      }
   }

   public static boolean wake(@Nullable Object ship) {
      if (ship == null) {
         return false;
      } else {
         long id = shipId(ship);
         if (id > 0L && !ShipQosManager.ensureAwakeForControl(id)) {
            setStatic(ship, false);
            return !ShipQosManager.shouldBlockForces(id);
         } else {
            setStatic(ship, false);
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
         Object ship = resolveShip(shipId);
         if (ship != null) {
            setStatic(ship, false);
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
         String[] names = new String[]{"setStatic", "setIsStatic", "setPhysicallyStatic"};

         for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (String name : names) {
               try {
                  Method m = c.getDeclaredMethod(name, boolean.class);
                  m.setAccessible(true);
                  m.invoke(target, value);
                  ok = true;
                  if (value) {
                     return true;
                  }
               } catch (NoSuchMethodException var11) {
               } catch (Throwable var12) {
               }

               try {
                  Method m = c.getMethod(name, boolean.class);
                  m.invoke(target, value);
                  ok = true;
                  if (value) {
                     return true;
                  }
               } catch (Throwable var10) {
               }
            }
         }

         return ok;
      }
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
