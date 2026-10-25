/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaUserdata
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.OneArgFunction
 *  org.luaj.vm2.lib.ThreeArgFunction
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib;

import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaUserdata;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class Vector3dValue
extends LuaUserdata {
    public double x;
    public double y;
    public double z;
    private static final LuaTable methods = new LuaTable();
    private static final LuaTable metatable = new LuaTable();

    public Vector3dValue(double x, double y, double z) {
        super(new Object(), (LuaValue)metatable);
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static Vector3dValue expectVector3d(LuaValue value, String message) {
        if (!value.isuserdata(Vector3dValue.class)) {
            throw new LuaError(message);
        }
        return (Vector3dValue)value;
    }

    static {
        metatable.set((LuaValue)LuaValue.INDEX, (LuaValue)methods);
        methods.set("set", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                Vector3dValue self = Vector3dValue.expectVector3d(args.arg1(), "self");
                if (args.narg() == 2) {
                    Vector3dValue other = Vector3dValue.expectVector3d(args.arg(2), "other");
                    self.x = other.x;
                    self.y = other.y;
                    self.z = other.z;
                } else if (args.narg() >= 4) {
                    self.x = args.arg(2).checkdouble();
                    self.y = args.arg(3).checkdouble();
                    self.z = args.arg(4).checkdouble();
                } else {
                    throw new LuaError("set expects Vector3d or three numbers");
                }
                return self;
            }
        });
        methods.set("add", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                Vector3dValue self = Vector3dValue.expectVector3d(args.arg1(), "self");
                Vector3dValue result = new Vector3dValue(self.x, self.y, self.z);
                if (args.narg() == 2) {
                    Vector3dValue other = Vector3dValue.expectVector3d(args.arg(2), "other");
                    result.x += other.x;
                    result.y += other.y;
                    result.z += other.z;
                } else if (args.narg() >= 4) {
                    result.x += args.arg(2).checkdouble();
                    result.y += args.arg(3).checkdouble();
                    result.z += args.arg(4).checkdouble();
                } else {
                    throw new LuaError("add expects Vector3d or three numbers");
                }
                return result;
            }
        });
        methods.set("sub", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                return new Vector3dValue(self.x - other.x, self.y - other.y, self.z - other.z);
            }
        });
        methods.set("mul", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue arg) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                if (arg.isuserdata(Vector3dValue.class)) {
                    Vector3dValue other = (Vector3dValue)arg;
                    return new Vector3dValue(self.x * other.x, self.y * other.y, self.z * other.z);
                }
                double scalar = arg.checkdouble();
                return new Vector3dValue(self.x * scalar, self.y * scalar, self.z * scalar);
            }
        });
        methods.set("div", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue arg) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                if (arg.isuserdata(Vector3dValue.class)) {
                    Vector3dValue other = (Vector3dValue)arg;
                    return new Vector3dValue(self.x / other.x, self.y / other.y, self.z / other.z);
                }
                double scalar = arg.checkdouble();
                return new Vector3dValue(self.x / scalar, self.y / scalar, self.z / scalar);
            }
        });
        methods.set("length", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                return LuaValue.valueOf((double)Math.sqrt(self.x * self.x + self.y * self.y + self.z * self.z));
            }
        });
        methods.set("lengthSquared", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                return LuaValue.valueOf((double)(self.x * self.x + self.y * self.y + self.z * self.z));
            }
        });
        methods.set("normalize", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                double len = Math.sqrt(self.x * self.x + self.y * self.y + self.z * self.z);
                if (len == 0.0) {
                    return new Vector3dValue(self.x, self.y, self.z);
                }
                return new Vector3dValue(self.x / len, self.y / len, self.z / len);
            }
        });
        methods.set("dot", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                return LuaValue.valueOf((double)(self.x * other.x + self.y * other.y + self.z * other.z));
            }
        });
        methods.set("cross", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                return new Vector3dValue(self.y * other.z - self.z * other.y, self.z * other.x - self.x * other.z, self.x * other.y - self.y * other.x);
            }
        });
        methods.set("distance", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                double dx = self.x - other.x;
                double dy = self.y - other.y;
                double dz = self.z - other.z;
                return LuaValue.valueOf((double)Math.sqrt(dx * dx + dy * dy + dz * dz));
            }
        });
        methods.set("angle", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                double dot = self.x * other.x + self.y * other.y + self.z * other.z;
                double len = Math.sqrt((self.x * self.x + self.y * self.y + self.z * self.z) * (other.x * other.x + other.y * other.y + other.z * other.z));
                if (len == 0.0) {
                    return LuaValue.valueOf((int)0);
                }
                return LuaValue.valueOf((double)Math.acos(dot / len));
            }
        });
        methods.set("negate", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                return new Vector3dValue(-self.x, -self.y, -self.z);
            }
        });
        methods.set("absolute", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                return new Vector3dValue(Math.abs(self.x), Math.abs(self.y), Math.abs(self.z));
            }
        });
        methods.set("lerp", (LuaValue)new ThreeArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal, LuaValue tVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                double t = tVal.checkdouble();
                return new Vector3dValue(self.x + (other.x - self.x) * t, self.y + (other.y - self.y) * t, self.z + (other.z - self.z) * t);
            }
        });
        methods.set("min", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                return new Vector3dValue(Math.min(self.x, other.x), Math.min(self.y, other.y), Math.min(self.z, other.z));
            }
        });
        methods.set("max", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                Vector3dValue self = Vector3dValue.expectVector3d(selfVal, "self");
                Vector3dValue other = Vector3dValue.expectVector3d(otherVal, "other");
                return new Vector3dValue(Math.max(self.x, other.x), Math.max(self.y, other.y), Math.max(self.z, other.z));
            }
        });
    }
}

