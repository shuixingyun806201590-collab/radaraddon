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

import com.verr1.controlcraft.foundation.cimulink.core.components.lua.lib.Vector3dValue;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaUserdata;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

class QuaterniondValue
extends LuaUserdata {
    public double x;
    public double y;
    public double z;
    public double w;
    private static final LuaTable methods = new LuaTable();
    private static final LuaTable metatable = new LuaTable();

    public QuaterniondValue(double x, double y, double z, double w) {
        super(new Object(), (LuaValue)metatable);
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    public static QuaterniondValue expectQuaterniond(LuaValue value, String message) {
        if (!value.isuserdata(QuaterniondValue.class)) {
            throw new LuaError(message);
        }
        return (QuaterniondValue)value;
    }

    static {
        metatable.set((LuaValue)LuaValue.INDEX, (LuaValue)methods);
        methods.set("set", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(args.arg1(), "self");
                if (args.narg() == 2) {
                    QuaterniondValue other = QuaterniondValue.expectQuaterniond(args.arg(2), "other");
                    self.x = other.x;
                    self.y = other.y;
                    self.z = other.z;
                    self.w = other.w;
                } else if (args.narg() >= 5) {
                    self.x = args.arg(2).checkdouble();
                    self.y = args.arg(3).checkdouble();
                    self.z = args.arg(4).checkdouble();
                    self.w = args.arg(5).checkdouble();
                } else {
                    throw new LuaError("set expects Quaterniond or four numbers");
                }
                return self;
            }
        });
        methods.set("setFromAxisAngle", (LuaValue)new ThreeArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue axisVal, LuaValue angleVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                Vector3dValue axis = Vector3dValue.expectVector3d(axisVal, "axis");
                double angle = angleVal.checkdouble();
                double halfAngle = angle / 2.0;
                double sin = Math.sin(halfAngle);
                double cos = Math.cos(halfAngle);
                self.x = axis.x * sin;
                self.y = axis.y * sin;
                self.z = axis.z * sin;
                self.w = cos;
                double len = Math.sqrt(self.x * self.x + self.y * self.y + self.z * self.z + self.w * self.w);
                if (len != 0.0) {
                    self.x /= len;
                    self.y /= len;
                    self.z /= len;
                    self.w /= len;
                }
                return self;
            }
        });
        methods.set("add", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                QuaterniondValue other = QuaterniondValue.expectQuaterniond(otherVal, "other");
                return new QuaterniondValue(self.x + other.x, self.y + other.y, self.z + other.z, self.w + other.w);
            }
        });
        methods.set("mul", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue arg) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                if (arg.isuserdata(QuaterniondValue.class)) {
                    QuaterniondValue other = (QuaterniondValue)arg;
                    return new QuaterniondValue(self.w * other.x + self.x * other.w + self.y * other.z - self.z * other.y, self.w * other.y + self.y * other.w + self.z * other.x - self.x * other.z, self.w * other.z + self.z * other.w + self.x * other.y - self.y * other.x, self.w * other.w - self.x * other.x - self.y * other.y - self.z * other.z);
                }
                double scalar = arg.checkdouble();
                return new QuaterniondValue(self.x * scalar, self.y * scalar, self.z * scalar, self.w * scalar);
            }
        });
        methods.set("length", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                return LuaValue.valueOf((double)Math.sqrt(self.x * self.x + self.y * self.y + self.z * self.z + self.w * self.w));
            }
        });
        methods.set("normalize", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                double len = Math.sqrt(self.x * self.x + self.y * self.y + self.z * self.z + self.w * self.w);
                if (len == 0.0) {
                    return new QuaterniondValue(self.x, self.y, self.z, self.w);
                }
                return new QuaterniondValue(self.x / len, self.y / len, self.z / len, self.w / len);
            }
        });
        methods.set("conjugate", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                return new QuaterniondValue(-self.x, -self.y, -self.z, self.w);
            }
        });
        methods.set("inverse", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue selfVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                double lenSq = self.x * self.x + self.y * self.y + self.z * self.z + self.w * self.w;
                if (lenSq == 0.0) {
                    throw new LuaError("Cannot invert zero quaternion");
                }
                double invLenSq = 1.0 / lenSq;
                return new QuaterniondValue(-self.x * invLenSq, -self.y * invLenSq, -self.z * invLenSq, self.w * invLenSq);
            }
        });
        methods.set("transform", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue vecVal) {
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                Vector3dValue vec = Vector3dValue.expectVector3d(vecVal, "vec");
                QuaterniondValue v = new QuaterniondValue(vec.x, vec.y, vec.z, 0.0);
                QuaterniondValue conj = new QuaterniondValue(-self.x, -self.y, -self.z, self.w);
                QuaterniondValue res = this.quaternionMul(self, this.quaternionMul(v, conj));
                return new Vector3dValue(res.x, res.y, res.z);
            }

            private QuaterniondValue quaternionMul(QuaterniondValue a, QuaterniondValue b) {
                return new QuaterniondValue(a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y, a.w * b.y + a.y * b.w + a.z * b.x - a.x * b.z, a.w * b.z + a.z * b.w + a.x * b.y - a.y * b.x, a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z);
            }
        });
        methods.set("slerp", (LuaValue)new ThreeArgFunction(){

            public LuaValue call(LuaValue selfVal, LuaValue otherVal, LuaValue tVal) {
                QuaterniondValue o;
                boolean negate;
                QuaterniondValue self = QuaterniondValue.expectQuaterniond(selfVal, "self");
                QuaterniondValue other = QuaterniondValue.expectQuaterniond(otherVal, "other");
                double t = tVal.checkdouble();
                double dot = self.x * other.x + self.y * other.y + self.z * other.z + self.w * other.w;
                boolean bl = negate = dot < 0.0;
                if (negate) {
                    dot = -dot;
                }
                QuaterniondValue quaterniondValue = o = negate ? new QuaterniondValue(-other.x, -other.y, -other.z, -other.w) : other;
                if (dot > 0.9995) {
                    QuaterniondValue result = new QuaterniondValue(self.x + t * (o.x - self.x), self.y + t * (o.y - self.y), self.z + t * (o.z - self.z), self.w + t * (o.w - self.w));
                    double len = Math.sqrt(result.x * result.x + result.y * result.y + result.z * result.z + result.w * result.w);
                    if (len != 0.0) {
                        result.x /= len;
                        result.y /= len;
                        result.z /= len;
                        result.w /= len;
                    }
                    return result;
                }
                double theta = Math.acos(dot);
                double sinTheta = Math.sin(theta);
                double scale0 = Math.sin((1.0 - t) * theta) / sinTheta;
                double scale1 = Math.sin(t * theta) / sinTheta;
                return new QuaterniondValue(self.x * scale0 + o.x * scale1, self.y * scale0 + o.y * scale1, self.z * scale0 + o.z * scale1, self.w * scale0 + o.w * scale1);
            }
        });
    }
}

