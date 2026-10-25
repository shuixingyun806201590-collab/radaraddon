package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PeripheralNetwork {
   private final ConcurrentHashMap<WorldBlockPos, PeripheralNetwork.PeripheralKey> p2k = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<PeripheralNetwork.PeripheralKey, WorldBlockPos> k2p = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<WorldBlockPos, Integer> lives = new ConcurrentHashMap<>();
   static int TICKS_BEFORE_EXPIRED = 10;

   public void forceOnline(@NotNull PeripheralNetwork.PeripheralKey key, @NotNull WorldBlockPos pos) {
      if (!key.equals(PeripheralNetwork.PeripheralKey.NULL)) {
         this.offline(key);
         this.offline(pos);
         this.onlineUnchecked(key, pos);
         this.activate(pos);
      }
   }

   private void offlineUnchecked(@NotNull PeripheralNetwork.PeripheralKey key, @NotNull WorldBlockPos pos) {
      this.p2k.remove(pos);
      this.k2p.remove(key);
   }

   private void onlineUnchecked(@NotNull PeripheralNetwork.PeripheralKey key, @NotNull WorldBlockPos pos) {
      this.p2k.put(pos, key);
      this.k2p.put(key, pos);
   }

   public void offline(@NotNull PeripheralNetwork.PeripheralKey key) {
      Optional.ofNullable(this.k2p.get(key)).ifPresent(pos -> this.offlineUnchecked(key, pos));
   }

   public void offline(@NotNull WorldBlockPos pos) {
      Optional.ofNullable(this.p2k.get(pos)).ifPresent(key -> this.offlineUnchecked(key, pos));
   }

   public void softOnline(@NotNull PeripheralNetwork.PeripheralKey key, @NotNull WorldBlockPos pos) {
      if (!this.k2p.containsKey(key) || this.k2p.get(key).equals(pos)) {
         this.forceOnline(key, pos);
      }
   }

   public void activate(@NotNull WorldBlockPos pos) {
      if (this.p2k.containsKey(pos)) {
         this.lives.put(pos, TICKS_BEFORE_EXPIRED);
      }
   }

   public void tick() {
      this.lives.forEach((k, v) -> {
         if (v < 0) {
            this.offline(k);
         }
      });
      this.lives.entrySet().removeIf(e -> e.getValue() < 0);
      this.lives.entrySet().forEach(e -> e.setValue(e.getValue() - 1));
   }

   public boolean isRegistered(PeripheralNetwork.PeripheralKey key) {
      return this.k2p.containsKey(key);
   }

   public boolean isRegistered(WorldBlockPos pos) {
      return this.p2k.containsKey(pos);
   }

   public void free(PeripheralNetwork.PeripheralKey key) {
      if (this.isRegistered(key)) {
         WorldBlockPos pos = this.k2p.get(key);
         BlockEntityGetter.INSTANCE.getBlockEntityAt(pos.globalPos(), PeripheralInterfaceBlockEntity.class).ifPresent(p -> {
            p.setForced(false);
            p.offline();
         });
      }
   }

   @NotNull
   public PeripheralNetwork.PeripheralKey valid(WorldBlockPos pos) {
      return this.p2k.getOrDefault(pos, PeripheralNetwork.PeripheralKey.NULL);
   }

   @Nullable
   public WorldBlockPos valid(PeripheralNetwork.PeripheralKey key) {
      return this.k2p.getOrDefault(key, null);
   }

   public static record PeripheralKey(Long protocol, String name) {
      public static PeripheralNetwork.PeripheralKey NULL = new PeripheralNetwork.PeripheralKey(0L, "null");

      @Override
      public int hashCode() {
         return Long.hashCode(this.protocol);
      }

      public CompoundTag serialize() {
         return CompoundTagBuilder.create()
            .withCompound("name", SerializeUtils.STRING.serialize(this.name))
            .withCompound("protocol", SerializeUtils.LONG.serialize(this.protocol))
            .build();
      }

      @NotNull
      public static PeripheralNetwork.PeripheralKey deserialize(@NotNull CompoundTag tag) {
         if (tag.m_128441_("name") && tag.m_128441_("protocol")) {
            String name = SerializeUtils.STRING.deserialize(tag.m_128469_("name"));
            long protocol = SerializeUtils.LONG.deserialize(tag.m_128469_("protocol"));
            return new PeripheralNetwork.PeripheralKey(protocol, name);
         } else {
            return NULL;
         }
      }
   }
}
