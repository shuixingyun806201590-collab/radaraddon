/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.Nullable
 *  org.luaj.vm2.LuaError
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.packaged;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.api.IBusAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitConstructor;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UndefineMethodException;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.WrappedLinkPort;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.util.List;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.LuaError;

public class LuacuitLinkPort
extends WrappedLinkPort<Luacuit> {
    private LuacuitScript script = LuacuitScript.EMPTY;

    public LuacuitLinkPort() {
        super(CimulinkLua.EMPTY_LUACUIT);
    }

    @Override
    public Luacuit component() {
        return (Luacuit)this.proxy().plant();
    }

    @Override
    public Factory<Luacuit> factory() {
        return CimulinkFactory.LUACUIT;
    }

    public void load(@Nullable LuacuitScript script) throws IllegalArgumentException {
        this.script = script == null || script.code().isEmpty() ? LuacuitScript.EMPTY : script;
        this.buildCached();
        this.recreate();
    }

    private void buildCached() {
        try {
            this.cached = new LuacuitConstructor(this.script).build();
            this.cachedEnabledInputs = ((Luacuit)this.cached).inputs();
            this.cachedEnabledOutputs = ((Luacuit)this.cached).outputs();
        }
        catch (LuaOvertimeException | UndefineMethodException | LuaError e) {
            this.cached = CimulinkLua.EMPTY_LUACUIT;
            this.cachedEnabledInputs = List.of();
            this.cachedEnabledOutputs = List.of();
            ControlCraft.LOGGER.error("build new luacuit failed: {}", (Object)e.getMessage());
        }
    }

    public boolean isEmpty() {
        return this.script == LuacuitScript.EMPTY;
    }

    public void setPhysAccess(IPhysAccess access) {
        this.component().setPhysAccess(access);
    }

    public void setWorldAccess(IWorldAccess access) {
        this.component().setUtilAccess(access);
    }

    public void setBusAccess(IBusAccess access) {
        this.component().setBusAccess(access);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("lua", this.script.serialize()).withCompound("status", CircuitBlockEntity.PAIR_SER.serialize(this.viewStatus())).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.load(LuacuitScript.deserialize(tag.m_128469_("lua")));
        if (tag.m_128441_("status")) {
            this.setStatus((Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>>)((Pair)CircuitBlockEntity.PAIR_SER.deserialize(tag.m_128469_("status"))));
        }
        super.deserialize(tag.m_128469_("blp"));
    }
}

