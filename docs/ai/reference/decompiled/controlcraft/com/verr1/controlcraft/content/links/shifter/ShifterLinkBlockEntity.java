/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.shifter;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.ShifterLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ShifterLinkBlockEntity
extends CimulinkBlockEntity<ShifterLinkPort> {
    public static final NetworkKey PARALLEL = NetworkKey.create("parallel");
    public static final NetworkKey DELAY = NetworkKey.create("delay");
    public static final NetworkKey ASYNC = NetworkKey.create("async_shifter");

    public ShifterLinkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(PARALLEL).withBasic(SerializePort.of(() -> ((ShifterLinkPort)this.linkPort()).parallel(), p -> ((ShifterLinkPort)this.linkPort()).setParallel((long)p), SerializeUtils.LONG)).runtimeOnly().withClient(ClientBuffer.LONG.get()).register();
        this.buildRegistry(DELAY).withBasic(SerializePort.of(() -> ((ShifterLinkPort)this.linkPort()).delay(), p -> ((ShifterLinkPort)this.linkPort()).setDelay((long)p), SerializeUtils.LONG)).runtimeOnly().withClient(ClientBuffer.LONG.get()).register();
        this.buildRegistry(ASYNC).withBasic(SerializePort.of(() -> ((ShifterLinkPort)this.linkPort()).async(), a -> ((ShifterLinkPort)this.linkPort()).setAsync((boolean)a), SerializeUtils.BOOLEAN)).runtimeOnly().withClient(ClientBuffer.BOOLEAN.get()).register();
    }

    @Override
    protected ShifterLinkPort create() {
        return new ShifterLinkPort();
    }
}

