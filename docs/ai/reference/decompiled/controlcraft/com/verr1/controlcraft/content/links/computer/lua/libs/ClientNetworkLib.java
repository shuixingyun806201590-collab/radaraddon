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
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerClientNetworkPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import org.luaj.vm2.lib.jse.CoerceLuaToJava;

public class ClientNetworkLib
extends TwoArgFunction {
    private final IComputerClientContext context;
    private final ComputerNetworkHandler syncManager;

    public ClientNetworkLib(IComputerClientContext context) {
        this.context = context;
        this.syncManager = context.getNetworkHandler();
    }

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = ClientNetworkLib.tableOf();
        library.set("isDirty", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                return LuaValue.valueOf((boolean)ClientNetworkLib.this.syncManager.isDirty(slot.checkjstring()));
            }
        });
        library.set("peek", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                Object val = ClientNetworkLib.this.syncManager.peek(slot.checkjstring());
                return val == null ? NIL : CoerceJavaToLua.coerce((Object)val);
            }
        });
        library.set("retrieve", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue slot) {
                Object val = ClientNetworkLib.this.syncManager.retrieve(slot.checkjstring());
                return val == null ? NIL : CoerceJavaToLua.coerce((Object)val);
            }
        });
        library.set("send", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue slot, LuaValue value) {
                String slotName = slot.checkjstring();
                Object javaValue = CoerceLuaToJava.coerce((LuaValue)value, Object.class);
                ControlCraftPackets.getChannel().sendToServer((Object)new ComputerClientNetworkPacket(ClientNetworkLib.this.context.m_58899_(), slotName, javaValue));
                return TRUE;
            }
        });
        env.set("Network", (LuaValue)library);
        return library;
    }
}

