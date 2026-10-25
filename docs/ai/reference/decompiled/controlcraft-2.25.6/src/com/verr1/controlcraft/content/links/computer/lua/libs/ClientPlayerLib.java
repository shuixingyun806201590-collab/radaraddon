package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

public class ClientPlayerLib extends TwoArgFunction {
   private static final double EPSILON = 1.0E-6;
   private static final Matrix4dc IDENTITY = new Matrix4d();
   private final IComputerClientContext context;

   public ClientPlayerLib(IComputerClientContext context) {
      this.context = context;
   }

   public LuaValue call(LuaValue modname, final LuaValue env) {
      LuaValue library = tableOf();
      library.set("roll", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            if (player == null) {
               return LuaValue.valueOf(0.0);
            } else {
               float partial = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0F;
               return LuaValue.valueOf((double)player.m_5675_(partial));
            }
         }
      });
      library.set("pitch", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            if (player == null) {
               return LuaValue.valueOf(0.0);
            } else {
               float partial = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0F;
               return LuaValue.valueOf((double)player.m_5686_(partial));
            }
         }
      });
      library.set("getShipMountedToData", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            if (player == null) {
               return NIL;
            } else {
               Float partialTicks = args.narg() >= 1 ? (float)args.checkdouble(1) : null;
               ShipMountedToData data = VSGameUtilsKt.getShipMountedToData(player, partialTicks);
               if (data == null) {
                  return NIL;
               } else {
                  LuaTable table = new LuaTable();
                  table.set("shipMountedTo", CoerceJavaToLua.coerce(data.getShipMountedTo()));
                  table.set("shipMountedToId", LuaValue.valueOf((double)data.getShipMountedTo().getId()));
                  table.set("mountPosInShip", ClientPlayerLib.toLuaVec(data.getMountPosInShip(), env));
                  return table;
               }
            }
         }
      });
      library.set(
         "getPlayerWatch",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               LocalPlayer player = Minecraft.m_91087_().f_91074_;
               if (player == null) {
                  return NIL;
               } else {
                  float partialTicks = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0F;
                  ClientPlayerLib.ScreenProjectionPlane plane = ClientPlayerLib.this.getScreenProjectionPlane();
                  ClientPlayerLib.ScreenProjectionResult result = ClientPlayerLib.projectRayToScreen(
                     ClientPlayerLib.getPlayerEyePosition(player, partialTicks), ClientPlayerLib.getPlayerViewDirectionWorld(player, partialTicks), plane
                  );
                  return ClientPlayerLib.toLuaProjection(result, env);
               }
            }
         }
      );
      library.set(
         "projectWorldPoint",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               LocalPlayer player = Minecraft.m_91087_().f_91074_;
               if (player == null) {
                  return NIL;
               } else {
                  ClientPlayerLib.ProjectWorldPointArgs parsed = ClientPlayerLib.parseProjectWorldPointArgs(args);
                  if (parsed == null) {
                     return NIL;
                  } else {
                     Vector3d eyePosition = ClientPlayerLib.getPlayerEyePosition(player, parsed.partialTicks());
                     ClientPlayerLib.ScreenProjectionResult result = ClientPlayerLib.projectRayToScreen(
                        eyePosition, new Vector3d(parsed.worldPosition()).sub(eyePosition), ClientPlayerLib.this.getScreenProjectionPlane()
                     );
                     return ClientPlayerLib.toLuaProjection(result, env);
                  }
               }
            }
         }
      );
      env.set("Player", library);
      return library;
   }

   @Nullable
   private ClientPlayerLib.ScreenProjectionPlane getScreenProjectionPlane() {
      ComputerScreen screen = this.context.getScreen();
      if (screen == null) {
         return null;
      } else {
         Quaterniond computerRotation = new Quaterniond(this.context.getPhysAccess().quaternionToWorld());
         Vector3d normalLocal = safeNormalize(new Vector3d(this.context.frontLocal()).negate());
         if (normalLocal == null) {
            return null;
         } else {
            Vector3d screenRightLocal = new Vector3d(0.0, 1.0, 0.0).cross(normalLocal, new Vector3d());
            if (screenRightLocal.lengthSquared() < 1.0E-6) {
               screenRightLocal = new Vector3d(this.context.leftLocal()).negate();
            }

            screenRightLocal = safeNormalize(screenRightLocal);
            if (screenRightLocal == null) {
               return null;
            } else {
               Vector3d screenUpLocal = new Vector3d(normalLocal).cross(screenRightLocal);
               if (screenUpLocal.lengthSquared() < 1.0E-6) {
                  screenUpLocal = new Vector3d(this.context.upLocal());
               }

               screenUpLocal = safeNormalize(screenUpLocal);
               if (screenUpLocal == null) {
                  return null;
               } else {
                  Vector3d normalWorld = safeNormalize(computerRotation.transform(normalLocal, new Vector3d()));
                  Vector3d screenRightWorld = safeNormalize(computerRotation.transform(screenRightLocal, new Vector3d()));
                  Vector3d screenUpWorld = safeNormalize(computerRotation.transform(screenUpLocal, new Vector3d()));
                  if (normalWorld != null && screenRightWorld != null && screenUpWorld != null) {
                     Vector3d screenCenterWorld = new Vector3d(this.context.getPhysAccess().position())
                        .add(
                           computerRotation.transform(
                              new Vector3d(0.0, 1.0, 0.0)
                                 .fma(0.001, normalLocal)
                                 .fma((double)screen.getOffsetX(), screenRightLocal)
                                 .fma((double)screen.getOffsetY(), screenUpLocal)
                                 .fma((double)screen.getOffsetZ(), normalLocal),
                              new Vector3d()
                           )
                        );
                     return new ClientPlayerLib.ScreenProjectionPlane(
                        screen.getDisplayMetrics(), screenCenterWorld, normalWorld, screenRightWorld, screenUpWorld
                     );
                  } else {
                     return null;
                  }
               }
            }
         }
      }
   }

   private static Matrix4dc getPlayerShipToWorld(LocalPlayer player, float partialTicks) {
      ShipMountedToData data = VSGameUtilsKt.getShipMountedToData(player, partialTicks);
      return data != null && data.getShipMountedTo() != null ? data.getShipMountedTo().getShipToWorld() : IDENTITY;
   }

   private static Vector3d viewDirectionInShip(float yawDeg, float pitchDeg) {
      double yaw = Math.toRadians((double)yawDeg);
      double pitch = Math.toRadians((double)pitchDeg);
      double cosPitch = Math.cos(pitch);
      return new Vector3d(Math.sin(-yaw) * cosPitch, Math.sin(-pitch), Math.cos(yaw) * cosPitch).normalize();
   }

   private static Vector3d getPlayerEyePosition(LocalPlayer player, float partialTicks) {
      return ValkyrienSkies.toJOML(player.m_20299_(partialTicks));
   }

   private static Vector3d getPlayerViewDirectionWorld(LocalPlayer player, float partialTicks) {
      Vector3d rayDirectionLocal = viewDirectionInShip(player.m_5675_(partialTicks), player.m_5686_(partialTicks));
      return safeNormalize(getPlayerShipToWorld(player, partialTicks).transformDirection(rayDirectionLocal, new Vector3d()));
   }

   @Nullable
   private static ClientPlayerLib.ScreenProjectionResult projectRayToScreen(
      Vector3dc rayOrigin, @Nullable Vector3dc rayDirection, @Nullable ClientPlayerLib.ScreenProjectionPlane plane
   ) {
      if (plane != null && rayDirection != null && !(rayDirection.lengthSquared() < 1.0E-6)) {
         Vector3d normalizedDirection = new Vector3d(rayDirection).normalize();
         double denominator = normalizedDirection.dot(plane.normalWorld());
         if (Math.abs(denominator) < 1.0E-6) {
            return null;
         } else {
            double distance = new Vector3d(plane.screenCenterWorld()).sub(rayOrigin).dot(plane.normalWorld()) / denominator;
            if (distance <= 0.0) {
               return null;
            } else {
               Vector3d hitPosWorld = new Vector3d(rayOrigin).fma(distance, normalizedDirection);
               Vector3d relativeHit = new Vector3d(hitPosWorld).sub(plane.screenCenterWorld());
               double localX = relativeHit.dot(plane.screenRightWorld());
               double localY = relativeHit.dot(plane.screenUpWorld());
               double pixelX = (localX / (double)plane.metrics().surfaceWidth() + 0.5) * (double)plane.metrics().pixelWidth();
               double pixelY = (0.5 - localY / (double)plane.metrics().surfaceHeight()) * (double)plane.metrics().pixelHeight();
               boolean onScreen = pixelX >= 0.0
                  && pixelX <= (double)plane.metrics().pixelWidth()
                  && pixelY >= 0.0
                  && pixelY <= (double)plane.metrics().pixelHeight();
               return new ClientPlayerLib.ScreenProjectionResult(pixelX, pixelY, distance, onScreen, hitPosWorld, new Vector3d(plane.screenCenterWorld()));
            }
         }
      } else {
         return null;
      }
   }

   private static LuaValue toLuaProjection(@Nullable ClientPlayerLib.ScreenProjectionResult projection, LuaValue env) {
      if (projection == null) {
         return LuaValue.NIL;
      } else {
         LuaTable table = new LuaTable();
         table.set("x", LuaValue.valueOf(projection.x()));
         table.set("y", LuaValue.valueOf(projection.y()));
         table.set("distance", LuaValue.valueOf(projection.distance()));
         table.set("onScreen", LuaValue.valueOf(projection.onScreen()));
         table.set("hitPosInWorld", toLuaVec(projection.hitPosWorld(), env));
         table.set("screenCenterInWorld", toLuaVec(projection.screenCenterWorld(), env));
         table.set("hitPosInShip", toLuaVec(projection.hitPosWorld(), env));
         table.set("screenCenterInShip", toLuaVec(projection.screenCenterWorld(), env));
         return table;
      }
   }

   @Nullable
   private static ClientPlayerLib.ProjectWorldPointArgs parseProjectWorldPointArgs(Varargs args) {
      if (args.narg() >= 3 && args.arg(1).isnumber() && args.arg(2).isnumber() && args.arg(3).isnumber()) {
         float partialTicks = args.narg() >= 4 ? (float)args.checkdouble(4) : 0.0F;
         return new ClientPlayerLib.ProjectWorldPointArgs(new Vector3d(args.checkdouble(1), args.checkdouble(2), args.checkdouble(3)), partialTicks);
      } else if (args.narg() < 1) {
         return null;
      } else {
         Vector3d worldPosition = toVector(args.arg(1));
         if (worldPosition == null) {
            return null;
         } else {
            float partialTicks = args.narg() >= 2 ? (float)args.checkdouble(2) : 0.0F;
            return new ClientPlayerLib.ProjectWorldPointArgs(worldPosition, partialTicks);
         }
      }
   }

   @Nullable
   private static Vector3d toVector(LuaValue value) {
      if (value.touserdata() instanceof Vector3dc vector) {
         return new Vector3d(vector);
      } else if (!value.istable()) {
         return null;
      } else {
         LuaValue x = value.get("x");
         LuaValue y = value.get("y");
         LuaValue z = value.get("z");
         return x.isnumber() && y.isnumber() && z.isnumber() ? new Vector3d(x.checkdouble(), y.checkdouble(), z.checkdouble()) : null;
      }
   }

   @Nullable
   private static Vector3d safeNormalize(Vector3d vector) {
      return vector.lengthSquared() < 1.0E-6 ? null : vector.normalize();
   }

   private static LuaValue toLuaVec(Vector3dc v, LuaValue env) {
      if (v == null) {
         return LuaValue.NIL;
      } else {
         LuaValue vec = env.get("Vector3d");
         if (!vec.isnil()) {
            LuaValue ctorMethod = vec.get("new");
            if (ctorMethod.isfunction()) {
               return ctorMethod.invoke(LuaValue.varargsOf(new LuaValue[]{vec, LuaValue.valueOf(v.x()), LuaValue.valueOf(v.y()), LuaValue.valueOf(v.z())}))
                  .arg1();
            }

            if (vec.isfunction()) {
               return vec.call(LuaValue.valueOf(v.x()), LuaValue.valueOf(v.y()), LuaValue.valueOf(v.z()));
            }
         }

         LuaTable t = new LuaTable();
         t.set("x", LuaValue.valueOf(v.x()));
         t.set("y", LuaValue.valueOf(v.y()));
         t.set("z", LuaValue.valueOf(v.z()));
         return t;
      }
   }

   private static record ProjectWorldPointArgs(Vector3d worldPosition, float partialTicks) {
   }

   private static record ScreenProjectionPlane(
      ComputerDisplayMetrics metrics, Vector3d screenCenterWorld, Vector3d normalWorld, Vector3d screenRightWorld, Vector3d screenUpWorld
   ) {
   }

   private static record ScreenProjectionResult(double x, double y, double distance, boolean onScreen, Vector3d hitPosWorld, Vector3d screenCenterWorld) {
   }
}
