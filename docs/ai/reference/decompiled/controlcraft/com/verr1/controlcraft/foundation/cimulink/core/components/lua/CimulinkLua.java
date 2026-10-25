/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LoadState
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.compiler.LuaC
 *  org.luaj.vm2.lib.BaseLib
 *  org.luaj.vm2.lib.Bit32Lib
 *  org.luaj.vm2.lib.CoroutineLib
 *  org.luaj.vm2.lib.DebugLib
 *  org.luaj.vm2.lib.PackageLib
 *  org.luaj.vm2.lib.StringLib
 *  org.luaj.vm2.lib.TableLib
 *  org.luaj.vm2.lib.jse.JseIoLib
 *  org.luaj.vm2.lib.jse.JseMathLib
 *  org.luaj.vm2.lib.jse.JseOsLib
 *  org.luaj.vm2.lib.jse.LuajavaLib
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.LuaScriptLoader;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.WatcherLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitConstructor;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.CoroutineLib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.jse.JseIoLib;
import org.luaj.vm2.lib.jse.JseMathLib;
import org.luaj.vm2.lib.jse.JseOsLib;
import org.luaj.vm2.lib.jse.LuajavaLib;

public class CimulinkLua {
    public static boolean GOD_LUA_MODE = false;
    public static final Luacuit EMPTY_LUACUIT = new LuacuitConstructor(LuacuitScript.EMPTY).build();

    public static Globals createStandardGlobals() {
        Globals g = CimulinkLua.createJseStandardGlobals();
        CimulinkLua.loadLuaML(g);
        g.load((LuaValue)new WatcherLib());
        return g;
    }

    public static Globals createJseStandardGlobals() {
        Globals var0 = new Globals();
        var0.load((LuaValue)new BaseLib());
        if (GOD_LUA_MODE) {
            CimulinkLua.loadGodLuaLibs(var0);
        } else {
            var0.set("dofile", LuaValue.NIL);
            var0.set("loadfile", LuaValue.NIL);
            var0.set("load", LuaValue.NIL);
        }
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

    public static void loadGodLuaLibs(Globals var0) {
        var0.load((LuaValue)new JseIoLib());
        var0.load((LuaValue)new JseOsLib());
        var0.load((LuaValue)new LuajavaLib());
    }

    public static void loadLuaML(Globals globals) {
        String luaMl = LuaScriptLoader.getScript("luaml.lua");
        if (luaMl == null || luaMl.isBlank()) {
            ControlCraft.LOGGER.warn("luaml.lua is unavailable, Vector3d/Quaterniond will not be registered.");
            return;
        }
        LuaValue module = globals.load(luaMl, "luaml.lua").call();
        if (module.istable()) {
            globals.set("Vector3d", module.get("Vector3d"));
            globals.set("Quaterniond", module.get("Quaterniond"));
        }
    }

    public static boolean interrupt(Globals globals) {
        DebugLib debugLib = globals.debuglib;
        if (debugLib instanceof WatcherLib) {
            WatcherLib watcher = (WatcherLib)debugLib;
            watcher.interrupt();
            return true;
        }
        return false;
    }
}

