package com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class QuaterniondLib extends TwoArgFunction {
   public LuaValue call(LuaValue modName, LuaValue env) {
      LuaTable quaterniond = new LuaTable();
      quaterniond.set("new", new QuaterniondLib.QuaterniondConstructor());
      env.set("Quaterniond", quaterniond);
      return LuaValue.NIL;
   }

   private static class QuaterniondConstructor extends VarArgFunction {
      public Varargs invoke(Varargs args) {
         double x = args.optdouble(1, 0.0);
         double y = args.optdouble(2, 0.0);
         double z = args.optdouble(3, 0.0);
         double w = args.optdouble(4, 1.0);
         return new QuaterniondValue(x, y, z, w);
      }
   }
}
