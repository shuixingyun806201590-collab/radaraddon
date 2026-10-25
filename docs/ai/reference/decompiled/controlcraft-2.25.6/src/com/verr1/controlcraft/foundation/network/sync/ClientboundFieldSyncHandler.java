package com.verr1.controlcraft.foundation.network.sync;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.packets.specific.ClientboundFieldSyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.RequestClientboundFieldSyncPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.PacketDistributor.PacketTarget;
import net.minecraftforge.network.PacketDistributor.TargetPoint;

public class ClientboundFieldSyncHandler {
   private static final int AUTO_SYNC_INTERVAL = 100;
   private final SmartBlockEntity delegate;
   private final Map<NetworkKey, ClientboundFieldSyncHandler.Entry<?>> entriesByKey = new LinkedHashMap<>();
   private final Map<Integer, ClientboundFieldSyncHandler.Entry<?>> entriesById = new HashMap<>();
   private final AtomicReference<Set<NetworkKey>> queuedKeys = new AtomicReference<>(ConcurrentHashMap.newKeySet());
   private int autoSyncCooldown = 100;

   public ClientboundFieldSyncHandler(SmartBlockEntity delegate) {
      this.delegate = delegate;
   }

   public <T> ClientboundFieldSyncHandler.Registry<T> buildRegistry(NetworkKey key, BufCodec<T> codec) {
      return new ClientboundFieldSyncHandler.Registry<>(key, codec);
   }

   public void initializeServer() {
      if (!this.entriesByKey.isEmpty() && this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
         this.syncForNear(this.entriesByKey.keySet());
      }
   }

   public void tickServer() {
      if (!this.entriesByKey.isEmpty() && this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
         if (--this.autoSyncCooldown <= 0) {
            this.autoSyncCooldown = 100;
            this.queueAll();
         }

         this.flushQueued();
      }
   }

   public void queue(NetworkKey... keys) {
      if (this.delegate.m_58904_() == null || !this.delegate.m_58904_().f_46443_) {
         Set<NetworkKey> pending = this.queuedKeys.get();

         for (NetworkKey key : keys) {
            if (this.entriesByKey.containsKey(key)) {
               pending.add(key);
            }
         }
      }
   }

   public void queueAll() {
      if (!this.entriesByKey.isEmpty()) {
         this.queue(this.entriesByKey.keySet().toArray(NetworkKey[]::new));
      }
   }

   public void request(NetworkKey... keys) {
      if (this.delegate.m_58904_() != null && this.delegate.m_58904_().f_46443_) {
         List<NetworkKey> requested = this.resolveRequestedKeys(keys);
         if (!requested.isEmpty()) {
            ControlCraftPackets.getChannel().sendToServer(new RequestClientboundFieldSyncPacket(this.delegate.m_58899_(), requested));
         }
      }
   }

   public void receiveRequest(List<NetworkKey> keys, ServerPlayer player) {
      if (this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_) {
         List<ClientboundFieldSyncHandler.Entry<?>> entries = this.resolveEntries(keys);
         if (!entries.isEmpty()) {
            this.dispatch(PacketDistributor.PLAYER.with(() -> player), entries);
         }
      }
   }

