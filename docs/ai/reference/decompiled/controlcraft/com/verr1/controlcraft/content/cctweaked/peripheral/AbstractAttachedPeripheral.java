/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.collect.Sets
 *  dan200.computercraft.api.peripheral.IComputerAccess
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  javax.annotation.ParametersAreNonnullByDefault
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.google.common.collect.Sets;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.Set;
import javax.annotation.ParametersAreNonnullByDefault;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@ParametersAreNonnullByDefault
public abstract class AbstractAttachedPeripheral<T extends BlockEntity>
implements IPeripheral {
    private final T target;
    private final Set<IComputerAccess> computers = Sets.newConcurrentHashSet();

    public Set<IComputerAccess> getComputers() {
        return this.computers;
    }

    public abstract String getType();

    public AbstractAttachedPeripheral(T target) {
        this.target = target;
    }

    public void attach(IComputerAccess computer) {
        this.computers.add(computer);
    }

    @NotNull
    public T getTarget() {
        return this.target;
    }

    public void detach(IComputerAccess computer) {
        this.computers.remove(computer);
    }

    public abstract boolean equals(@Nullable IPeripheral var1);
}

