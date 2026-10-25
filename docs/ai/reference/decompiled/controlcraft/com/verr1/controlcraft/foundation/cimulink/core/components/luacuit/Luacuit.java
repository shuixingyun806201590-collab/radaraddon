/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.lib.DebugLib
 *  org.luaj.vm2.lib.TwoArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.luacuit;

import com.verr1.controlcraft.content.links.computer.lua.libs.LuaToComputerLib;
import com.verr1.controlcraft.foundation.cimulink.core.api.IBusAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.BusLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.PhysLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.UtilLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.WatcherLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitConstructor;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UnpresentPortException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.TwoArgFunction;

public class Luacuit
extends NamedComponent {
    public static final ExecutorService LUA_THREAD = Executors.newSingleThreadExecutor();
    protected final Globals luaGlobals;
    protected final LuaValue loopFunction;
    protected IPhysAccess physAccess = IPhysAccess.EMPTY;
    protected IWorldAccess worldAccess = IWorldAccess.EMPTY;
    protected IBusAccess busAccess = IBusAccess.EMPTY;
    protected final LuacuitScript script;
    protected boolean forbidden = false;
    private boolean initialized = false;

    Luacuit(List<String> inputs, List<String> outputs, Globals luaGlobals, LuaValue loopFunction, LuacuitScript script) {
        super(inputs, outputs);
        this.luaGlobals = luaGlobals;
        this.loopFunction = loopFunction;
        this.script = script;
        luaGlobals.set("getInput", (LuaValue)this.createBuiltInInput());
        luaGlobals.set("setOutput", (LuaValue)this.createBuiltInOutput());
        this.setPhysAccess(IPhysAccess.EMPTY);
        this.setUtilAccess(IWorldAccess.EMPTY);
        this.setBusAccess(IBusAccess.EMPTY);
    }

    protected void outputToJava(String name, double value) throws LuaError {
        try {
            this.updateOutput(this.out(name), value);
        }
        catch (IllegalArgumentException e) {
            throw new UnpresentPortException(e.getMessage());
        }
    }

    public void setPhysAccess(@NotNull IPhysAccess physAccess) {
        this.physAccess = physAccess;
        LUA_THREAD.submit(() -> this.luaGlobals.load((LuaValue)new PhysLib(this.physAccess)));
    }

    public void setUtilAccess(@NotNull IWorldAccess utilAccess) {
        this.worldAccess = utilAccess;
        LUA_THREAD.submit(() -> {
            this.luaGlobals.load((LuaValue)new UtilLib(this.worldAccess));
            this.luaGlobals.load((LuaValue)new LuaToComputerLib(this.worldAccess));
        });
    }

    public void setBusAccess(@NotNull IBusAccess busAccess) {
        this.busAccess = busAccess;
        LUA_THREAD.submit(() -> this.luaGlobals.load((LuaValue)new BusLib(this.busAccess)));
    }

    public void setForbidden(boolean forbidden) {
        this.forbidden = forbidden;
    }

    public boolean initialized() {
        return this.initialized;
    }

    protected double inputFromJava(String name) throws LuaError {
        try {
            return this.retrieveInput(name);
        }
        catch (IllegalArgumentException e) {
            throw new UnpresentPortException(e.getMessage());
        }
    }

    public LuacuitScript script() {
        return this.script;
    }

    public CompoundTag serialize() {
        return this.script.serialize();
    }

    public static Luacuit deserialize(CompoundTag tag) {
        LuacuitScript script = LuacuitScript.deserialize(tag);
        return new LuacuitConstructor(script).build();
    }

    public void forbid() {
        this.forbidden = true;
    }

    protected TwoArgFunction createBuiltInInput() {
        return new TwoArgFunction(){

            public LuaValue call(LuaValue luaValue, LuaValue luaValue1) {
                if (luaValue1.isnil()) {
                    String name = luaValue.checkjstring();
                    return LuaValue.valueOf((double)Luacuit.this.inputFromJava(name));
                }
                throw new UnpresentPortException("getInput expects one string argument");
            }
        };
    }

    protected TwoArgFunction createBuiltInOutput() {
        return new TwoArgFunction(){

            public LuaValue call(LuaValue luaValue, LuaValue luaValue1) {
                String name = luaValue.checkjstring();
                double value = luaValue1.checkdouble();
                Luacuit.this.outputToJava(name, value);
                return LuaValue.NIL;
            }
        };
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
    }

    @Override
    public void onInputChange(Integer ... inputIndexes) {
    }

    protected void doTask(int tolerantMillis) throws LuaError, LuaOvertimeException {
        Future<Void> future = LUA_THREAD.submit(() -> {
            DebugLib debuglib = this.luaGlobals.debuglib;
            if (debuglib instanceof WatcherLib) {
                WatcherLib watcher = (WatcherLib)debuglib;
                watcher.startMonitor();
            }
            this.loopFunction.call();
            return null;
        });
        try {
            future.get(tolerantMillis, TimeUnit.MILLISECONDS);
        }
        catch (TimeoutException e) {
            future.cancel(true);
            boolean interrupted = CimulinkLua.interrupt(this.luaGlobals);
            if (!interrupted) {
                throw new RuntimeException("Cannot Interrupt A Running Lua Global Because It Is Not Interruptible");
            }
            this.forbid();
            throw new LuaOvertimeException("Too Long Without Yielding");
        }
        catch (ExecutionException e) {
            Throwable throwable = e.getCause();
            if (throwable instanceof LuaError) {
                LuaError le = (LuaError)throwable;
                this.forbid();
                throw le;
            }
            throw new RuntimeException(e);
        }
        catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void onPositiveEdge() throws LuaError, LuaOvertimeException {
        this.initialized = true;
        if (this.forbidden) {
            return;
        }
        this.doTask(3000);
    }

    public static void close() {
        LUA_THREAD.shutdown();
    }
}