   public void receiveSync(byte[] payload) {
      FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));

      try {
         int size = buffer.m_130242_();

         for (int i = 0; i < size && buffer.isReadable(); i++) {
            int fieldId = buffer.m_130242_();
            int fieldSize = buffer.m_130242_();
            if (!buffer.isReadable(fieldSize)) {
               break;
            }

            FriendlyByteBuf fieldBuffer = new FriendlyByteBuf(buffer.readSlice(fieldSize));
            ClientboundFieldSyncHandler.Entry<?> entry = this.entriesById.get(fieldId);
            if (entry != null) {
               try {
                  entry.apply(fieldBuffer);
               } catch (Exception var13) {
                  ControlCraft.LOGGER
                     .warn(
                        "Failed to apply synced field {} for {} at {}: {}",
                        new Object[]{entry.key.m_7912_(), this.delegate.getClass().getSimpleName(), this.delegate.m_58899_(), var13.getMessage()}
                     );
               }
            }
         }
      } finally {
         buffer.release();
      }
   }

   private void flushQueued() {
      Set<NetworkKey> pending = (Set<NetworkKey>)this.queuedKeys.getAndSet(ConcurrentHashMap.newKeySet());
      if (!pending.isEmpty()) {
         List<ClientboundFieldSyncHandler.Entry<?>> entries = this.resolveEntries(pending);
         if (!entries.isEmpty()) {
            this.dispatch(PacketDistributor.ALL.noArg(), entries);
         }
      }
   }

   private void syncForNear(Collection<NetworkKey> keys) {
      if (this.delegate.m_58904_() != null) {
         List<ClientboundFieldSyncHandler.Entry<?>> entries = this.resolveEntries(keys);
         if (!entries.isEmpty()) {
            BlockPos pos = this.delegate.m_58899_();
            this.dispatch(
               PacketDistributor.NEAR
                  .with(
                     () -> new TargetPoint((double)pos.m_123341_(), (double)pos.m_123342_(), (double)pos.m_123343_(), 64.0, this.delegate.m_58904_().m_46472_())
                  ),
               entries
            );
         }
      }
   }

   private void dispatch(PacketTarget target, List<ClientboundFieldSyncHandler.Entry<?>> entries) {
      if (this.delegate.m_58904_() != null && !this.delegate.m_58904_().f_46443_ && !entries.isEmpty()) {
         ControlCraftPackets.getChannel().send(target, new ClientboundFieldSyncPacket(this.delegate.m_58899_(), this.encode(entries)));
      }
   }

   private byte[] encode(List<ClientboundFieldSyncHandler.Entry<?>> entries) {
      FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

      byte[] var19;
      try {
         buffer.m_130130_(entries.size());

         for (ClientboundFieldSyncHandler.Entry<?> entry : entries) {
            FriendlyByteBuf fieldBuffer = new FriendlyByteBuf(Unpooled.buffer());

            try {
               entry.encode(fieldBuffer);
               buffer.m_130130_(entry.id);
               buffer.m_130130_(fieldBuffer.readableBytes());
               buffer.writeBytes(fieldBuffer, fieldBuffer.readerIndex(), fieldBuffer.readableBytes());
            } catch (Exception var15) {
               ControlCraft.LOGGER
                  .warn(
                     "Failed to encode synced field {} for {} at {}: {}",
                     new Object[]{entry.key.m_7912_(), this.delegate.getClass().getSimpleName(), this.delegate.m_58899_(), var15.getMessage()}
                  );
            } finally {
               fieldBuffer.release();
            }
         }

         byte[] payload = new byte[buffer.readableBytes()];
         buffer.getBytes(buffer.readerIndex(), payload);
         var19 = payload;
      } finally {
         buffer.release();
      }

      return var19;
   }

   private List<NetworkKey> resolveRequestedKeys(NetworkKey... keys) {
      if (keys != null && keys.length != 0) {
         List<NetworkKey> requested = new ArrayList<>();

         for (NetworkKey key : keys) {
            if (this.entriesByKey.containsKey(key)) {
               requested.add(key);
            }
         }

         return requested;
      } else {
         return new ArrayList<>(this.entriesByKey.keySet());
      }
   }

   private List<ClientboundFieldSyncHandler.Entry<?>> resolveEntries(Collection<NetworkKey> keys) {
      Collection<NetworkKey> requestedKeys = (Collection<NetworkKey>)(keys != null && !keys.isEmpty() ? keys : this.entriesByKey.keySet());
      List<ClientboundFieldSyncHandler.Entry<?>> entries = new ArrayList<>();

      for (NetworkKey key : requestedKeys) {
         ClientboundFieldSyncHandler.Entry<?> entry = this.entriesByKey.get(key);
         if (entry != null) {
            entries.add(entry);
         }
      }

      entries.sort(Comparator.comparingInt(entryx -> entryx.id));
      return entries;
   }

   private <T> void register(ClientboundFieldSyncHandler.Registry<T> registry) {
      if (this.entriesByKey.containsKey(registry.key)) {
         throw new IllegalStateException("Duplicate clientbound field key: " + registry.key.m_7912_());
      } else {
         int id = this.entriesByKey.size();
         ClientboundFieldSyncHandler.Entry<T> entry = new ClientboundFieldSyncHandler.Entry<>(
            id,
            registry.key,
            registry.codec,
            Objects.requireNonNull(registry.serverGetter, "Server getter is required."),
            registry.clientApplier == null ? value -> {
            } : registry.clientApplier
         );
         this.entriesByKey.put(registry.key, entry);
         this.entriesById.put(id, entry);
      }
   }

   private static class Entry<T> {
      private final int id;
      private final NetworkKey key;
      private final BufCodec<T> codec;
      private final Supplier<T> serverGetter;
      private final Consumer<T> clientApplier;

      private Entry(int id, NetworkKey key, BufCodec<T> codec, Supplier<T> serverGetter, Consumer<T> clientApplier) {
         this.id = id;
         this.key = key;
         this.codec = codec;
         this.serverGetter = serverGetter;
         this.clientApplier = clientApplier;
      }

      private void encode(FriendlyByteBuf buffer) {
         this.codec.encode(buffer, this.serverGetter.get());
      }

      private void apply(FriendlyByteBuf buffer) {
         this.clientApplier.accept(this.codec.decode(buffer));
      }
   }

   public class Registry<T> {
      private final NetworkKey key;
      private final BufCodec<T> codec;
      private Supplier<T> serverGetter;
      private Consumer<T> clientApplier;

      private Registry(NetworkKey key, BufCodec<T> codec) {
         this.key = key;
         this.codec = codec;
      }

      public ClientboundFieldSyncHandler.Registry<T> withServerGetter(Supplier<T> serverGetter) {
         this.serverGetter = serverGetter;
         return this;
      }

      public ClientboundFieldSyncHandler.Registry<T> withClientApplier(Consumer<T> clientApplier) {
         this.clientApplier = clientApplier;
         return this;
      }

      public void register() {
         ClientboundFieldSyncHandler.this.register(this);
      }
   }
}
