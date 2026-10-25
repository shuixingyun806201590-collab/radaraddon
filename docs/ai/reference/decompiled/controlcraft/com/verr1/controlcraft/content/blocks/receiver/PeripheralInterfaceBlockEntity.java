/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.IArguments
 *  dan200.computercraft.api.lua.ILuaContext
 *  dan200.computercraft.api.lua.LuaException
 *  dan200.computercraft.api.lua.MethodResult
 *  dan200.computercraft.api.peripheral.IComputerAccess
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.core.methods.PeripheralMethod
 *  dan200.computercraft.shared.computer.core.ServerContext
 *  javax.annotation.Nullable
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.content.blocks.receiver;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.NetworkBlockEntity;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralGetter;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlock;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.core.methods.PeripheralMethod;
import dan200.computercraft.shared.computer.core.ServerContext;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public class PeripheralInterfaceBlockEntity
extends NetworkBlockEntity
implements IPacketHandler {
    public static final NetworkKey PERIPHERAL = NetworkKey.create("peripheral");
    public static final NetworkKey VALID_PERIPHERAL = NetworkKey.create("valid_peripheral");
    public static final NetworkKey PERIPHERAL_TYPE = NetworkKey.create("peripheral_type");
    public static final NetworkKey FORCED = NetworkKey.create("forced");
    public static final NetworkKey ONLINE = NetworkKey.create("online");
    public static final NetworkKey OFFLINE = NetworkKey.create("offline");
    private IPeripheral attachedPeripheral;
    private final ConcurrentHashMap<String, PeripheralMethod> methods = new ConcurrentHashMap();
    private PeripheralNetwork.PeripheralKey holdKey = PeripheralNetwork.PeripheralKey.NULL;
    private boolean forced = false;
    private final ConcurrentHashMap<String, Runnable> syncedTasks = new ConcurrentHashMap();

    public synchronized MethodResult callPeripheral(IComputerAccess access, ILuaContext context, String methodName, IArguments args) throws LuaException {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return MethodResult.of((Object[])new Object[]{null, "You Are Calling This On The Client Side, Nothing Returned"});
        }
        if (this.attachedPeripheral == null) {
            ControlCraft.LOGGER.debug("Peripheral h:{}, v:{} Called, But No Peripheral Attached", (Object)this.holdKey, (Object)this.valid());
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But No Peripheral Attached"});
        }
        if (!this.methods.containsKey(methodName)) {
            ControlCraft.LOGGER.debug("Peripheral Called, But Method {} Not Found", (Object)methodName);
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But Method Not Found"});
        }
        if (access == null) {
            ControlCraft.LOGGER.debug("Peripheral Called, But No Access Provided");
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But No Access Provided"});
        }
        return Optional.ofNullable(this.methods.get(methodName)).map(m -> {
            try {
                return m.apply((Object)this.attachedPeripheral, context, access, args);
            }
            catch (LuaException e) {
                throw new RuntimeException(e);
            }
            catch (NullPointerException e) {
                String peripheralName = Optional.ofNullable(this.attachedPeripheral).map(IPeripheral::getType).orElse("null peripheral");
                ControlCraft.LOGGER.debug("Peripheral {} Called, But Method {} Not Found", (Object)peripheralName, (Object)methodName);
                return null;
            }
        }).orElse(MethodResult.of((Object[])new Object[]{null, "Exception Occurred"}));
    }

    public synchronized MethodResult callPeripheralAsync(IComputerAccess access, ILuaContext context, String slot, String methodName, IArguments args) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return MethodResult.of((Object[])new Object[]{null, "You Are Calling This On The Client Side, Nothing Returned"});
        }
        if (this.attachedPeripheral == null) {
            ControlCraft.LOGGER.debug("Async Peripheral h:{}, v:{} Called, But No Peripheral Attached", (Object)this.holdKey, (Object)this.valid());
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But No Peripheral Attached"});
        }
        if (!this.methods.containsKey(methodName)) {
            ControlCraft.LOGGER.debug("Async Peripheral Called, But Method {} Not Found", (Object)methodName);
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But Method Not Found"});
        }
        if (access == null) {
            ControlCraft.LOGGER.debug("Async Peripheral Called, But No Access Provided");
            return MethodResult.of((Object[])new Object[]{null, "Receiver Called, But No Access Provided"});
        }
        IPeripheral snapshot = this.attachedPeripheral;
        this.enqueueTask(slot, () -> {
            try {
                this.methods.get(methodName).apply((Object)snapshot, context, access, args);
            }
            catch (Exception e) {
                ControlCraft.LOGGER.debug("Lua Exception Of: {}", (Object)e.getMessage());
            }
        });
        return MethodResult.of((Object)"queued");
    }

    @Nullable
    public IPeripheral attachedPeripheral() {
        return this.attachedPeripheral;
    }

    public void enqueueTask(String slot, Runnable r) {
        if (this.syncedTasks.size() < 256) {
            this.syncedTasks.put(slot, r);
        }
    }

    public void executeAll() {
        if (this.syncedTasks.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<String, Runnable>> iterator = this.syncedTasks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Runnable> entry = iterator.next();
            try {
                entry.getValue().run();
            }
            catch (Exception e) {
                ControlCraft.LOGGER.error("Error while executing task: {}", (Object)e.getMessage());
            }
            iterator.remove();
        }
    }

    public synchronized String getAttachedPeripheralType() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return "You Are Calling This On The Client Side, Nothing Returned";
        }
        if (this.attachedPeripheral == null) {
            return "Not Attached";
        }
        return this.attachedPeripheral.getType();
    }

    public synchronized void deleteAttachedPeripheral() {
        this.attachedPeripheral = null;
        this.methods.clear();
    }

    public synchronized void updateAttachedPeripheral() {
        IPeripheral peripheral;
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.deleteAttachedPeripheral();
        Direction attachedDirection = (Direction)this.m_58900_().m_61143_((Property)PeripheralInterfaceBlock.f_52588_);
        BlockPos attachedPos = this.m_58899_().m_121955_(attachedDirection.m_122424_().m_122436_());
        this.attachedPeripheral = peripheral = PeripheralGetter.get((ServerLevel)this.f_58857_, attachedPos, attachedDirection);
        if (this.attachedPeripheral == null) {
            return;
        }
        this.methods.clear();
        this.methods.putAll(ServerContext.get((MinecraftServer)((ServerLevel)this.f_58857_).m_7654_()).peripheralMethods().getSelfMethods((Object)peripheral));
    }

    public PeripheralNetwork.PeripheralKey getHoldKey() {
        return this.holdKey;
    }

    public void setHoldKey(PeripheralNetwork.PeripheralKey holdKey) {
        if (Objects.equals(holdKey.name(), "")) {
            return;
        }
        this.holdKey = holdKey;
        this.enqueueTask("online", this::onlineAccordingly);
        this.m_6596_();
    }

    private void onlineAccordingly() {
        if (this.forced) {
            this.forceOnline();
        } else {
            this.softOnline();
        }
    }

    private void forceOnline() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        ControlCraftServer.CC_NETWORK.forceOnline(this.holdKey, WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    private void softOnline() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        ControlCraftServer.CC_NETWORK.softOnline(this.holdKey, WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    public void offline() {
        ControlCraftServer.CC_NETWORK.offline(this.holdKey);
    }

    public boolean forced() {
        return this.forced;
    }

    public void setForced(boolean forced) {
        this.forced = forced;
    }

    public PeripheralNetwork.PeripheralKey valid() {
        return ControlCraftServer.CC_NETWORK.valid(WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    public boolean isOnline() {
        return ControlCraftServer.CC_NETWORK.valid(WorldBlockPos.of(this.f_58857_, this.m_58899_())).equals(this.holdKey);
    }

    @Override
    public void tickServer() {
        ControlCraftServer.CC_NETWORK.activate(WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    @Override
    public void tickCommon() {
        super.tickCommon();
        this.executeAll();
    }

    @Override
    public void lazyTickServer() {
        this.updateAttachedPeripheral();
        if (this.forced && !this.isOnline()) {
            this.forceOnline();
        }
        this.syncForNear(true, PERIPHERAL, PERIPHERAL_TYPE, VALID_PERIPHERAL);
    }

    public PeripheralInterfaceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(PERIPHERAL_TYPE).withBasic(SerializePort.of(() -> Optional.ofNullable(this.attachedPeripheral).map(IPeripheral::getType).orElse("Not Attached"), $ -> {}, SerializeUtils.STRING)).withClient(new ClientBuffer<String>(SerializeUtils.STRING, String.class)).runtimeOnly().register();
        this.buildRegistry(PERIPHERAL).withBasic(CompoundTagPort.of(() -> this.getHoldKey().serialize(), tag -> this.setHoldKey(PeripheralNetwork.PeripheralKey.deserialize(tag)))).withClient(new ClientBuffer<PeripheralNetwork.PeripheralKey>(SerializeUtils.of(PeripheralNetwork.PeripheralKey::serialize, PeripheralNetwork.PeripheralKey::deserialize), PeripheralNetwork.PeripheralKey.class)).register();
        this.buildRegistry(VALID_PERIPHERAL).withBasic(CompoundTagPort.of(() -> this.valid().serialize(), $ -> {})).withClient(new ClientBuffer<PeripheralNetwork.PeripheralKey>(SerializeUtils.of(PeripheralNetwork.PeripheralKey::serialize, PeripheralNetwork.PeripheralKey::deserialize), PeripheralNetwork.PeripheralKey.class)).runtimeOnly().dispatchToSync().register();
        this.buildRegistry(FORCED).withBasic(SerializePort.of(this::forced, this::setForced, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.panel().registerUnit(ONLINE, this::onlineAccordingly);
        this.panel().registerUnit(OFFLINE, () -> {
            this.offline();
            this.setForced(false);
        });
    }

    @Override
    public void removeServer() {
        super.removeServer();
        ControlCraft.LOGGER.info("Peripheral Interface gets removed at {}", (Object)this.m_58899_());
    }
}

