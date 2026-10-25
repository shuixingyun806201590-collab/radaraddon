/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.Nullable
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LoadState
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.compiler.LuaC
 *  org.luaj.vm2.lib.BaseLib
 *  org.luaj.vm2.lib.Bit32Lib
 *  org.luaj.vm2.lib.CoroutineLib
 *  org.luaj.vm2.lib.PackageLib
 *  org.luaj.vm2.lib.StringLib
 *  org.luaj.vm2.lib.TableLib
 *  org.luaj.vm2.lib.jse.JseMathLib
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.ComputerCommonLua;
import com.verr1.controlcraft.content.links.computer.lua.IComputerServerContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.content.links.computer.lua.libs.BlockLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.ComputerWatcherLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.LuaToComputerLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.ServerNetworkLib;
import com.verr1.controlcraft.content.links.computer.lua.libs.TextUtilLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.BusLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.PhysLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.UtilLib;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UndefineMethodException;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.CoroutineLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.jse.JseMathLib;

public class ComputerServerLua
extends ComputerCommonLua {
    public static int MAX_ALLOCATED_BYTES = 131072;
    public static int MAX_INSTRUCTIONS = 10000;
    public static int MAX_TIME_MILLIS = 2;
    private final IComputerServerContext context;
    @Nullable
    protected final LuaValue loopFunction;
    @Nullable
    protected final LuaValue playerEventHandler;

    private ComputerServerLua(IComputerServerContext context, Globals luaGlobals, @Nullable LuaValue loopFunction, @Nullable LuaValue playerEventFunc) {
        super(luaGlobals);
        this.context = context;
        this.loopFunction = loopFunction;
        this.playerEventHandler = playerEventFunc;
    }

    public static ComputerServerLua fromCode(IComputerServerContext context, String code) throws UndefineMethodException, LuaError, LuaOvertimeException {
        Globals luaGlobal = ComputerServerLua.createStandardGlobals();
        luaGlobal.load((LuaValue)new PhysLib(context.getPhysAccess()));
        luaGlobal.load((LuaValue)new UtilLib(context.getWorldAccess()));
        luaGlobal.load((LuaValue)new BlockLib(context));
        luaGlobal.load((LuaValue)new BusLib(context.getCimulinkBus()));
        luaGlobal.load((LuaValue)new LuaToComputerLib(context.getWorldAccess()));
        luaGlobal.load((LuaValue)new ServerNetworkLib(context.getNetworkHandler()));
        luaGlobal.load((LuaValue)new TextUtilLib());
        CimulinkLua.loadLuaML(luaGlobal);
        LuaValue loopFunc = LuaUtils.safeLoadValue(code, "onServerTick", luaGlobal).filter(LuaValue::isfunction).orElse(null);
        LuaValue playerEventFunc = LuaUtils.safeLoadValue(code, "onPlayerEvent", luaGlobal).filter(LuaValue::isfunction).orElse(null);
        return new ComputerServerLua(context, luaGlobal, loopFunc, playerEventFunc);
    }

    @Override
    protected void onError(LuaError e) {
        this.context.onError(e);
    }

    public void onPlayerTouch(int x, int y) {
        if (this.playerEventHandler == null) {
            return;
        }
        LuaTable event = LuaUtils.makeTable(Map.of("type", "touch", "x", x, "y", y));
        this.runWithProtection(() -> this.playerEventHandler.call((LuaValue)event), MAX_INSTRUCTIONS, MAX_TIME_MILLIS, MAX_ALLOCATED_BYTES);
    }

    public void onPlayerWatch(int x, int y) {
        if (this.playerEventHandler == null) {
            return;
        }
        LuaTable event = LuaUtils.makeTable(Map.of("type", "watch", "x", x, "y", y));
        this.runWithProtection(() -> this.playerEventHandler.call((LuaValue)event), MAX_INSTRUCTIONS, MAX_TIME_MILLIS, MAX_ALLOCATED_BYTES);
    }

    public void onServerTick() {
        if (this.loopFunction == null) {
            return;
        }
        this.runWithProtection(() -> ((LuaValue)this.loopFunction).call(), MAX_INSTRUCTIONS, MAX_TIME_MILLIS, MAX_ALLOCATED_BYTES);
    }

    public static Globals createStandardGlobals() {
        Globals g = ComputerServerLua.createJseStandardGlobals();
        CimulinkLua.loadLuaML(g);
        g.load((LuaValue)new ComputerWatcherLib());
        return g;
    }

    public static Globals createJseStandardGlobals() {
        Globals var0 = new Globals();
        var0.load((LuaValue)new BaseLib());
        var0.set("dofile", LuaValue.NIL);
        var0.set("loadfile", LuaValue.NIL);
        var0.set("load", LuaValue.NIL);
        var0.load((LuaValue)new PackageLib());
        var0.load((LuaValue)new Bit32Lib());
        var0.load((LuaValue)new TableLib());
        var0.load((LuaValue)new StringLib());
        var0.load((LuaValue)new CoroutineLib());
        var0.load((LuaValue)new JseMathLib());
        LoadState.install((Globals)var0);
        LuaC.install((Globals)var0);
        return var0;
    }
}

