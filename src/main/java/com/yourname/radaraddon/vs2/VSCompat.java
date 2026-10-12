package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vs2.facade.ForceBus;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3d;

public class VSCompat {
   private static final double FORCE_DT = 0.05;

   @Nullable
   public static Object getShipAt(Level level, BlockPos pos) {
      return VS2ReflectionHelper.getShipManagingPos(level, pos);
   }

   public static double getShipCenterY(Object ship) {
      if (ship == null) {
         return 64.0;
      } else {
         Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
         return pos != null ? pos.y : 64.0;
      }
   }

   public static double getShipMass(Object ship) {
      if (ship == null) {
         return 100000.0;
      } else {
         double viaHelper = VS2ReflectionHelper.getMass(ship);
         if (viaHelper > 1.0) {
            return viaHelper;
         } else {
            try {
               Object inertia = ship.getClass().getMethod("getInertiaData").invoke(ship);
               if (inertia != null) {
                  try {
                     return ((Number)inertia.getClass().getMethod("getShipMass").invoke(inertia)).doubleValue();
                  } catch (Exception var7) {
                     try {
                        return ((Number)inertia.getClass().getMethod("getMass").invoke(inertia)).doubleValue();
                     } catch (Exception var6) {
                     }
                  }
               }
            } catch (Exception var8) {
            }

            try {
               return ((Number)ship.getClass().getMethod("getMass").invoke(ship)).doubleValue();
            } catch (Exception var5) {
               return 100000.0;
            }
         }
      }
   }

   public static double getShipVelocityY(Object ship) {
      if (ship == null) {
         return 0.0;
      } else {
         Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
         return vel != null ? vel.y : 0.0;
      }
   }

   public static double getVerticalVelocity(Object ship) {
      return getShipVelocityY(ship);
   }

   public static Vec3 getShipVelocity(Object ship) {
      if (ship == null) {
         return Vec3.ZERO;
      } else {
         Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
         return vel != null ? vel : Vec3.ZERO;
      }
   }

   public static void clearForceApplierStatic(Object applier) {
      if (applier != null) {
         try {
            Method m = applier.getClass().getMethod("setStatic", boolean.class);
            m.invoke(applier, false);
         } catch (Throwable var4) {
            try {
               applier.getClass().getMethod("setToBeStatic", boolean.class).invoke(applier, false);
               applier.getClass().getMethod("setToBeStaticUpdated", boolean.class).invoke(applier, true);
            } catch (Throwable var3) {
            }
         }
      }
   }

   public static Object attachGameTickForceApplier(Object ship) {
      return ForceBus.attach(ship);
   }

   public static void applyForceToShip(Object ship, Object applier, Vec3 force) {
      if (ship != null && applier != null) {
         ShipForceLedger.bindApplier(applier, ship);
      }

      applyForceViaApplier(applier != null ? applier : null, force, ship);
   }

   public static void applyForceRaw(Object ship, Vec3 force) {
      if (ship != null && force != null) {
         Object applier = attachGameTickForceApplier(ship);
         applyForceViaApplier(applier, force, ship);
      }
   }

   public static void applyForceViaApplier(Object applier, double forceY) {
      applyForceViaApplier(applier, new Vec3(0.0, forceY, 0.0), null);
   }

   public static void applyForceViaApplier(Object applier, Vec3 force) {
      applyForceViaApplier(applier, force, null);
   }

   private static void applyForceViaApplier(Object applier, Vec3 force, Object shipHint) {
      ForceBus.applyInvariantForce(shipHint, applier, force);
   }

