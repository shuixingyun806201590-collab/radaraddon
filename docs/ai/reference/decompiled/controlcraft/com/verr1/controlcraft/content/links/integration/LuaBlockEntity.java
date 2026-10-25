/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.integration;

import com.verr1.controlcraft.content.links.integration.WirelessIntegrationBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.api.IBusAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.LuacuitLinkPort;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.utils.ConstraintClusterBusResolver;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class LuaBlockEntity
extends WirelessIntegrationBlockEntity<Luacuit, LuacuitLinkPort>
implements IBusContext {
    private final Map<String, Set<NamedComponent>> cache = new ConcurrentHashMap<String, Set<NamedComponent>>();

    public LuaBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    protected LuacuitLinkPort create() {
        return new LuacuitLinkPort();
    }

    public void setLuaToWorldAccess() {
        ((LuacuitLinkPort)this.linkPort()).setPhysAccess(IPhysAccess.of(this));
        ((LuacuitLinkPort)this.linkPort()).setWorldAccess(IWorldAccess.of(this));
        ((LuacuitLinkPort)this.linkPort()).setBusAccess(IBusAccess.of(this));
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.setLuaToWorldAccess();
        this.updateCache();
    }

    private void updateCache() {
        this.cache.clear();
        this.allNames().forEach(name -> this.cache.put((String)name, this.access((String)name)));
    }

    public void loadCircuit(LuacuitScript nbt) throws IllegalArgumentException {
        Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> savedStatus = ((LuacuitLinkPort)this.linkPort()).viewStatus();
        boolean shouldOpen = ((LuacuitLinkPort)this.linkPort()).isEmpty();
        try {
            ((LuacuitLinkPort)this.linkPort()).load(nbt);
        }
        catch (IllegalArgumentException e) {
            this.m_6596_();
            throw e;
        }
        ((LuacuitLinkPort)this.linkPort()).setStatus(savedStatus);
        if (shouldOpen) {
            ((LuacuitLinkPort)this.linkPort()).setToAllOpen();
        }
        this.updateIOName();
        this.m_6596_();
    }

    public void propagateTo(String name, String port, double value) {
        ConstraintClusterBusResolver.propagate(this.getShipOrGroundID(), name, port, value);
    }

    public double retrieveFrom(String name, String port) {
        return ConstraintClusterBusResolver.retrieve(this.getShipOrGroundID(), name, port);
    }

    public void onPositiveEdge() {
    }

    @Override
    @NotNull
    public Set<NamedComponent> access(String name) {
        return ConstraintClusterBusResolver.access(this.getShipOrGroundID(), name);
    }

    @Override
    @NotNull
    public Set<String> allNames() {
        return ConstraintClusterBusResolver.allNames(this.getShipOrGroundID());
    }
}

