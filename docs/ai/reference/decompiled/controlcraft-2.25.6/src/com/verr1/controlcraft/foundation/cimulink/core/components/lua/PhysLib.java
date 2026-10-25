package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class PhysLib extends TwoArgFunction {
   private final IPhysAccess source;

   public PhysLib(@NotNull IPhysAccess source) {
      this.source = source;
   }

   public LuaValue call(LuaValue modname, final LuaValue env) {
      LuaTable phys = new LuaTable();
      phys.set("position", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaVec(PhysLib.this.source.position(), env);
         }
      });
      phys.set("positionCenterModel", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaVec(PhysLib.this.source.positionCenterModel(), env);
         }
      });
      phys.set("positionCenter", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaVec(PhysLib.this.source.positionCenter(), env);
         }
      });
      phys.set("velocity", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaVec(PhysLib.this.source.velocity(), env);
         }
      });
      phys.set("angularVelocity", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaVec(PhysLib.this.source.angularVelocity(), env);
         }
      });
      phys.set("quaternionToWorld", new ZeroArgFunction() {
         public LuaValue call() {
            return PhysLib.toLuaQuat(PhysLib.this.source.quaternionToWorld(), env);
         }
      });
      phys.set("mass", new ZeroArgFunction() {
         public LuaValue call() {
            return LuaValue.valueOf(PhysLib.this.source.mass());
         }
      });
      phys.set("inertia", new ZeroArgFunction() {
         public LuaValue call() {
            return LuaValue.valueOf(PhysLib.this.source.inertia());
         }
      });
      env.set("Phys", phys);
      return phys;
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

   private static LuaValue toLuaQuat(Quaterniondc q, LuaValue env) {
      if (q == null) {
         return LuaValue.NIL;
      } else {
         LuaValue quat = env.get("Quaterniond");
         if (!quat.isnil()) {
            LuaValue ctorMethod = quat.get("new");
            if (ctorMethod.isfunction()) {
               return ctorMethod.invoke(
                     LuaValue.varargsOf(
                        new LuaValue[]{quat, LuaValue.valueOf(q.x()), LuaValue.valueOf(q.y()), LuaValue.valueOf(q.z()), LuaValue.valueOf(q.w())}
                     )
                  )
                  .arg1();
            }

            if (quat.isfunction()) {
               return quat.invoke(
                     LuaValue.varargsOf(
                        new LuaValue[]{quat, LuaValue.valueOf(q.x()), LuaValue.valueOf(q.y()), LuaValue.valueOf(q.z()), LuaValue.valueOf(q.w())}
                     )
                  )
                  .arg1();
            }
         }

         LuaTable t = new LuaTable();
         t.set("x", LuaValue.valueOf(q.x()));
         t.set("y", LuaValue.valueOf(q.y()));
         t.set("z", LuaValue.valueOf(q.z()));
         t.set("w", LuaValue.valueOf(q.w()));
         return t;
      }
   }
}
