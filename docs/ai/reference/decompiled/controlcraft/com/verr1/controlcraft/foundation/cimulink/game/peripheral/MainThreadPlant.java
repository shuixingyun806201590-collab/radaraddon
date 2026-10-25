/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntity
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.Executor;
import java.util.function.BiConsumer;
import net.minecraft.world.level.block.entity.BlockEntity;

public class MainThreadPlant<T extends BlockEntity>
extends Plant {
    private final T plant;
    public static Executor ASYNC_SCHEDULER = new Executor();

    protected MainThreadPlant(Plant.builder initContext, T plant) {
        super(initContext);
        this.plant = plant;
    }

    public T plant() {
        return this.plant;
    }

    protected static <T extends SmartBlockEntity, C> void schedule(T plant, C context, BiConsumer<T, C> operation) {
        if (ControlCraftServer.onMainThread()) {
            operation.accept(plant, context);
        } else {
            ASYNC_SCHEDULER.execute((Object)MainThreadPlant.key(plant), () -> MainThreadPlant.schedule(plant, context, operation));
        }
    }

    private static <T extends SmartBlockEntity> String key(T plant) {
        return WorldBlockPos.of(plant.m_58904_(), plant.m_58899_()).toString();
    }
}

