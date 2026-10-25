/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.bus;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.BusLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.ConstraintClusterBusResolver;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class BusBlockEntity
extends CimulinkBlockEntity<BusLinkPort>
implements IBusContext {
    private String name = "Bus";
    public static final NetworkKey STATUS = NetworkKey.create("bus_status");

    public BusBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(STATUS).withBasic(SerializePort.of(() -> ((BusLinkPort)this.linkPort()).getStatus(), s -> ((BusLinkPort)this.linkPort()).updateStatus((BusLinkPort.Status)s), BusLinkPort.SER)).withClient(new ClientBuffer<BusLinkPort.Status>(BusLinkPort.SER, BusLinkPort.Status.class)).runtimeOnly().register();
    }

    @Override
    protected BusLinkPort create() {
        return new BusLinkPort(this);
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        ((BusLinkPort)this.linkPort()).updateCache();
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

