/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.LuaValue
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.luacuit;

import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UndefineMethodException;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;

public class LuacuitConstructor {
    private final LuacuitScript script;

    public LuacuitConstructor(LuacuitScript script) {
        this.script = script;
    }

    public LuacuitConstructor(String code) throws LuaOvertimeException, LuaError {
        this.script = LuacuitScript.fromCode(code);
    }

    public Luacuit build() throws UndefineMethodException, LuaError, LuaOvertimeException {
        Globals luaGlobal = CimulinkLua.createStandardGlobals();
        LuaValue loopFunc = LuaUtils.loadFunctionBlock(this.script.code(), "loop", luaGlobal);
        return new Luacuit(this.script.definedInputs(), this.script.definedOutputs(), luaGlobal, loopFunc, this.script);
    }
}

