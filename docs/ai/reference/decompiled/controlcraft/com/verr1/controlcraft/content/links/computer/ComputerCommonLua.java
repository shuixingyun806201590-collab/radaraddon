/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaError
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.lua.libs.ComputerWatcherLib;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;

public class ComputerCommonLua {
    protected final Globals luaGlobals;

    public ComputerCommonLua(Globals luaGlobals) {
        this.luaGlobals = luaGlobals;
    }

    protected void runWithProtection(Runnable luaTask, int maxInstructions, int maxTimeMillis, int maxAllocatedBytes) {
        ComputerWatcherLib watcher = (ComputerWatcherLib)this.luaGlobals.debuglib;
        if (watcher != null) {
            watcher.setLimits(maxInstructions, maxTimeMillis, maxAllocatedBytes);
            watcher.resetForNewExecution();
        }
        try {
            luaTask.run();
        }
        catch (LuaError e) {
            this.onError(e);
        }
    }

    protected void onError(LuaError e) {
    }
}

