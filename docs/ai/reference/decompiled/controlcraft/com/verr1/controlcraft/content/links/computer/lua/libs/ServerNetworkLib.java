/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.lib.OneArgFunction
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.jse.CoerceJavaToLua
 *  org.luaj.vm2.lib.jse.CoerceLuaToJava
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import org.luaj.vm2.lib.jse.CoerceLuaToJava;

public class ServerNetworkLib
extends TwoArgFunction {
    private final ComputerNetworkHandler syncManager;

    public ServerNetworkLib(ComputerNetworkHandler syncManager) {
        this.syncManager = syncManager;
    }

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = ServerNetworkLib.tableOf();
        library.set("isDirty", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                return LuaValue.valueOf((boolean)ServerNetworkLib.this.syncManager.isDirty(slot.checkjstring()));
            }
        });
        library.set("peek", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                Object val = ServerNetworkLib.this.syncManager.peek(slot.checkjstring());
                return val == null ? NIL : CoerceJavaToLua.coerce((Object)val);
            }
        });
        library.set("retrieve", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                Object val = ServerNetworkLib.this.syncManager.retrieve(slot.checkjstring());
                return val == null ? NIL : CoerceJavaToLua.coerce((Object)val);
            }
        });
        library.set("set", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue slot, LuaValue value) {
                String slotName = slot.checkjstring();
                Object javaValue = CoerceLuaToJava.coerce((LuaValue)value, Object.class);
                ServerNetworkLib.this.syncManager.set(slotName, javaValue);
                return NIL;
            }
        });
        env.set("Network", (LuaValue)library);
        return library;
    }
}

