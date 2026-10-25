/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.ZeroArgFunction
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.lua.IComputerCommonContext;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class BlockLib
extends TwoArgFunction {
    private final IComputerCommonContext context;

    public BlockLib(IComputerCommonContext context) {
        this.context = context;
    }

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = BlockLib.tableOf();
        library.set("frontLocal", (LuaValue)this.vectorGetter(env, this.context::frontLocal));
        library.set("front", (LuaValue)this.vectorGetter(env, this.context::front));
        library.set("leftLocal", (LuaValue)this.vectorGetter(env, this.context::leftLocal));
        library.set("left", (LuaValue)this.vectorGetter(env, this.context::left));
        library.set("upLocal", (LuaValue)this.vectorGetter(env, this.context::upLocal));
        library.set("up", (LuaValue)this.vectorGetter(env, this.context::up));
        library.set("yardPosition", (LuaValue)this.vectorGetter(env, this.context::positionModel));
        env.set("Block", (LuaValue)library);
        return library;
    }

    private ZeroArgFunction vectorGetter(final LuaValue env, final VectorSupplier supplier) {
        return new ZeroArgFunction(){

            public LuaValue call() {
                return BlockLib.this.toLuaVector(env, supplier.get());
            }
        };
    }

    private LuaValue toLuaVector(LuaValue env, Vector3dc vector) {
        LuaValue vectorType = env.get("Vector3d");
        LuaValue ctor = vectorType.get("new");
        if (vectorType.istable() && ctor.isfunction()) {
            Varargs result = ctor.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{vectorType, LuaValue.valueOf((double)vector.x()), LuaValue.valueOf((double)vector.y()), LuaValue.valueOf((double)vector.z())}));
            return result.arg1();
        }
        LuaTable fallback = BlockLib.tableOf();
        fallback.set("x", (LuaValue)LuaValue.valueOf((double)vector.x()));
        fallback.set("y", (LuaValue)LuaValue.valueOf((double)vector.y()));
        fallback.set("z", (LuaValue)LuaValue.valueOf((double)vector.z()));
        return fallback;
    }

    @FunctionalInterface
    private static interface VectorSupplier {
        public Vector3dc get();
    }
}

