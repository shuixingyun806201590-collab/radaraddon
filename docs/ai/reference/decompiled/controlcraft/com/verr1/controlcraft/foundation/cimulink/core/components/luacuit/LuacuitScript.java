/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.lib.OneArgFunction
 *  org.luaj.vm2.lib.TwoArgFunction
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.luacuit;

import com.verr1.controlcraft.content.links.computer.lua.libs.LuaToComputerLib;
import com.verr1.controlcraft.foundation.cimulink.core.api.IBusAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.BusLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.PhysLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.UtilLib;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.nbt.CompoundTag;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;

public record LuacuitScript(String code, List<String> definedInputs, List<Double> defaultInputs, List<String> definedOutputs) {
    public static final Serializer<List<Double>> DOUBLE_LIST_SER = SerializeUtils.ofList(SerializeUtils.DOUBLE);
    public static final Serializer<List<String>> STRING_LIST_SER = SerializeUtils.ofList(SerializeUtils.STRING);
    public static final String EMPTY_CODE = "\nfunction define()\n\nend\n\nfunction loop()\n\nend\n\n";
    public static final LuacuitScript EMPTY = new LuacuitScript("\nfunction define()\n\nend\n\nfunction loop()\n\nend\n\n", List.of(), List.of(), List.of());

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withString("code", this.code).withCompound("inputs", STRING_LIST_SER.serialize(this.definedInputs)).withCompound("default", DOUBLE_LIST_SER.serialize(this.defaultInputs)).withCompound("outputs", STRING_LIST_SER.serialize(this.definedOutputs)).build();
    }

    public static LuacuitScript deserialize(CompoundTag tag) {
        return new LuacuitScript(tag.m_128461_("code"), STRING_LIST_SER.deserialize(tag.m_128469_("inputs")), DOUBLE_LIST_SER.deserialize(tag.m_128469_("default")), STRING_LIST_SER.deserialize(tag.m_128469_("outputs")));
    }

    public static LuacuitScript fromCode(String code) throws LuaOvertimeException, LuaError {
        Globals defineGlobal = CimulinkLua.createStandardGlobals();
        defineGlobal.load((LuaValue)new PhysLib(IPhysAccess.EMPTY));
        defineGlobal.load((LuaValue)new UtilLib(IWorldAccess.EMPTY));
        defineGlobal.load((LuaValue)new BusLib(IBusAccess.EMPTY));
        defineGlobal.load((LuaValue)new LuaToComputerLib(IWorldAccess.EMPTY));
        final ArrayList<String> definedInputs = new ArrayList<String>();
        final ArrayList<Double> defaultInputs = new ArrayList<Double>();
        final ArrayList<String> collectedOutputs = new ArrayList<String>();
        defineGlobal.set("defineInput", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue arg, LuaValue arg1) {
                String name = arg.checkjstring();
                double defaultVal = arg1 == LuaValue.NIL ? 0.0 : arg1.checkdouble();
                definedInputs.add(name);
                defaultInputs.add(defaultVal);
                return LuaValue.NIL;
            }
        });
        defineGlobal.set("defineOutput", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue arg) {
                collectedOutputs.add(arg.checkjstring());
                return LuaValue.NIL;
            }
        });
        CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
            LuaValue chunk = defineGlobal.load(code);
            chunk.call();
            LuaValue defineFunc = defineGlobal.get("define");
            if (defineFunc == LuaValue.NIL) {
                return;
            }
            defineFunc.call();
        });
        try {
            future.get(30L, TimeUnit.MILLISECONDS);
        }
        catch (ExecutionException e) {
            Throwable throwable = e.getCause();
            if (throwable instanceof LuaError) {
                LuaError luaError = (LuaError)throwable;
                throw luaError;
            }
            throw new RuntimeException(e);
        }
        catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        catch (TimeoutException e) {
            throw new LuaOvertimeException("Lua script compilation timed out.");
        }
        LuacuitScript temporary = new LuacuitScript(code, definedInputs, defaultInputs, collectedOutputs);
        return temporary;
    }

    public double getDefault(String input) {
        int idx = this.definedInputs.indexOf(input);
        if (this.definedInputs.size() != this.defaultInputs.size() || idx < 0 || idx > this.defaultInputs.size()) {
            return 0.0;
        }
        return this.defaultInputs.get(idx);
    }
}

