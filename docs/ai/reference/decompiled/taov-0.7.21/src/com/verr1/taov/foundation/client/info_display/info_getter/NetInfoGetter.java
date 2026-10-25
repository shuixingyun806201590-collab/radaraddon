package com.verr1.taov.foundation.client.info_display.info_getter;

import com.verr1.taov.foundation.client.info_display.InfoProvider;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.client_display.DisplayInfoRequest;
import com.verr1.taov.workers.TimeCache;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface NetInfoGetter<T extends BlockEntity> {
   Map<BlockPos, NetInfoGetter.Entry> CLIENT_CACHE = new HashMap<>();
   Set<NetInfoGetter<?>> REGISTRY = new HashSet<>();

   static float computeIfAbsent(BlockPos position) {
      return computeIfAbsentEntry(position).value;
   }

   static NetInfoGetter.Entry computeIfAbsentEntry(BlockPos position) {
      return CLIENT_CACHE.computeIfAbsent(position, $ -> new NetInfoGetter.Entry(0.0F, -1.0F));
   }

   static NetInfoGetter.Entry requestAndGetEntry(BlockPos position) {
      if (!CLIENT_CACHE.containsKey(position) || (double)(TimeCache.time() - computeIfAbsentEntry(position).timeStamp) > 250.0) {
         request(position);
      }

      return computeIfAbsentEntry(position);
   }

   static float requestAndGet(BlockPos position) {
      return requestAndGetEntry(position).value;
   }

   static float requestAndGetSecond(BlockPos position) {
      return requestAndGetEntry(position).value2;
   }

   static void request(BlockPos position) {
      DisplayInfoRequest p = new DisplayInfoRequest(position);
      TaovNetworks.CHANNEL.sendToServer(p);
   }

   static void receive(BlockPos position, Float v, Float v2) {
      CLIENT_CACHE.put(position, new NetInfoGetter.Entry(v, v2));
   }

   float get(T var1);

   default float getSecond(T blockEntity) {
      return -1.0F;
   }

   static boolean registered(BlockEntity block) {
      return REGISTRY.stream().anyMatch(p -> p.canProcess(block));
   }

   default boolean canProcess(BlockEntity be) {
      return this.clazz().isAssignableFrom(be.getClass());
   }

   Class<T> clazz();

   default float castGet(BlockEntity blockEntity) {
      return this.clazz().isAssignableFrom(blockEntity.getClass()) ? this.get((T)blockEntity) : 0.0F;
   }

   default float castGetSecond(BlockEntity blockEntity) {
      return this.clazz().isAssignableFrom(blockEntity.getClass()) ? this.getSecond((T)blockEntity) : -1.0F;
   }

   static float autoGet(BlockEntity blockEntity) {
      NetInfoGetter<?> provider = REGISTRY.stream().filter(p -> p.canProcess(blockEntity)).findAny().orElse(null);
      return provider == null ? generic(blockEntity) : provider.castGet(blockEntity);
   }

   static float autoGetSecond(BlockEntity blockEntity) {
      NetInfoGetter<?> provider = REGISTRY.stream().filter(p -> p.canProcess(blockEntity)).findAny().orElse(null);
      return provider == null ? genericSecond(blockEntity) : provider.castGetSecond(blockEntity);
   }

   static float generic(BlockEntity blockEntity) {
      return blockEntity instanceof InfoProvider info ? info.getProgress() : 0.0F;
   }

   static float genericSecond(BlockEntity blockEntity) {
      return blockEntity instanceof InfoProvider info ? info.getSecondProgress() : -1.0F;
   }

   static void register() {
      REGISTRY.add(new FixedCannonMountInfoGetter());
      REGISTRY.add(new CannonMountReloadGetter());
      REGISTRY.add(new HelmCooldownGetter());
   }

   public static class Entry {
      float value;
      float value2;
      long timeStamp;

      public Entry(float value, float value2) {
         this.value = value;
         this.value2 = value2;
         this.timeStamp = TimeCache.time();
      }

      public float value() {
         return this.value;
      }

      public float value2() {
         return this.value2;
      }
   }
}
