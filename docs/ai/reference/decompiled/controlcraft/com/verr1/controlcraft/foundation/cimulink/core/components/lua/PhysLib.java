/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Quaterniondc
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.ZeroArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class PhysLib
extends TwoArgFunction {
    private final IPhysAccess source;

    public PhysLib(@NotNull IPhysAccess source) {
        this.source = source;
    }

    public LuaValue call(LuaValue modname, final LuaValue env) {
        LuaTable phys = new LuaTable();
        phys.set("position", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaVec(PhysLib.this.source.position(), env);
            }
        });
        phys.set("positionCenterModel", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaVec(PhysLib.this.source.positionCenterModel(), env);
            }
        });
        phys.set("positionCenter", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaVec(PhysLib.this.source.positionCenter(), env);
            }
        });
        phys.set("velocity", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaVec(PhysLib.this.source.velocity(), env);
            }
        });
        phys.set("angularVelocity", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaVec(PhysLib.this.source.angularVelocity(), env);
            }
        });
        phys.set("quaternionToWorld", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return PhysLib.toLuaQuat(PhysLib.this.source.quaternionToWorld(), env);
            }
        });
        phys.set("mass", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)PhysLib.this.source.mass());
            }
        });
        phys.set("inertia", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)PhysLib.this.source.inertia());
            }
        });
        env.set("Phys", (LuaValue)phys);
        return phys;
    }

    private static LuaValue toLuaVec(Vector3dc v, LuaValue env) {
        if (v == null) {
            return LuaValue.NIL;
        }
        LuaValue vec = env.get("Vector3d");
        if (!vec.isnil()) {
            LuaValue ctorMethod = vec.get("new");
            if (ctorMethod.isfunction()) {
                return ctorMethod.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{vec, LuaValue.valueOf((double)v.x()), LuaValue.valueOf((double)v.y()), LuaValue.valueOf((double)v.z())})).arg1();
            }
            if (vec.isfunction()) {
                return vec.call((LuaValue)LuaValue.valueOf((double)v.x()), (LuaValue)LuaValue.valueOf((double)v.y()), (LuaValue)LuaValue.valueOf((double)v.z()));
            }
        }
        LuaTable t = new LuaTable();
        t.set("x", (LuaValue)LuaValue.valueOf((double)v.x()));
        t.set("y", (LuaValue)LuaValue.valueOf((double)v.y()));
        t.set("z", (LuaValue)LuaValue.valueOf((double)v.z()));
        return t;
    }

    private static LuaValue toLuaQuat(Quaterniondc q, LuaValue env) {
        if (q == null) {
            return LuaValue.NIL;
        }
        LuaValue quat = env.get("Quaterniond");
        if (!quat.isnil()) {
            LuaValue ctorMethod = quat.get("new");
            if (ctorMethod.isfunction()) {
                return ctorMethod.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{quat, LuaValue.valueOf((double)q.x()), LuaValue.valueOf((double)q.y()), LuaValue.valueOf((double)q.z()), LuaValue.valueOf((double)q.w())})).arg1();
            }
            if (quat.isfunction()) {
                return quat.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{quat, LuaValue.valueOf((double)q.x()), LuaValue.valueOf((double)q.y()), LuaValue.valueOf((double)q.z()), LuaValue.valueOf((double)q.w())})).arg1();
            }
        }
        LuaTable t = new LuaTable();
        t.set("x", (LuaValue)LuaValue.valueOf((double)q.x()));
        t.set("y", (LuaValue)LuaValue.valueOf((double)q.y()));
        t.set("z", (LuaValue)LuaValue.valueOf((double)q.z()));
        t.set("w", (LuaValue)LuaValue.valueOf((double)q.w()));
        return t;
    }
}

