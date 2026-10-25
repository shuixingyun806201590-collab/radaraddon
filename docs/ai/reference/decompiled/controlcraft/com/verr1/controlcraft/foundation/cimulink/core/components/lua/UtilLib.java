/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.OneArgFunction
 *  org.luaj.vm2.lib.ThreeArgFunction
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 *  org.luaj.vm2.lib.ZeroArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.utils.AsyncDebugFileLogger;
import com.verr1.controlcraft.utils.GlobalTickClock;
import org.jetbrains.annotations.NotNull;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class UtilLib
extends TwoArgFunction {
    private final IWorldAccess access;

    public UtilLib(@NotNull IWorldAccess access) {
        this.access = access;
    }

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable util = new LuaTable();
        util.set("yell", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue arg0, LuaValue arg1) {
                UtilLib.this.access.yell((float)arg0.checkdouble(), arg1.checkjstring());
                return LuaValue.NIL;
            }
        });
        util.set("log", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue arg) {
                UtilLib.this.access.log(arg.checkjstring());
                return LuaValue.NIL;
            }
        });
        util.set("debugLog", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                String fileName = args.narg() >= 2 ? args.checkjstring(1) : UtilLib.this.access.defaultDebugLogFile();
                String message = args.narg() >= 2 ? args.checkjstring(2) : args.checkjstring(1);
                return LuaValue.valueOf((boolean)UtilLib.this.access.debugLog(fileName, message));
            }
        });
        util.set("resetDebugLog", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                String fileName = args.narg() >= 1 ? args.checkjstring(1) : UtilLib.this.access.defaultDebugLogFile();
                return LuaValue.valueOf((boolean)UtilLib.this.access.resetDebugLog(fileName));
            }
        });
        util.set("getDebugLogPath", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                String fileName = args.narg() >= 1 ? args.checkjstring(1) : UtilLib.this.access.defaultDebugLogFile();
                return LuaValue.valueOf((String)AsyncDebugFileLogger.resolvePath(fileName).toString());
            }
        });
        util.set("beep", (LuaValue)new ThreeArgFunction(){

            public LuaValue call(LuaValue arg1, LuaValue arg2, LuaValue arg3) {
                UtilLib.this.access.beep((float)arg1.checkdouble(), (float)arg2.checkdouble(), (float)arg3.checkdouble());
                return LuaValue.NIL;
            }
        });
        util.set("gameClock", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)GlobalTickClock.gameClock());
            }
        });
        util.set("physClock", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)GlobalTickClock.physClock());
            }
        });
        util.set("dbf", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                double[] value = UtilLib.this.access.debug_lastTickFlapControls();
                LuaTable table = new LuaTable();
                table.set("fx", (LuaValue)LuaValue.valueOf((double)value[0]));
                table.set("fy", (LuaValue)LuaValue.valueOf((double)value[1]));
                table.set("fz", (LuaValue)LuaValue.valueOf((double)value[2]));
                table.set("tx", (LuaValue)LuaValue.valueOf((double)value[3]));
                table.set("ty", (LuaValue)LuaValue.valueOf((double)value[4]));
                table.set("tz", (LuaValue)LuaValue.valueOf((double)value[5]));
                return table;
            }
        });
        env.set("World", (LuaValue)util);
        return util;
    }
}

