/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.Nullable
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaValue
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.ComputerCommonLua;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.content.links.computer.lua.libs.BlockLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.ClientNetworkLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.ClientPlayerLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.ClientShipLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.RenderLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.TextUtilLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.PhysLib;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UndefineMethodException;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;

public class ComputerClientLua
extends ComputerCommonLua {
    private final IComputerClientContext context;
    @Nullable
    protected final LuaValue loopFunction;

    private ComputerClientLua(IComputerClientContext context, Globals luaGlobals, @Nullable LuaValue loopFunction) {
        super(luaGlobals);
        this.context = context;
        this.loopFunction = loopFunction;
    }

    public static ComputerClientLua fromCode(IComputerClientContext context, String code) throws UndefineMethodException, LuaError, LuaOvertimeException {
        Globals luaGlobal = CimulinkLua.createJseStandardGlobals();
        luaGlobal.load((LuaValue)new PhysLib(context.getPhysAccess()));
        luaGlobal.load((LuaValue)new RenderLib(context.getScreen()));
        luaGlobal.load((LuaValue)new BlockLib(context));
        luaGlobal.load((LuaValue)new ClientPlayerLib(context));
        luaGlobal.load((LuaValue)new ClientShipLib());
        luaGlobal.load((LuaValue)new ClientNetworkLib(context));
        luaGlobal.load((LuaValue)new TextUtilLib());
        CimulinkLua.loadLuaML(luaGlobal);
        LuaValue loopFunc = LuaUtils.safeLoadValue(code, "onClientTick", luaGlobal).filter(LuaValue::isfunction).orElse(null);
        return new ComputerClientLua(context, luaGlobal, loopFunc);
    }

    public void onClientTick() {
        if (this.loopFunction == null) {
            return;
        }
        this.runWithProtection(() -> ((LuaValue)this.loopFunction).call(), 450000, 80, 0x100000);
    }
}

