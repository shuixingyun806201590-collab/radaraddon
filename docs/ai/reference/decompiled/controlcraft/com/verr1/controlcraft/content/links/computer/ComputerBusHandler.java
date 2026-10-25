/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.lua.ComputerDelegateHandler;
import com.verr1.controlcraft.foundation.cimulink.core.api.IBusAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.utils.ConstraintClusterBusResolver;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

public class ComputerBusHandler
extends ComputerDelegateHandler
implements IBusAccess,
IBusContext {
    public ComputerBusHandler(ComputerBlockEntity delegate) {
        super(delegate);
    }

    @Override
    public double retrieve(String componentName, String port) {
        return ConstraintClusterBusResolver.retrieve(this.delegate.getShipOrGroundID(), componentName, port);
    }

    @Override
    public void propagate(String componentName, String port, double value) {
        ConstraintClusterBusResolver.propagate(this.delegate.getShipOrGroundID(), componentName, port, value);
    }

    @Override
    @NotNull
    public Set<NamedComponent> access(String name) {
        return ConstraintClusterBusResolver.access(this.delegate.getShipOrGroundID(), name);
    }

    @Override
    @NotNull
    public Set<String> allNames() {
        return ConstraintClusterBusResolver.allNames(this.delegate.getShipOrGroundID());
    }
}

