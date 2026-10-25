/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.cache.CacheBuilder
 *  com.google.common.cache.CacheLoader
 *  com.google.common.cache.LoadingCache
 *  com.google.common.util.concurrent.ListenableFuture
 *  com.google.common.util.concurrent.ListenableFutureTask
 *  com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
 *  dan200.computercraft.api.lua.IArguments
 *  dan200.computercraft.api.lua.ILuaContext
 *  dan200.computercraft.api.lua.LuaException
 *  dan200.computercraft.api.lua.MethodResult
 *  dan200.computercraft.api.peripheral.IComputerAccess
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.transmitter;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListenableFutureTask;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.SidedTickedBlockEntity;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.TransmitterPeripheral;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.Executor;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PeripheralProxyBlockEntity
extends SidedTickedBlockEntity {
    private long currentProtocol;
    private TransmitterPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final Executor invalidatorExecutor = new Executor();
    private static final LoadingCache<WorldBlockPos, Optional<PeripheralInterfaceBlockEntity>> cache = CacheBuilder.newBuilder().maximumSize(256L).refreshAfterWrite(2L, TimeUnit.SECONDS).build((CacheLoader)new CacheLoader<WorldBlockPos, Optional<PeripheralInterfaceBlockEntity>>(){

        @NotNull
        public ListenableFuture<Optional<PeripheralInterfaceBlockEntity>> reload(WorldBlockPos key, Optional<PeripheralInterfaceBlockEntity> oldValue) throws Exception {
            ListenableFutureTask task = ListenableFutureTask.create(() -> this.load(key));
            ControlCraftServer.getMainThreadExecutor().execute((Runnable)task);
            return task;
        }

        @NotNull
        public Optional<PeripheralInterfaceBlockEntity> load(@NotNull WorldBlockPos pos) throws Exception {
            Optional<PeripheralInterfaceBlockEntity> be = BlockEntityGetter.INSTANCE.getBlockEntityAt(pos.globalPos(), PeripheralInterfaceBlockEntity.class);
            if (be.isPresent() && be.get().m_58901_()) {
                ControlCraft.LOGGER.warn("Async loaded Peripheral Interface Block Entity at {} is removed", (Object)pos);
            }
            return be;
        }
    });

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new TransmitterPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public void setProtocol(long p) {
        this.currentProtocol = p;
    }

    public PeripheralProxyBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public MethodResult callRemote(IComputerAccess access, ILuaContext context, String peripheralName, String methodName, IArguments args) throws LuaException, ExecutionException {
        WorldBlockPos peripheralPos = ControlCraftServer.CC_NETWORK.valid(new PeripheralNetwork.PeripheralKey(this.currentProtocol, peripheralName));
        if (peripheralPos == null) {
            ControlCraft.LOGGER.error("Peripheral Not Found In Network: {}", (Object)peripheralName);
            return MethodResult.of((Object[])new Object[]{null, "Receiver Not Registered"});
        }
        if (this.m_58904_() == null) {
            return MethodResult.of((Object[])new Object[]{null, "Level Is Null"});
        }
        PeripheralInterfaceBlockEntity receiver = ((Optional)cache.get((Object)peripheralPos)).orElse(null);
        if (receiver == null) {
            ControlCraft.LOGGER.error("Receiver is null: {}", (Object)peripheralName);
            return MethodResult.of((Object[])new Object[]{null, "Peripheral Is Not A Receiver"});
        }
        if (receiver.m_58901_()) {
            ControlCraft.LOGGER.error("Receiver is already removed!: {}", (Object)peripheralName);
        }
        return receiver.callPeripheral(access, context, methodName, args);
    }

    private void scheduleRemoveInvalid(WorldBlockPos invalidPos) {
        this.invalidatorExecutor.executeLater(invalidPos.toString(), () -> {
            ServerLevel level = invalidPos.level(ControlCraftServer.INSTANCE);
            if (level == null) {
                return;
            }
            level.m_7731_(invalidPos.pos(), Blocks.f_50016_.m_49966_(), 3);
            level.m_8795_(p -> p.m_20182_().m_82554_(invalidPos.pos().m_252807_()) < 32.0).forEach(p -> p.m_213846_((Component)Component.m_237113_((String)("removing invalid peripheral interface: " + String.valueOf(invalidPos.pos())))));
        }, 1);
    }

    public MethodResult callRemoteAsync(IComputerAccess access, ILuaContext context, String slot, String peripheralName, String methodName, IArguments args) throws LuaException, ExecutionException {
        WorldBlockPos peripheralPos = ControlCraftServer.CC_NETWORK.valid(new PeripheralNetwork.PeripheralKey(this.currentProtocol, peripheralName));
        if (peripheralPos == null) {
            ControlCraft.LOGGER.error("Async Peripheral Not Found In Network: {}", (Object)peripheralName);
            return MethodResult.of((Object[])new Object[]{null, "Receiver Not Registered"});
        }
        if (this.m_58904_() == null) {
            return MethodResult.of((Object[])new Object[]{null, "Level Is Null"});
        }
        PeripheralInterfaceBlockEntity receiver = ((Optional)cache.get((Object)peripheralPos)).orElse(null);
        if (receiver == null) {
            ControlCraft.LOGGER.error("Async Receiver is null: {}", (Object)peripheralName);
            return MethodResult.of((Object[])new Object[]{null, "Peripheral Is Not A Receiver"});
        }
        if (receiver.m_58901_()) {
            ControlCraft.LOGGER.error("Async Receiver is already removed!: {}", (Object)peripheralName);
        }
        return receiver.callPeripheralAsync(access, context, slot, methodName, args);
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.invalidatorExecutor.tick();
    }

    public void invalidate() {
        super.invalidate();
        if (this.peripheralCap != null) {
            this.peripheralCap.invalidate();
            this.peripheralCap = null;
        }
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }
}

