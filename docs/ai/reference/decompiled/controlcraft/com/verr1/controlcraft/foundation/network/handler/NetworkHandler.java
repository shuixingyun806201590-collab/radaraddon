/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  io.netty.buffer.Unpooled
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.entity.player.Player
 *  net.minecraftforge.network.PacketDistributor
 *  net.minecraftforge.network.PacketDistributor$PacketTarget
 *  net.minecraftforge.network.PacketDistributor$TargetPoint
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.network.handler;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.api.Slot;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.packets.specific.LazyRequestBlockEntitySyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.SyncBlockEntityClientPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.SyncBlockEntityServerPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class NetworkHandler {
    private final HashMap<NetworkKey, AsymmetricPort> duplex = new HashMap();
    private final HashMap<NetworkKey, SymmetricPort> simplex = new HashMap();
    private final HashMap<NetworkKey, SymmetricPort> saveLoads = new HashMap();
    private final SmartBlockEntity delegate;

    public NetworkHandler(SmartBlockEntity delegate) {
        this.delegate = delegate;
    }

    @Nullable
    public <T> T readClientBuffer(NetworkKey key, Class<T> clazz) {
        if (!this.duplex.containsKey(key)) {
            return null;
        }
        ClientBuffer<?> clientBuffer = this.duplex.get((Object)key).rx;
        if (clazz.isAssignableFrom(clientBuffer.getClazz())) {
            return (T)clientBuffer.getBuffer();
        }
        return null;
    }

    public <T> void writeClientBuffer(NetworkKey key, T value, Class<T> clazz) {
        if (!this.duplex.containsKey(key)) {
            return;
        }
        ClientBuffer<?> clientBuffer = this.duplex.get((Object)key).rx;
        if (clazz.isAssignableFrom(clientBuffer.getClazz())) {
            clientBuffer.setBuffer(value);
        }
    }

    public <T> void writeClientBuffer(NetworkKey key, @NotNull Object value) {
        if (!this.duplex.containsKey(key)) {
            return;
        }
        ClientBuffer<?> clientBuffer = this.duplex.get((Object)key).rx;
        if (value.getClass().isAssignableFrom(clientBuffer.getClazz())) {
            clientBuffer.setBuffer(value);
        } else {
            ControlCraft.LOGGER.warn("Tried to write value of type {} to client buffer of type {}, but they are not compatible.", (Object)value.getClass().getName(), (Object)clientBuffer.getClazz().getName());
        }
    }

    public List<NetworkKey> getSyncKeys() {
        return this.simplex.keySet().stream().toList();
    }

    public List<NetworkKey> getSaveLoadKeys() {
        return this.saveLoads.keySet().stream().toList();
    }

    public List<NetworkKey> getDuplexKeys() {
        return this.duplex.keySet().stream().toList();
    }

    public boolean isAnyDirty(NetworkKey ... key) {
        AtomicBoolean isAllUpdated = new AtomicBoolean(true);
        Arrays.asList(key).forEach(k -> Optional.ofNullable(this.duplex.get(k)).map(sidePort -> sidePort.rx).ifPresent(clientBuffer -> isAllUpdated.set(isAllUpdated.get() & !clientBuffer.isDirty())));
        return !isAllUpdated.get();
    }

    public void syncForPlayer(boolean simplex, ServerPlayer player, NetworkKey ... key) {
        this.dispatchChannel(PacketDistributor.PLAYER.with(() -> player), simplex, key);
    }

    public void syncForAllPlayers(boolean simplex, NetworkKey ... key) {
        if (this.delegate.m_58904_() == null || this.delegate.m_58904_().f_46443_) {
            return;
        }
        this.dispatchChannel(PacketDistributor.ALL.noArg(), simplex, key);
    }

    public void request(NetworkKey ... requests) {
        this.request(false, requests);
    }

    public void request(boolean simplex, NetworkKey ... requests) {
        if (this.delegate.m_58904_() == null || !this.delegate.m_58904_().f_46443_) {
            return;
        }
        LazyRequestBlockEntitySyncPacket p = new LazyRequestBlockEntitySyncPacket(simplex, this.delegate.m_58899_(), List.of(requests));
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }

    public void receiveRequest(boolean simplex, List<NetworkKey> requests, ServerPlayer sender) {
        this.syncForPlayer(simplex, sender, (NetworkKey[])Arrays.copyOf(requests.toArray(), requests.size(), NetworkKey[].class));
    }

    public void syncForNear(boolean simplex, NetworkKey ... key) {
        if (this.delegate.m_58904_() == null || this.delegate.m_58904_().f_46443_) {
            return;
        }
        BlockPos pos = this.delegate.m_58899_();
        this.dispatchChannel(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint((double)pos.m_123341_(), (double)pos.m_123342_(), (double)pos.m_123343_(), 64.0, Objects.requireNonNull(this.delegate.m_58904_()).m_46472_())), simplex, key);
    }

    public void setDirty(NetworkKey ... key) {
        Arrays.asList(key).forEach(k -> Optional.ofNullable(this.duplex.get(k)).ifPresent(rw -> rw.rx.setDirty()));
    }

    public Registry buildRegistry(NetworkKey key) {
        return new Registry(key);
    }

    public void syncToServer(NetworkKey ... key) {
        this.syncDuplex(PacketDistributor.SERVER.noArg(), key);
    }

    public void dispatchPacket(PacketDistributor.PacketTarget target, CompoundTag tag) {
        SimplePacketBase p;
        if (this.delegate.m_58904_() == null) {
            return;
        }
        if (!this.delegate.m_58904_().f_46443_) {
            p = new SyncBlockEntityClientPacket(this.delegate.m_58899_(), tag);
            ControlCraftPackets.getChannel().send(target, (Object)p);
        }
        if (this.delegate.m_58904_().f_46443_) {
            p = new SyncBlockEntityServerPacket(this.delegate.m_58899_(), tag);
            ControlCraftPackets.getChannel().sendToServer((Object)p);
        }
    }

    private void warnIfNeeded(SimplePacketBase packetBase) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packetBase.write(buf);
        if (buf.writerIndex() > 524288) {
            ControlCraft.LOGGER.warn("This Packet May Be Too Big, send by: {}, at {}", (Object)this.delegate.getClass().getSimpleName(), (Object)this.delegate.m_58899_());
        }
    }

    public void dispatchChannel(PacketDistributor.PacketTarget target, boolean isSimplex, NetworkKey ... key) {
        if (isSimplex) {
            this.syncSimplex(target, key);
        } else {
            this.syncDuplex(target, key);
        }
    }

    public void syncSimplex(PacketDistributor.PacketTarget target, NetworkKey ... key) {
        if (this.delegate.m_58904_() == null || key.length == 0) {
            return;
        }
        CompoundTag syncTag = new CompoundTag();
        Arrays.asList(key).forEach(k -> Optional.ofNullable(this.simplex.get(k)).map(rw -> rw.send(this.delegate.m_58904_().f_46443_)).ifPresent(t -> syncTag.m_128365_(k.m_7912_(), (Tag)t)));
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("simplex", (Tag)syncTag);
        this.dispatchPacket(target, tag);
    }

    public void syncDuplex(PacketDistributor.PacketTarget target, NetworkKey ... key) {
        if (this.delegate.m_58904_() == null || key.length == 0) {
            return;
        }
        CompoundTag portTag = new CompoundTag();
        Arrays.asList(key).forEach(k -> Optional.ofNullable(this.duplex.get(k)).map(rw -> rw.send(this.delegate.m_58904_().f_46443_)).ifPresent(t -> portTag.m_128365_(k.m_7912_(), (Tag)t)));
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("duplex", (Tag)portTag);
        this.dispatchPacket(target, tag);
    }

    public void receiveSync(CompoundTag tag, Player sender) {
        if (this.delegate.m_58904_() == null) {
            return;
        }
        CompoundTag duplexTag = tag.m_128469_("duplex");
        CompoundTag simplexTag = tag.m_128469_("simplex");
        if (!duplexTag.m_128456_()) {
            this.duplex.forEach((k, sidePort) -> {
                if (!duplexTag.m_128441_(k.m_7912_())) {
                    return;
                }
                if (!this.checkPermission((NetworkKey)k, sender)) {
                    return;
                }
                sidePort.dispatch(duplexTag.m_128469_(k.m_7912_()), this.delegate.m_58904_().f_46443_);
            });
        }
        if (!simplexTag.m_128456_()) {
            this.simplex.forEach((k, sidePort) -> {
                if (!simplexTag.m_128441_(k.m_7912_())) {
                    return;
                }
                sidePort.dispatch(simplexTag.m_128469_(k.m_7912_()), this.delegate.m_58904_().f_46443_);
            });
        }
        if (this.delegate.m_58904_() == null || this.delegate.m_58904_().f_46443_) {
            return;
        }
        this.delegate.m_6596_();
    }

    public boolean checkPermission(NetworkKey key, Player player) {
        if (this.delegate.m_58904_() == null || this.delegate.m_58904_().f_46443_) {
            return true;
        }
        return Optional.ofNullable(this.delegate.m_58904_().m_7654_()).map(s -> s.m_129944_(player.m_36316_())).map(p -> p >= key.permissionLevel()).orElseGet(() -> false);
    }

    public void onInit() {
        this.syncForNear(true, this.simplex.keySet().toArray(new NetworkKey[0]));
    }

    public void onRead(CompoundTag compound, boolean clientPacket) {
        if (clientPacket) {
            return;
        }
        CompoundTag saveloads = compound.m_128469_("saveloads");
        this.saveLoads.forEach((k, sidePort) -> {
            if (saveloads.m_128441_(k.m_7912_())) {
                try {
                    sidePort.dispatch(saveloads.m_128469_(k.m_7912_()), false);
                }
                catch (Exception e) {
                    ControlCraft.LOGGER.warn("Failed to read save load for key {}: {}", (Object)k.m_7912_(), (Object)e.getMessage());
                }
            }
        });
    }

    public void onWrite(CompoundTag compound, boolean clientPacket) {
        if (clientPacket) {
            return;
        }
        CompoundTag saveloads = new CompoundTag();
        this.saveLoads.forEach((k, sidePort) -> {
            try {
                saveloads.m_128365_(k.m_7912_(), (Tag)sidePort.send(false));
            }
            catch (Exception e) {
                ControlCraft.LOGGER.warn("Failed to write save load for key {}: {}", (Object)k.m_7912_(), (Object)e.getMessage());
            }
        });
        compound.m_128365_("saveloads", (Tag)saveloads);
    }

    private void registerAsymmetric(NetworkKey key, Slot<CompoundTag> server, ClientBuffer<?> client) {
        this.duplex.put(key, new AsymmetricPort(client, server));
    }

    private void registerSaveLoads(NetworkKey key, Slot<CompoundTag> server) {
        this.saveLoads.put(key, new SymmetricPort(server));
    }

    private void registerSync(NetworkKey key, Slot<CompoundTag> server) {
        this.simplex.put(key, new SymmetricPort(server));
    }

    public static class AsymmetricPort
    implements SidePort {
        ClientBuffer<?> rx;
        Slot<CompoundTag> tx;

        public AsymmetricPort(ClientBuffer<?> rx, Slot<CompoundTag> tx) {
            this.rx = rx;
            this.tx = tx;
        }

        @Override
        public Slot<CompoundTag> client() {
            return this.rx;
        }

        @Override
        public Slot<CompoundTag> server() {
            return this.tx;
        }
    }

    public class Registry {
        Slot<CompoundTag> server = Slot.createEmpty(CompoundTag.class);
        ClientBuffer<?> client = null;
        NetworkKey key;
        boolean asSaveLoad = true;
        boolean dispatchToBuffer = false;
        boolean dispatchToSync = false;

        public Registry(NetworkKey key) {
            this.key = key;
        }

        public Registry withBasic(Slot<CompoundTag> server) {
            this.server = server;
            return this;
        }

        public Registry withClient(ClientBuffer<?> client) {
            this.dispatchToBuffer = true;
            this.client = client;
            return this;
        }

        public Registry dispatchToSync() {
            this.dispatchToSync = true;
            return this;
        }

        public Registry runtimeOnly() {
            this.asSaveLoad = false;
            return this;
        }

        public void register() {
            if (this.asSaveLoad) {
                NetworkHandler.this.registerSaveLoads(this.key, this.server);
            }
            if (this.dispatchToSync) {
                NetworkHandler.this.registerSync(this.key, this.server);
            }
            if (this.dispatchToBuffer) {
                NetworkHandler.this.registerAsymmetric(this.key, this.server, this.client);
            }
        }
    }

    public static class SymmetricPort
    implements SidePort {
        Slot<CompoundTag> trx;

        public SymmetricPort(Slot<CompoundTag> trx) {
            this.trx = trx;
        }

        @Override
        public Slot<CompoundTag> client() {
            return this.trx;
        }

        @Override
        public Slot<CompoundTag> server() {
            return this.trx;
        }
    }

    public static interface SidePort {
        public Slot<CompoundTag> client();

        public Slot<CompoundTag> server();

        default public void dispatch(CompoundTag tag, boolean isClientside) {
            if (isClientside) {
                this.client().set(tag);
            } else {
                this.server().set(tag);
            }
        }

        default public CompoundTag send(boolean isClientside) {
            if (isClientside) {
                return this.client().get();
            }
            return this.server().get();
        }
    }
}

