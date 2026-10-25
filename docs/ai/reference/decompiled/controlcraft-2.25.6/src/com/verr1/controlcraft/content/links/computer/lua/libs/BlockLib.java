package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.lua.IComputerCommonContext;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class BlockLib extends TwoArgFunction {
   private final IComputerCommonContext context;

   public BlockLib(IComputerCommonContext context) {
      this.context = context;
   }

   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaValue library = tableOf();
      library.set("frontLocal", this.vectorGetter(env, this.context::frontLocal));
      library.set("front", this.vectorGetter(env, this.context::front));
      library.set("leftLocal", this.vectorGetter(env, this.context::leftLocal));
      library.set("left", this.vectorGetter(env, this.context::left));
      library.set("upLocal", this.vectorGetter(env, this.context::upLocal));
      library.set("up", this.vectorGetter(env, this.context::up));
      library.set("yardPosition", this.vectorGetter(env, this.context::positionModel));
      env.set("Block", library);
      return library;
   }

   private ZeroArgFunction vectorGetter(final LuaValue env, final BlockLib.VectorSupplier supplier) {
      return new ZeroArgFunction() {
         public LuaValue call() {
            return BlockLib.this.toLuaVector(env, supplier.get());
         }
      };
   }

   private LuaValue toLuaVector(LuaValue env, Vector3dc vector) {
      LuaValue vectorType = env.get("Vector3d");
      LuaValue ctor = vectorType.get("new");
      if (vectorType.istable() && ctor.isfunction()) {
         Varargs result = ctor.invoke(
            LuaValue.varargsOf(new LuaValue[]{vectorType, LuaValue.valueOf(vector.x()), LuaValue.valueOf(vector.y()), LuaValue.valueOf(vector.z())})
         );
         return result.arg1();
      } else {
         LuaValue fallback = tableOf();
         fallback.set("x", LuaValue.valueOf(vector.x()));
         fallback.set("y", LuaValue.valueOf(vector.y()));
         fallback.set("z", LuaValue.valueOf(vector.z()));
         return fallback;
      }
   }

   @FunctionalInterface
   private interface VectorSupplier {
      Vector3dc get();
   }
}
