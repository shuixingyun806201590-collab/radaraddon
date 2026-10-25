/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib;

import com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib.QuaterniondValue;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class QuaterniondLib
extends TwoArgFunction {
    QuaterniondLib() {
    }

    public LuaValue call(LuaValue modName, LuaValue env) {
        LuaTable quaterniond = new LuaTable();
        quaterniond.set("new", (LuaValue)new QuaterniondConstructor());
        env.set("Quaterniond", (LuaValue)quaterniond);
        return LuaValue.NIL;
    }

    private static class QuaterniondConstructor
    extends VarArgFunction {
        private QuaterniondConstructor() {
        }

        public Varargs invoke(Varargs args) {
            double x = args.optdouble(1, 0.0);
            double y = args.optdouble(2, 0.0);
            double z = args.optdouble(3, 0.0);
            double w = args.optdouble(4, 1.0);
            return new QuaterniondValue(x, y, z, w);
        }
    }
}