   public static void applyTorqueViaApplier(Object applier, Vec3 torque) {
      Object ship = ShipForceLedger.shipOfApplier(applier);
      ForceBus.applyInvariantTorque(ship, applier, torque);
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
               Object ship = VS2ReflectionHelper.getShipById(level, shipId);
               if (ship != null) {
                  return ship;
               }
            }
         } catch (Throwable var6) {
         }

         return null;
      }
   }

   public static boolean applyVerticalImpulseFallback(Object ship, double accelY, double dtSeconds) {
      if (ship != null && !(Math.abs(accelY) < 1.0E-6)) {
         long shipId = VS2ReflectionHelper.getShipId(ship);
         if (Math.abs(accelY) > 1.0E-4 && !ShipQosManager.ensureAwakeForControl(shipId)) {
            return false;
         } else if (ShipQosManager.shouldBlockForces(shipId)) {
            return false;
         } else if (!PhysicsLoadGovernor.allowForceThisTick(ship)) {
            return false;
         } else {
            accelY *= PhysicsLoadGovernor.forceScale();
            unsetShipPhysicsStatic(ship);

            try {
               VS2RecoilHelper.applyRecoilQuiet(ship, new Vec3(0.0, accelY * dtSeconds, 0.0));
               return true;
            } catch (Throwable var8) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static void unsetShipPhysicsStatic(Object ship) {
      if (ship != null) {
         ShipQosManager.unsetStaticForControl(ship);
         Object applier = null;

         try {
            ClassLoader cl = ship.getClass().getClassLoader();
            Class<?> gtfClass = Class.forName("org.valkyrienskies.mod.common.util.GameTickForceApplier", true, cl);

            for (Method m : ship.getClass().getMethods()) {
               if (m.getName().equals("getAttachment") && m.getParameterCount() == 1) {
                  applier = m.invoke(ship, gtfClass);
                  break;
               }
            }
         } catch (Throwable var8) {
         }

         clearForceApplierStatic(applier);
      }
   }

   public static Vec3 transformToWorld(Object ship, Vec3 localPos) {
      if (ship != null && localPos != null) {
         Vec3 viaHelper = VS2ReflectionHelper.shipyardPosToWorld(ship, localPos.x, localPos.y, localPos.z);
         if (viaHelper != null) {
            return viaHelper;
         } else {
            Object transform = getShipTransform(ship);
            if (transform == null) {
               return localPos;
            } else {
               try {
                  Object matrixObj = transform.getClass().getMethod("getShipToWorld").invoke(transform);
                  Vector3d local = new Vector3d(localPos.x, localPos.y, localPos.z);
                  Vector3d world = new Vector3d();

                  try {
                     Method m = matrixObj.getClass().getMethod("transformPosition", Class.forName("org.joml.Vector3dc"), Vector3d.class);
                     m.invoke(matrixObj, local, world);
                  } catch (NoSuchMethodException var9) {
                     Method mx = matrixObj.getClass().getMethod("transform", Vector3d.class, Vector3d.class);
                     mx.invoke(matrixObj, local, world);
                  }

                  return new Vec3(world.x, world.y, world.z);
               } catch (Exception var10) {
                  System.err.println("[VSCompat] transformToWorld failed: " + var10.getMessage());
                  return localPos;
               }
            }
         }
      } else {
         return localPos;
      }
   }

   public static Vec3 transformToShip(Object ship, Vec3 worldPos) {
      Object transform = getShipTransform(ship);
      if (transform == null) {
         return worldPos;
      } else {
         try {
            Object posInWorld = transform.getClass().getMethod("getPositionInWorld").invoke(transform);
            double ox = ((Number)posInWorld.getClass().getMethod("x").invoke(posInWorld)).doubleValue();
            double oy = ((Number)posInWorld.getClass().getMethod("y").invoke(posInWorld)).doubleValue();
            double oz = ((Number)posInWorld.getClass().getMethod("z").invoke(posInWorld)).doubleValue();
            Object matrixObj = transform.getClass().getMethod("getWorldToShip").invoke(transform);
            Vector3d world = new Vector3d(worldPos.x - ox, worldPos.y - oy, worldPos.z - oz);
            Vector3d local = new Vector3d();
            Method transformMethod = null;

            for (Method m : matrixObj.getClass().getMethods()) {
               if (m.getName().equals("transform") && m.getParameterCount() == 2) {
                  Class<?> p0 = m.getParameterTypes()[0];
                  Class<?> p1 = m.getParameterTypes()[1];
                  if (p0.isAssignableFrom(Vector3d.class) && p1.isAssignableFrom(Vector3d.class)) {
                     transformMethod = m;
                     break;
                  }
               }
            }

            if (transformMethod == null) {
               return worldPos;
            } else {
               transformMethod.invoke(matrixObj, world, local);
               return new Vec3(local.x, local.y, local.z);
            }
         } catch (Exception var20) {
            System.err.println("[VSCompat] transformToShip failed: " + var20.getMessage());
            var20.printStackTrace();
            return worldPos;
         }
      }
   }

   public static Vec3 transformDirectionToWorld(Object ship, Vec3 localDir) {
      if (ship != null && localDir != null) {
         Vec3 viaHelper = VS2ReflectionHelper.transformDirectionToWorld(ship, localDir);
         if (viaHelper != null) {
            return viaHelper;
         } else {
            Object transform = getShipTransform(ship);
            if (transform == null) {
               return localDir;
            } else {
               try {
                  Object matrixObj = transform.getClass().getMethod("getShipToWorld").invoke(transform);
                  Vector3d local = new Vector3d(localDir.x, localDir.y, localDir.z);
                  Vector3d world = new Vector3d();

                  try {
                     Method m = matrixObj.getClass().getMethod("transformDirection", Class.forName("org.joml.Vector3dc"), Vector3d.class);
                     m.invoke(matrixObj, local, world);
                  } catch (NoSuchMethodException var9) {
                     Method mx = matrixObj.getClass().getMethod("transform", Vector3d.class, Vector3d.class);
                     mx.invoke(matrixObj, local, world);
                  }

                  return new Vec3(world.x, world.y, world.z);
               } catch (Exception var10) {
                  return localDir;
               }
            }
         }
      } else {
         return localDir;
      }
   }

   private static Object getShipTransform(Object ship) {
      if (ship == null) {
         return null;
      } else {
         try {
            return ship.getClass().getMethod("getTransform").invoke(ship);
         } catch (Exception var2) {
            return null;
         }
      }
   }

   private static Method findMethodByName(Class<?> clazz, String name, int paramCount) {
      for (Method m : clazz.getMethods()) {
         if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
            return m;
         }
      }

      return null;
   }
}
