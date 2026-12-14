package com.yourname.radaraddon.vs2.facade;

import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import com.yourname.radaraddon.vs2.RadarShipForceInducer;
import com.yourname.radaraddon.vs2.ReflectCache;
import com.yourname.radaraddon.vs2.ShipForceLedger;
import com.yourname.radaraddon.vs2.ShipQosManager;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class ForceBus {
   private static final double FORCE_DT = 0.05;
   private static final Map<Long, Object> GTPA_BY_LEVEL = new ConcurrentHashMap<>();

   private ForceBus() {
   }

   @Nullable
   public static Object attach(@Nullable Object ship) {
      if (ship == null) {
         return null;
      } else {
         Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
         if (loaded != null) {
            ship = loaded;
         }
         if (VsVersion.hasGameToPhysicsAdapter()) {
            Object gtpa = resolveGtpaForShip(ship);
            if (gtpa != null) {
               ShipForceLedger.bindApplier(gtpa, ship);
               return gtpa;
            }
         }

         return VsVersion.hasGameTickForceApplier() ? attachLegacyGtf(ship) : null;
      }
   }

   public static void applyInvariantForce(@Nullable Object ship, @Nullable Object handle, Vec3 force) {
      if (force == null) {
         return;
      }
      if (!Double.isFinite(force.x) || !Double.isFinite(force.y) || !Double.isFinite(force.z)) {
         return;
      }
      if (ShipQosManager.isForceMagnitudeInvalid(force.length())) {
         return;
      }
      Object s = ship != null ? ship : ShipForceLedger.shipOfApplier(handle);
      long shipId = s != null ? VS2ReflectionHelper.getShipId(s) : ShipForceLedger.shipIdOfApplier(handle);
      if (s != null) {
         Object loaded = VS2ReflectionHelper.asLoadedServerShip(s);
         if (loaded != null) {
            s = loaded;
         }
      }
      if (s == null && shipId > 0L) {
         s = resolveShipById(shipId);
      }
      if (force.lengthSqr() > 1.0 && !ShipQosManager.ensureAwakeForControl(shipId > 0L ? shipId : 0L)) {
         return;
      }
      if (ShipQosManager.shouldBlockForces(shipId)) {
         return;
      }
      if (!PhysicsLoadGovernor.allowForceThisTick(handle != null ? handle : s, shipId)) {
         return;
      }
      double scale = PhysicsLoadGovernor.inducerScale(shipId);
      if (scale <= 0.0) {
         return;
      }
      if (scale != 1.0) {
         force = force.scale(scale);
      }
      // 手动冻结 / 外部静态锁：小力也不能经施力器/物理线程把 static 清掉
      if (!ShipQosManager.mayClearStatic(shipId)) {
         return;
      }
      if (s != null) {
         ShipQosManager.unsetStaticForControl(s);
      }
      clearStaticFlags(handle);
      long t0 = System.nanoTime();
      boolean applied = s != null && RadarShipForceInducer.addForce(s, force.x, force.y, force.z);
      if (!applied && handle != null && shipId > 0L) {
         if (isGtpa(handle)) {
            invokeGtpaForce(handle, shipId, force);
         } else {
            invokeGtfForce(handle, force);
         }
         applied = true;
      }
      if (applied) {
         if (handle != null) {
            ShipForceLedger.recordViaApplier(handle, true, force.length(), System.nanoTime() - t0);
         } else if (shipId > 0L) {
            ShipForceLedger.recordForce(shipId, force.length());
         }
      }
   }

   public static void applyInvariantTorque(@Nullable Object ship, @Nullable Object handle, Vec3 torque) {
      if (torque == null) {
         return;
      }
      if (!Double.isFinite(torque.x) || !Double.isFinite(torque.y) || !Double.isFinite(torque.z)) {
         return;
      }
      if (ShipQosManager.isForceMagnitudeInvalid(torque.length())) {
         return;
      }
      Object s = ship != null ? ship : ShipForceLedger.shipOfApplier(handle);
      long shipId = s != null ? VS2ReflectionHelper.getShipId(s) : ShipForceLedger.shipIdOfApplier(handle);
      if (s != null) {
         Object loaded = VS2ReflectionHelper.asLoadedServerShip(s);
         if (loaded != null) {
            s = loaded;
         }
      }
      if (s == null && shipId > 0L) {
         s = resolveShipById(shipId);
      }
      if (torque.lengthSqr() > 1.0 && !ShipQosManager.ensureAwakeForControl(shipId)) {
         return;
      }
      if (ShipQosManager.shouldBlockForces(shipId)) {
         return;
      }
      if (!PhysicsLoadGovernor.allowForceThisTick(handle != null ? handle : s, shipId)) {
         return;
      }
      double scale = PhysicsLoadGovernor.inducerScale(shipId);
      if (scale <= 0.0) {
         return;
      }
      if (scale != 1.0) {
         torque = torque.scale(scale);
      }
      if (!ShipQosManager.mayClearStatic(shipId)) {
         return;
      }
      clearStaticFlags(handle);
      if (s != null) {
         ShipQosManager.unsetStaticForControl(s);
      }
      long t0 = System.nanoTime();
      boolean applied = s != null && RadarShipForceInducer.addTorque(s, torque.x, torque.y, torque.z);
      if (!applied && handle != null) {
         try {
            if (isGtpa(handle) && shipId > 0L) {
               Method m = handle.getClass().getMethod("applyInvariantTorque", long.class, Class.forName("org.joml.Vector3dc"));
               Object j = joml(handle, torque.x, torque.y, torque.z);
               m.invoke(handle, shipId, j);
            } else {
               Method m = handle.getClass().getMethod("applyInvariantTorque", Class.forName("org.joml.Vector3dc"));
               Object j = joml(handle, torque.x, torque.y, torque.z);
               m.invoke(handle, j);
            }
            applied = true;
         } catch (Throwable var12) {
            System.err.println("[ForceBus] torque failed: " + var12.getMessage());
         }
      }
      if (applied) {
         if (handle != null) {
            ShipForceLedger.recordViaApplier(handle, false, torque.length(), System.nanoTime() - t0);
         } else if (shipId > 0L) {
            ShipForceLedger.recordForce(shipId, torque.length());
         }
      }
   }

   /** Only bind an existing attachment. Never create an applier or touch its static flag during a survey. */
   public static boolean observeLegacyApplier(Object ship, long id) {
      if (!VsVersion.hasGameTickForceApplier()) return false;
      try {
         Class<?> type = ReflectCache.classVia(ship.getClass(), "org.valkyrienskies.mod.common.util.GameTickForceApplier");
         Method getter = ReflectCache.publicMethod(ship.getClass(), "getAttachment", Class.class);
         if (type == null || getter == null) return false;
         Object applier = getter.invoke(ship, type);
         if (applier != null) ShipForceLedger.bindApplier(applier, id);
         return true;
      } catch (ReflectiveOperationException | RuntimeException ignored) {
         return false;
      }
   }

   public static void syncStatic(@Nullable Object ship, boolean value) {
      if (ship != null) {
         try {
            if (VsVersion.hasGameTickForceApplier()) {
               Class<?> gtfClass = ReflectCache.classVia(ship.getClass(), "org.valkyrienskies.mod.common.util.GameTickForceApplier");
               if (gtfClass == null) {
                  throw new ClassNotFoundException("org.valkyrienskies.mod.common.util.GameTickForceApplier");
               }

               Method m = ReflectCache.firstPublicMethod(ship.getClass(), "getAttachment", 1);
               if (m != null) {
                  Object gtf = m.invoke(ship, gtfClass);
                  if (gtf != null) {
                     Method set = ReflectCache.publicMethod(gtf.getClass(), "setStatic", boolean.class);
                     if (set == null) {
                        throw new NoSuchMethodException(gtf.getClass().getName() + ".setStatic(boolean)");
                     }
                     set.invoke(gtf, value);
                  }
               }
            }

            if (VsVersion.hasGameToPhysicsAdapter() && value) {
               Object gtpa = resolveGtpaForShip(ship);
               long id = VS2ReflectionHelper.getShipId(ship);
               if (gtpa != null && id > 0L) {
                  Method set = ReflectCache.publicMethod(gtpa.getClass(), "setStatic", long.class, boolean.class);
                  if (set == null) {
                     throw new NoSuchMethodException(gtpa.getClass().getName() + ".setStatic(long,boolean)");
                  }
                  set.invoke(gtpa, id, value);
               }
            }
         } catch (Throwable var9) {
         }
      }
   }

   private static boolean isGtpa(Object handle) {
      return handle != null && handle.getClass().getName().contains("GameToPhysicsAdapter");
   }

   private static void invokeGtpaForce(Object gtpa, long shipId, Vec3 force) {
      try {
         Method m = gtpa.getClass().getMethod("applyInvariantForce", long.class, Class.forName("org.joml.Vector3dc"));
         m.invoke(gtpa, shipId, joml(gtpa, force.x, force.y, force.z));
      } catch (Throwable var5) {
         System.err.println("[ForceBus] GTPA force failed: " + var5.getMessage());
      }
   }

   private static void invokeGtfForce(Object gtf, Vec3 force) {
      try {
         Method m = gtf.getClass().getMethod("applyInvariantForce", Class.forName("org.joml.Vector3dc"));
         m.invoke(gtf, joml(gtf, force.x, force.y, force.z));
      } catch (Throwable var3) {
         System.err.println("[ForceBus] GTF force failed: " + var3.getMessage());
      }
   }

   private static Object joml(Object ctx, double x, double y, double z) throws Exception {
      ClassLoader cl = ctx.getClass().getClassLoader();
      Class<?> v3d = Class.forName("org.joml.Vector3d", true, cl);
      return v3d.getConstructor(double.class, double.class, double.class).newInstance(x, y, z);
   }

   private static void clearStaticFlags(@Nullable Object handle) {
      if (handle != null) {
         Method set = ReflectCache.publicMethod(handle.getClass(), "setStatic", boolean.class);
         if (set != null) {
            try {
               set.invoke(handle, false);
               return;
            } catch (Throwable var4) {
            }
         }
         Method toBe = ReflectCache.publicMethod(handle.getClass(), "setToBeStatic", boolean.class);
         if (toBe != null) {
            try {
               toBe.invoke(handle, false);
            } catch (Throwable var3) {
            }
         }
      }
   }

   @Nullable
   private static Object resolveGtpaForShip(Object ship) {
      try {
         MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
         if (server == null) {
            return null;
         }

         for (ServerLevel level : server.getAllLevels()) {
            Object found = VS2ReflectionHelper.getShipById(level, VS2ReflectionHelper.getShipId(ship));
            if (found != null) {
               return gtpaForLevel(level);
            }
         }
      } catch (Throwable var5) {
      }

      return null;
   }

   @Nullable
   public static Object gtpaForLevel(@Nullable ServerLevel level) {
      if (level != null && VsVersion.hasGameToPhysicsAdapter()) {
         long key = (long)System.identityHashCode(level);
         Object cached = GTPA_BY_LEVEL.get(key);
         if (cached != null) {
            return cached;
         } else {
            try {
               Object world = level.getClass().getMethod("getShipObjectWorld").invoke(level);
               if (world != null) {
                  for (String name : new String[]{"getGameToPhysicsAdapter", "getGtpa", "gameToPhysicsAdapter"}) {
                     try {
                        Method m = world.getClass().getMethod(name);
                        Object gtpa = m.invoke(world);
                        if (gtpa != null) {
                           GTPA_BY_LEVEL.put(key, gtpa);
                           return gtpa;
                        }
                     } catch (NoSuchMethodException var11) {
                     }
                  }

                  for (Field f : world.getClass().getDeclaredFields()) {
                     if (f.getType().getName().contains("GameToPhysicsAdapter")) {
                        f.setAccessible(true);
                        Object gtpa = f.get(world);
                        if (gtpa != null) {
                           GTPA_BY_LEVEL.put(key, gtpa);
                           return gtpa;
                        }
                     }
                  }
               }

               // VS 2.3 只有 GameTickForceApplier。类存在 ≠ 已接到 ship world；
               // 禁止 new 孤儿 GTPA，否则 attach 不再回退 GTF，旋翼/潜水器出力进黑洞。
               return null;
            } catch (Throwable var12) {
               System.err.println("[ForceBus] gtpaForLevel: " + var12.getMessage());
               return null;
            }
         }
      } else {
         return null;
      }
   }

   @Nullable
   private static Object attachLegacyGtf(Object ship) {
      try {
         ClassLoader cl = ship.getClass().getClassLoader();
         Class<?> gtfClass = Class.forName("org.valkyrienskies.mod.common.util.GameTickForceApplier", true, cl);
         Method getAttachment = null;

         for (Method m : ship.getClass().getMethods()) {
            if (m.getName().equals("getAttachment") && m.getParameterCount() == 1) {
               getAttachment = m;
               break;
            }
         }

         if (getAttachment != null) {
            Object existing = getAttachment.invoke(ship, gtfClass);
            if (existing != null) {
               ShipForceLedger.bindApplier(existing, ship);
               clearStaticFlags(existing);
               return existing;
            }
         }

         Object gtf = gtfClass.getDeclaredConstructor().newInstance();
         Method saveAttachment = null;

         for (Method mx : ship.getClass().getMethods()) {
            if (mx.getName().equals("saveAttachment") && mx.getParameterCount() == 2) {
               saveAttachment = mx;
               break;
            }
         }

         if (saveAttachment != null) {
            saveAttachment.invoke(ship, gtfClass, gtf);
            ShipForceLedger.bindApplier(gtf, ship);
            clearStaticFlags(gtf);
            return gtf;
         }
      } catch (Throwable var10) {
         System.err.println("[ForceBus] legacy GTF attach failed: " + var10.getMessage());
      }

      return null;
   }

   private static double massOf(Object ship) {
      double m = VS2ReflectionHelper.getMass(ship);
      return m > 1.0 ? m : 100000.0;
   }

   @Nullable
   private static Object resolveShipById(long shipId) {
      if (shipId <= 0L) {
         return null;
      } else {
         try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
               return null;
            }

            for (ServerLevel level : server.getAllLevels()) {
               Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
               if (ship == null) {
                  ship = VS2ReflectionHelper.asLoadedServerShip(VS2ReflectionHelper.getShipById(level, shipId));
               }
               if (ship != null) {
                  return ship;
               }
            }
         } catch (Throwable var6) {
         }

         return null;
      }
   }
}
