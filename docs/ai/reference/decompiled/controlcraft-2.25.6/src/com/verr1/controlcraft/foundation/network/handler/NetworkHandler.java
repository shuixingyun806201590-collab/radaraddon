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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.PacketDistributor.PacketTarget;
import net.minecraftforge.network.PacketDistributor.TargetPoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class NetworkHandler {
   private final HashMap<NetworkKey, NetworkHandler.AsymmetricPort> duplex = new HashMap<>();
   private final HashMap<NetworkKey, NetworkHandler.SymmetricPort> simplex = new HashMap<>();
   private final HashMap<NetworkKey, NetworkHandler.SymmetricPort> saveLoads = new HashMap<>();
   private final SmartBlockEntity delegate;

   public NetworkHandler(SmartBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Nullable
   public <T> T readClientBuffer(NetworkKey key, Class<T> clazz) {
      if (!this.duplex.containsKey(key)) {
         return null;
      } else {
         ClientBuffer<?> clientBuffer = this.duplex.get(key).rx;
         return (T)(clazz.isAssignableFrom(clientBuffer.getClazz()) ? clientBuffer.getBuffer() : null);
      }
   }

   public <T> void writeClientBuffer(NetworkKey key, T value, Class<T> clazz) {
      if (this.duplex.containsKey(key)) {
         ClientBuffer<?> clientBuffer = this.duplex.get(key).rx;
         if (clazz.isAssignableFrom(clientBuffer.getClazz())) {
            ((ClientBuffer<T>)clientBuffer).setBuffer(value);
         }
      }
   }

   public <T> void writeClientBuffer(NetworkKey key, @NotNull Object value) {
      if (this.duplex.containsKey(key)) {
         ClientBuffer<?> clientBuffer = this.duplex.get(key).rx;
         if (value.getClass().isAssignableFrom(clientBuffer.getClazz())) {
            ((ClientBuffer<Object>)clientBuffer).setBuffer(value);
         } else {
            ControlCraft.LOGGER
               .warn(
                  "Tried to write value of type {} to client buffer of type {}, but they are not compatible.",
                  value.getClass().getName(),
                  clientBuffer.getClazz().getName()
               );
         }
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

   public boolean isAnyDirty(NetworkKey... key) {
      AtomicBoolean isAllUpdated = new AtomicBoolean(true);
      Arrays.asList(key)
         .forEach(
            k -> Optional.ofNullable(this.duplex.get(k))
                  .map(sidePort -> sidePort.rx)
                  .ifPresent(clientBuffer -> isAllUpdated.set(isAllUpdated.get() & !clientBuffer.isDirty()))
         );
      return !isAllUpdated.get();
   }

   public void syncForPlayer(boolean simplex, ServerPlayer player, NetworkKey... key) {
      this.dispatchChannel(PacketDistributor.PLAYER.with(() -> player), simplex, key);
   }

   public void syncForAllPlayers(boolean simplex, NetworkKey... key) {
      if (this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
         this.dispatchChannel(PacketDistributor.ALL.noArg(), simplex, key);
      }
   }

   public void request(NetworkKey... requests) {
      this.request(false, requests);
   }

   public void request(boolean simplex, NetworkKey... requests) {
      if (this.delegate.m_58904_() != null && this.delegate.m_58904_().f_46443_) {
         LazyRequestBlockEntitySyncPacket p = new LazyRequestBlockEntitySyncPacket(simplex, this.delegate.m_58899_(), List.of(requests));
         ControlCraftPackets.getChannel().sendToServer(p);
      }
   }

   public void receiveRequest(boolean simplex, List<NetworkKey> requests, ServerPlayer sender) {
      this.syncForPlayer(simplex, sender, Arrays.copyOf(requests.toArray(), requests.size(), NetworkKey[].class));
   }

   public void syncForNear(boolean simplex, NetworkKey... key) {
      if (this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
         BlockPos pos = this.delegate.m_58899_();
         this.dispatchChannel(
            PacketDistributor.NEAR
               .with(
                  () -> new TargetPoint(
                        (double)pos.m_123341_(),
                        (double)pos.m_123342_(),
                        (double)pos.m_123343_(),
                        64.0,
                        Objects.requireNonNull(this.delegate.m_58904_()).m_46472_()
                     )
               ),
            simplex,
            key
         );
      }
   }

   public void setDirty(NetworkKey... key) {
      Arrays.asList(key).forEach(k -> Optional.ofNullable(this.duplex.get(k)).ifPresent(rw -> rw.rx.setDirty()));
   }

   public NetworkHandler.Registry buildRegistry(NetworkKey key) {
      return new NetworkHandler.Registry(key);
   }

   public void syncToServer(NetworkKey... key) {
      this.syncDuplex(PacketDistributor.SERVER.noArg(), key);
   }

   public void dispatchPacket(PacketTarget target, CompoundTag tag) {
      if (this.delegate.m_58904_() != null) {
         if (!this.delegate.m_58904_().f_46443_) {
            SyncBlockEntityClientPacket p = new SyncBlockEntityClientPacket(this.delegate.m_58899_(), tag);
            ControlCraftPackets.getChannel().send(target, p);
         }

         if (this.delegate.m_58904_().f_46443_) {
            SyncBlockEntityServerPacket p = new SyncBlockEntityServerPacket(this.delegate.m_58899_(), tag);
            ControlCraftPackets.getChannel().sendToServer(p);
         }
      }
   }

   private void warnIfNeeded(SimplePacketBase packetBase) {
      FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
      packetBase.write(buf);
      if (buf.writerIndex() > 524288) {
         ControlCraft.LOGGER.warn("This Packet May Be Too Big, send by: {}, at {}", this.delegate.getClass().getSimpleName(), this.delegate.m_58899_());
      }
   }

   public void dispatchChannel(PacketTarget target, boolean isSimplex, NetworkKey... key) {
      if (isSimplex) {
         this.syncSimplex(target, key);
      } else {
         this.syncDuplex(target, key);
      }
   }

   public void syncSimplex(PacketTarget target, NetworkKey... key) {
      if (this.delegate.m_58904_() != null && key.length != 0) {
         CompoundTag syncTag = new CompoundTag();
         Arrays.asList(key)
            .forEach(
               k -> Optional.ofNullable(this.simplex.get(k))
                     .map(rw -> rw.send(this.delegate.m_58904_().f_46443_))
                     .ifPresent(t -> syncTag.m_128365_(k.m_7912_(), t))
            );
         CompoundTag tag = new CompoundTag();
         tag.m_128365_("simplex", syncTag);
         this.dispatchPacket(target, tag);
      }
   }

   public void syncDuplex(PacketTarget target, NetworkKey... key) {
      if (this.delegate.m_58904_() != null && key.length != 0) {
         CompoundTag portTag = new CompoundTag();
         Arrays.asList(key)
            .forEach(
               k -> Optional.ofNullable(this.duplex.get(k))
                     .map(rw -> rw.send(this.delegate.m_58904_().f_46443_))
                     .ifPresent(t -> portTag.m_128365_(k.m_7912_(), t))
            );
         CompoundTag tag = new CompoundTag();
         tag.m_128365_("duplex", portTag);
         this.dispatchPacket(target, tag);
      }
   }

   public void receiveSync(CompoundTag tag, Player sender) {
      if (this.delegate.m_58904_() != null) {
         CompoundTag duplexTag = tag.m_128469_("duplex");
         CompoundTag simplexTag = tag.m_128469_("simplex");
         if (!duplexTag.m_128456_()) {
            this.duplex.forEach((k, sidePort) -> {
               if (duplexTag.m_128441_(k.m_7912_())) {
                  if (this.checkPermission(k, sender)) {
                     sidePort.dispatch(duplexTag.m_128469_(k.m_7912_()), this.delegate.m_58904_().f_46443_);
                  }
               }
            });
         }

         if (!simplexTag.m_128456_()) {
            this.simplex.forEach((k, sidePort) -> {
               if (simplexTag.m_128441_(k.m_7912_())) {
                  sidePort.dispatch(simplexTag.m_128469_(k.m_7912_()), this.delegate.m_58904_().f_46443_);
               }
            });
         }

         if (this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
            this.delegate.m_6596_();
         }
      }
   }

   public boolean checkPermission(NetworkKey key, Player player) {
      return this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_
         ? Optional.ofNullable(this.delegate.m_58904_().m_7654_())
            .map(s -> s.m_129944_(player.m_36316_()))
            .map(p -> p >= key.permissionLevel())
            .orElseGet(() -> false)
         : true;
   }

   public void onInit() {
      this.syncForNear(true, this.simplex.keySet().toArray(new NetworkKey[0]));
   }

   public void onRead(CompoundTag compound, boolean clientPacket) {
      if (!clientPacket) {
         CompoundTag saveloads = compound.m_128469_("saveloads");
         this.saveLoads.forEach((k, sidePort) -> {
            if (saveloads.m_128441_(k.m_7912_())) {
               try {
                  sidePort.dispatch(saveloads.m_128469_(k.m_7912_()), false);
               } catch (Exception var4) {
                  ControlCraft.LOGGER.warn("Failed to read save load for key {}: {}", k.m_7912_(), var4.getMessage());
               }
            }
         });
      }
   }

   public void onWrite(CompoundTag compound, boolean clientPacket) {
      if (!clientPacket) {
         CompoundTag saveloads = new CompoundTag();
         this.saveLoads.forEach((k, sidePort) -> {
            try {
               saveloads.m_128365_(k.m_7912_(), sidePort.send(false));
            } catch (Exception var4) {
               ControlCraft.LOGGER.warn("Failed to write save load for key {}: {}", k.m_7912_(), var4.getMessage());
            }
         });
         compound.m_128365_("saveloads", saveloads);
      }
   }

   private void registerAsymmetric(NetworkKey key, Slot<CompoundTag> server, ClientBuffer<?> client) {
      this.duplex.put(key, new NetworkHandler.AsymmetricPort(client, server));
   }

   private void registerSaveLoads(NetworkKey key, Slot<CompoundTag> server) {
      this.saveLoads.put(key, new NetworkHandler.SymmetricPort(server));
   }

   private void registerSync(NetworkKey key, Slot<CompoundTag> server) {
      this.simplex.put(key, new NetworkHandler.SymmetricPort(server));
   }

   public static class AsymmetricPort implements NetworkHandler.SidePort {
      ClientBuffer<?> rx;
      Slot<CompoundTag> tx;

      public AsymmetricPort(ClientBuffer<?> rx, Slot<CompoundTag> tx) {
         this.rx = rx;
         this.tx = tx;
      }

      @Override
      public Slot<CompoundTag> client() {
         return (Slot<CompoundTag>)this.rx;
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

      public NetworkHandler.Registry withBasic(Slot<CompoundTag> server) {
         this.server = server;
         return this;
      }

      public NetworkHandler.Registry withClient(ClientBuffer<?> client) {
         this.dispatchToBuffer = true;
         this.client = client;
         return this;
      }

      public NetworkHandler.Registry dispatchToSync() {
         this.dispatchToSync = true;
         return this;
      }

      public NetworkHandler.Registry runtimeOnly() {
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

   public interface SidePort {
      Slot<CompoundTag> client();

      Slot<CompoundTag> server();

      default void dispatch(CompoundTag tag, boolean isClientside) {
         if (isClientside) {
            this.client().set(tag);
         } else {
            this.server().set(tag);
         }
      }

      default CompoundTag send(boolean isClientside) {
         return isClientside ? this.client().get() : this.server().get();
      }
   }

   public static class SymmetricPort implements NetworkHandler.SidePort {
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
}
