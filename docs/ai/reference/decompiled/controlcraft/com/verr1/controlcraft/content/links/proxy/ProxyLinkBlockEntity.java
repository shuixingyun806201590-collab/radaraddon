/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.proxy;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.PlantGetter;
import com.verr1.controlcraft.foundation.cimulink.game.port.plant.PlantProxyLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class ProxyLinkBlockEntity
extends CimulinkBlockEntity<PlantProxyLinkPort>
implements IPlant {
    public static final NetworkKey ALL_STATUS = NetworkKey.create("proxy_all_status");

    public ProxyLinkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(ALL_STATUS).withBasic(SerializePort.of(() -> ((PlantProxyLinkPort)this.linkPort()).viewAll(), s -> ((PlantProxyLinkPort)this.linkPort()).setAllAndUpdate((StringBooleans)s), PlantProxyLinkPort.PROXY_PORT)).runtimeOnly().withClient(new ClientBuffer<StringBooleans>(PlantProxyLinkPort.PROXY_PORT, StringBooleans.class)).register();
    }

    public void updateAttachedPlant(boolean refreshInput) {
        Level level = this.f_58857_;
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel serverLevel = (ServerLevel)level;
        NamedComponent plant = PlantGetter.get(serverLevel, this.m_58899_().m_121945_(this.getDirection().m_122424_()));
        if (plant == null) {
            ((PlantProxyLinkPort)this.linkPort()).setPlant(null, refreshInput);
            return;
        }
        ((PlantProxyLinkPort)this.linkPort()).setPlant(plant, refreshInput);
        ((PlantProxyLinkPort)this.linkPort()).recreate();
    }

    @Override
    protected void initializeExtra() {
        super.initializeExtra();
        this.updateAttachedPlant(false);
    }

    @Override
    public void lazyTickServer() {
        if (((PlantProxyLinkPort)this.linkPort()).isPlantMissing()) {
            this.updateAttachedPlant(false);
            if (((PlantProxyLinkPort)this.linkPort()).isPlantMissing()) {
                return;
            }
        }
        super.lazyTickServer();
    }

    @Override
    protected PlantProxyLinkPort create() {
        return new PlantProxyLinkPort();
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return ((PlantProxyLinkPort)this.linkPort()).__raw();
    }
}

