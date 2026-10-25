package com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class Vector3dLib extends TwoArgFunction {
   public LuaValue call(LuaValue modName, LuaValue env) {
      LuaTable vector3d = new LuaTable();
      vector3d.set("new", new Vector3dLib.Vector3dConstructor());
      env.set("Vector3d", vector3d);
      return LuaValue.NIL;
   }

   private static class Vector3dConstructor extends VarArgFunction {
      public Varargs invoke(Varargs args) {
         double x = args.optdouble(1, 0.0);
         double y = args.optdouble(2, 0.0);
         double z = args.optdouble(3, 0.0);
         return new Vector3dValue(x, y, z);
      }
   }
}
