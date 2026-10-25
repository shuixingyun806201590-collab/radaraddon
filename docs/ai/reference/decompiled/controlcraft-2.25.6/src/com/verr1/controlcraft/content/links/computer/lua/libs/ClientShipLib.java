package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ClientShipWorldCore;

public class ClientShipLib extends TwoArgFunction {
   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaValue library = tableOf();
      library.set("getAllShips", new ZeroArgFunction() {
         public LuaValue call() {
            LuaTable ships = new LuaTable();
            ClientShipWorldCore shipWorld = ClientShipLib.getShipWorld();
            if (shipWorld == null) {
               return ships;
            } else {
               int index = 1;

               for (ClientShip ship : shipWorld.getLoadedShips()) {
                  ships.set(index++, LuaValue.valueOf((double)ship.getId()));
               }

               return ships;
            }
         }
      });
      library.set("getPositionOf", this.vectorGetter(env, ship -> ship.getTransform().getPositionInWorld()));
      library.set("getVelocityOf", this.vectorGetter(env, Ship::getVelocity));
      library.set("getQuaternionOf", this.quaternionGetter(env, ship -> ship.getTransform().getShipToWorldRotation()));
      library.set("getAngularVelocityOf", this.vectorGetter(env, Ship::getOmega));
      env.set("Ship", library);
      return library;
   }

   private VarArgFunction vectorGetter(final LuaValue env, final ClientShipLib.VectorGetter getter) {
      return new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientShipLib.toLuaVector(env, ClientShipLib.findShip(args.checklong(1)).map(getter::get).orElse(null));
         }
      };
   }

   private VarArgFunction quaternionGetter(final LuaValue env, final ClientShipLib.QuaternionGetter getter) {
      return new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientShipLib.toLuaQuaternion(env, ClientShipLib.findShip(args.checklong(1)).map(getter::get).orElse(null));
         }
      };
   }

   private static Optional<ClientShip> findShip(long id) {
      ClientShipWorldCore shipWorld = getShipWorld();
      return shipWorld == null ? Optional.empty() : shipWorld.getLoadedShips().stream().filter(ship -> ship.getId() == id).findFirst();
   }

   @Nullable
   private static ClientShipWorldCore getShipWorld() {
      Minecraft client = Minecraft.m_91087_();
      return client.f_91073_ == null ? null : ValkyrienSkies.getShipWorld(client);
   }

   private static LuaValue toLuaVector(LuaValue env, @Nullable Vector3dc vector) {
      if (vector == null) {
         return LuaValue.NIL;
      } else {
         LuaValue vectorType = env.get("Vector3d");
         LuaValue ctor = vectorType.get("new");
         if (vectorType.istable() && ctor.isfunction()) {
            return ctor.invoke(
                  LuaValue.varargsOf(new LuaValue[]{vectorType, LuaValue.valueOf(vector.x()), LuaValue.valueOf(vector.y()), LuaValue.valueOf(vector.z())})
               )
               .arg1();
         } else {
            LuaTable fallback = new LuaTable();
            fallback.set("x", LuaValue.valueOf(vector.x()));
            fallback.set("y", LuaValue.valueOf(vector.y()));
            fallback.set("z", LuaValue.valueOf(vector.z()));
            return fallback;
         }
      }
   }

   private static LuaValue toLuaQuaternion(LuaValue env, @Nullable Quaterniondc quaternion) {
      if (quaternion == null) {
         return LuaValue.NIL;
      } else {
         LuaValue quaternionType = env.get("Quaterniond");
         LuaValue ctor = quaternionType.get("new");
         if (quaternionType.istable() && ctor.isfunction()) {
            return ctor.invoke(
                  LuaValue.varargsOf(
                     new LuaValue[]{
                        quaternionType,
                        LuaValue.valueOf(quaternion.x()),
                        LuaValue.valueOf(quaternion.y()),
                        LuaValue.valueOf(quaternion.z()),
                        LuaValue.valueOf(quaternion.w())
                     }
                  )
               )
               .arg1();
         } else {
            LuaTable fallback = new LuaTable();
            fallback.set("x", LuaValue.valueOf(quaternion.x()));
            fallback.set("y", LuaValue.valueOf(quaternion.y()));
            fallback.set("z", LuaValue.valueOf(quaternion.z()));
            fallback.set("w", LuaValue.valueOf(quaternion.w()));
            return fallback;
         }
      }
   }

   @FunctionalInterface
   private interface QuaternionGetter {
      Quaterniondc get(ClientShip var1);
   }

   @FunctionalInterface
   private interface VectorGetter {
      Vector3dc get(ClientShip var1);
   }
}
