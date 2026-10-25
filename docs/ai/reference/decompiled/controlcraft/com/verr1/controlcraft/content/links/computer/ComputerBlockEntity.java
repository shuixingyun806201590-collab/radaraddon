/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.fml.DistExecutor
 *  org.jetbrains.annotations.Nullable
 *  org.luaj.vm2.LuaError
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerBusHandler;
import com.verr1.controlcraft.content.links.computer.ComputerClientEventHandler;
import com.verr1.controlcraft.content.links.computer.ComputerClientLua;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.ComputerServerEventHandler;
import com.verr1.controlcraft.content.links.computer.ComputerServerLua;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.content.links.computer.lua.IComputerServerContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaNbtSerializer;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerSyncPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.LuaError;

public class ComputerBlockEntity
extends OnShipBlockEntity
implements IComputerServerContext,
IComputerClientContext {
    public static final NetworkKey DATA_INITIAL_SYNC = NetworkKey.create("data_sync");
    public static final NetworkKey CODE = NetworkKey.create("code");
    public static final Serializer<Map<String, Object>> LUA_OBJ_MAP_SER = SerializeUtils.of(map -> {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry e : map.entrySet()) {
            tag.m_128365_((String)e.getKey(), LuaNbtSerializer.serialize(e.getValue()));
        }
        if (tag.m_263179_() > 1024) {
            return new CompoundTag();
        }
        return tag;
    }, tag -> {
        HashMap map = new HashMap();
        tag.m_128431_().forEach(k -> {
            Object obj = LuaNbtSerializer.deserialize(tag.m_128423_(k));
            if (obj == null) {
                return;
            }
            map.put(k, obj);
        });
        return map;
    });
    private final ComputerNetworkHandler networkHandler = new ComputerNetworkHandler();
    private final ComputerServerEventHandler serverEventHandler = new ComputerServerEventHandler(this);
    private final ComputerClientEventHandler clientEventHandler = new ComputerClientEventHandler(this);
    private final ComputerBusHandler computerBus = new ComputerBusHandler(this);
    private final ConcurrentHashMap<String, Double> luaValueMap = new ConcurrentHashMap();
    ComputerServerLua serverLua;
    ComputerClientLua clientLua;
    ComputerScreen screen;
    private String code = "";

    public ComputerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(DATA_INITIAL_SYNC).withBasic(SerializePort.of(() -> this.collectData(true), this::receiveData, LUA_OBJ_MAP_SER)).dispatchToSync().runtimeOnly().register();
        this.buildRegistry(CODE).withBasic(SerializePort.of(this::code, this::loadCode, SerializeUtils.STRING)).dispatchToSync().register();
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> () -> {
            this.screen = new ComputerScreen(this);
        });
    }

    private void loadLua(String code) {
        if (this.f_58857_ == null) {
            return;
        }
        String partOfCode = code.substring(0, Math.min(code.length(), 100));
        if (this.f_58857_.f_46443_) {
            this.serverLua = null;
            this.clientLua = ComputerClientLua.fromCode(this, code);
        } else {
            this.serverLua = ComputerServerLua.fromCode(this, code);
            this.clientLua = null;
        }
    }

    @Override
    @Nullable
    public ComputerScreen getScreen() {
        return this.screen;
    }

    public String code() {
        return this.code;
    }

    public void loadCode(String code) {
        this.code = code;
        this.loadLua(code);
        this.syncForNear(true, CODE);
    }

    @Override
    public void initializeClient() {
        super.initializeClient();
        this.handler().request(true, CODE, DATA_INITIAL_SYNC);
    }

    @Override
    public void initializeServer() {
        super.initializeServer();
        this.linkStorage().ifPresent(storage -> storage.putComputer(this.getWorldBlockPos(), this));
    }

    @Override
    public void removeServer() {
        super.removeServer();
        this.luaValueMap.clear();
        this.linkStorage().ifPresent(storage -> storage.removeComputer(this.getWorldBlockPos()));
    }

    public void sendPatchedUpdate(boolean fullUpdate) {
        if (this.f_58857_ == null) {
            return;
        }
        CompoundTag tag = LUA_OBJ_MAP_SER.serialize(this.collectData(fullUpdate));
        ControlCraftPackets.sendToNear(this.f_58857_, this.m_58899_(), 64, (Object)new ComputerSyncPacket(this.m_58899_(), tag));
    }

    public Map<String, Object> collectData(boolean fullUpdate) {
        Map<String, Object> delta;
        Map<String, Object> map = delta = fullUpdate ? this.networkHandler.allData() : this.networkHandler.collectData();
        if (delta == null) {
            return Map.of();
        }
        return delta;
    }

    public void tickPatchData() {
        if (this.networkHandler.isAnyDirty()) {
            this.sendPatchedUpdate(false);
        }
    }

    public void receivePatchedData(CompoundTag nbt) {
        this.receiveData(LUA_OBJ_MAP_SER.deserialize(nbt));
    }

    public void receiveData(Map<String, Object> delta) {
        for (Map.Entry<String, Object> e : delta.entrySet()) {
            this.networkHandler.set(e.getKey(), e.getValue());
        }
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.tickPatchData();
        this.serverEventHandler.onServerTick();
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.clientEventHandler.onClientTick();
    }

    @Override
    public void onError(LuaError error) {
        ControlCraft.LOGGER.error("Computer Lua error at {}: {}", (Object)this.m_58899_().m_123344_(), (Object)LuaUtils.sanitizeLuaError(error, 400));
    }

    public ComputerServerEventHandler getServerEventHandler() {
        return this.serverEventHandler;
    }

    @Override
    public ComputerBusHandler getCimulinkBus() {
        return this.computerBus;
    }

    @Override
    public ComputerNetworkHandler getNetworkHandler() {
        return this.networkHandler;
    }

    @Override
    public IPhysAccess getPhysAccess() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return IPhysAccess.ofMainThread(this);
        }
        return IPhysAccess.of(this);
    }

    @Override
    public IWorldAccess getWorldAccess() {
        return IWorldAccess.ofImmediate(this);
    }

    public void setLuaValue(String key, double value) {
        this.luaValueMap.put(key, value);
    }

    public boolean hasLuaValue(String key) {
        return this.luaValueMap.containsKey(key);
    }

    public void clearLuaValue(String key) {
        this.luaValueMap.remove(key);
    }

    @Nullable
    public Double getLuaValue(String key) {
        return this.luaValueMap.get(key);
    }
}

