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

import com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib.Vector3dValue;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class Vector3dLib
extends TwoArgFunction {
    Vector3dLib() {
    }

    public LuaValue call(LuaValue modName, LuaValue env) {
        LuaTable vector3d = new LuaTable();
        vector3d.set("new", (LuaValue)new Vector3dConstructor());
        env.set("Vector3d", (LuaValue)vector3d);
        return LuaValue.NIL;
    }

    private static class Vector3dConstructor
    extends VarArgFunction {
        private Vector3dConstructor() {
        }

        public Varargs invoke(Varargs args) {
            double x = args.optdouble(1, 0.0);
            double y = args.optdouble(2, 0.0);
            double z = args.optdouble(3, 0.0);
            return new Vector3dValue(x, y, z);
        }
    }
}

