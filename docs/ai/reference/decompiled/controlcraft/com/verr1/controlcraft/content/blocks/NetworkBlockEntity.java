/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.blocks;

import com.verr1.controlcraft.content.blocks.SidedTickedBlockEntity;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.api.delegate.IRemoteDevice;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.AsyncLazySynchronizer;
import com.verr1.controlcraft.foundation.network.handler.NetworkHandler;
import com.verr1.controlcraft.foundation.network.remote.RemotePanel;
import com.verr1.controlcraft.utils.LazyTicker;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class NetworkBlockEntity
extends SidedTickedBlockEntity
implements IRemoteDevice,
INetworkHandle {
    private final RemotePanel panel = new RemotePanel();
    private final NetworkHandler handler = new NetworkHandler(this);
    private final AsyncLazySynchronizer lazySynchronizer = new AsyncLazySynchronizer(this);
    private final LazyTicker lazyLazySynchronizer = new LazyTicker(100, this::syncOnce);

    public NetworkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    protected NetworkHandler.Registry buildRegistry(NetworkKey key) {
        return this.handler.buildRegistry(key);
    }

    protected void queueUpdate(NetworkKey ... keys) {
        this.lazySynchronizer.queueUpdate(keys);
    }

    protected void syncOnce() {
        this.handler.getSyncKeys().forEach(xva$0 -> this.lazySynchronizer.queueUpdate((NetworkKey)xva$0));
    }

    @Override
    public void initializeServer() {
        super.initializeServer();
        this.handler.onInit();
    }

    protected void read(CompoundTag compound, boolean clientPacket) {
        super.read(compound, clientPacket);
        this.handler.onRead(compound, clientPacket);
        this.readExtra(compound);
    }

    protected void write(CompoundTag compound, boolean clientPacket) {
        super.write(compound, clientPacket);
        this.handler.onWrite(compound, clientPacket);
        this.writeExtra(compound);
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.lazySynchronizer.tick();
        this.lazyLazySynchronizer.tick();
    }

    protected void writeExtra(CompoundTag compound) {
    }

    protected void readExtra(CompoundTag compound) {
    }

    public void writeCompact(CompoundTag compound) {
        this.write(compound, false);
    }

    @Override
    public RemotePanel panel() {
        return this.panel;
    }

    @Override
    public NetworkHandler handler() {
        return this.handler;
    }

    public void syncToServer(NetworkKey ... key) {
        this.handler.syncToServer(key);
    }

    public void syncForNear(boolean simplex, NetworkKey ... key) {
        this.handler.syncForNear(simplex, key);
    }

    public void syncForPlayer(boolean simplex, ServerPlayer player, NetworkKey ... key) {
        this.handler.syncForPlayer(simplex, player, key);
    }

    public void syncForAllPlayers(boolean simplex, NetworkKey ... key) {
        this.handler.syncForAllPlayers(simplex, key);
    }
}

