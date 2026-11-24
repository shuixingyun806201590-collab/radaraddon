package com.verr1.taov.network.synchronizer;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.packets.item_sync.ItemSyncRequestPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToClientPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToServerPacket;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public interface INetworkItem {
   String TAG_KEY = "tni";
   String TAG_FLAG = "tnf";

   default void receiveAtServer(ItemStack stack, ServerPlayer sender, CompoundTag data) {
      CompoundTag tag = this.mainTag(stack);
      Collection<String> modifiable = this.modifiableKeys(stack);
      Map<String, CompoundTag> unpacked = this.unpack(data);

      for (Entry<String, CompoundTag> e : unpacked.entrySet()) {
         if (modifiable.contains(e.getKey())) {
            tag.m_128365_(e.getKey(), (Tag)e.getValue());
         }
      }
   }

   default void receiveAtClient(ItemStack stack, CompoundTag data) {
      CompoundTag tag = this.mainTag(stack);
      Map<String, CompoundTag> unpacked = this.unpack(data);

      for (Entry<String, CompoundTag> e : unpacked.entrySet()) {
         tag.m_128365_(e.getKey(), (Tag)e.getValue());
      }

      this.setDirty(stack, unpacked.keySet(), false);
   }

   default void sendRequest(ItemStack stack, Collection<ItemNetworkKey<?>> requestKeys) {
      this.sendRequestKey(stack, requestKeys.stream().map(ItemNetworkKey::tagKey).toList());
   }

   default void sendRequestKey(ItemStack stack, List<String> requestKeys) {
      this.setDirty(stack, requestKeys, true);
      TaovNetworks.CHANNEL.sendToServer(new ItemSyncRequestPacket(requestKeys));
   }

   default void receiveRequest(ItemStack stack, ServerPlayer player, Collection<String> requestKeys) {
      CompoundTag tag = this.pack(stack, requestKeys);
      TaovNetworks.sendToPlayer(new ItemSyncToClientPacket(tag), player);
   }

   default void sendToServer(ItemStack stack, Collection<ItemNetworkKey<?>> keys) {
      this.sendToServerKey(stack, keys.stream().map(ItemNetworkKey::tagKey).toList());
   }

   default void sendToServerKey(ItemStack stack, Collection<String> keys) {
      CompoundTag tag = this.pack(stack, keys);
      TaovNetworks.CHANNEL.sendToServer(new ItemSyncToServerPacket(tag));
   }

   @NotNull
   default <T> T get(ItemStack stack, ItemNetworkKey<T> key) {
      CompoundTag tag = this.mainTag(stack);
      return (T)key.serializer().deserialize(tag.m_128469_(key.tagKey()));
   }

   default <T> void set(ItemStack stack, ItemNetworkKey<T> key, T val) {
      CompoundTag tag = this.mainTag(stack);
      tag.m_128365_(key.tagKey(), key.serializer().serialize(val));
   }

   default CompoundTag pack(ItemStack stack, Collection<String> keys) {
      CompoundTag tag = this.mainTag(stack);
      Collection<String> modifiable = this.modifiableKeys(stack);
      CompoundTag packaged = new CompoundTag();

      for (String key : modifiable) {
         if (keys.contains(key)) {
            packaged.m_128365_(key, tag.m_128469_(key));
         }
      }

      return packaged;
   }

   default Map<String, CompoundTag> unpack(CompoundTag tag) {
      return tag.m_128431_().stream().collect(Collectors.toMap(key -> (String)key, tag::m_128469_));
   }

   default CompoundTag mainTag(ItemStack stack) {
      CompoundTag allTag = stack.m_41784_();
      if (allTag.m_128441_("tni")) {
         return allTag.m_128469_("tni");
      } else {
         CompoundTag added = new CompoundTag();
         allTag.m_128365_("tni", added);
         return added;
      }
   }

   default CompoundTag flagTag(ItemStack stack) {
      CompoundTag allTag = stack.m_41784_();
      if (allTag.m_128441_("tnf")) {
         return allTag.m_128469_("tnf");
      } else {
         CompoundTag added = new CompoundTag();
         allTag.m_128365_("tnf", added);
         return added;
      }
   }

   default boolean isAnyDirty(ItemStack stack, Collection<ItemNetworkKey<?>> keys) {
      CompoundTag flagTag = this.flagTag(stack);

      for (ItemNetworkKey<?> key : keys) {
         if (flagTag.m_128471_(key.tagKey())) {
            return true;
         }
      }

      return false;
   }

   default void setDirty(ItemStack stack, Collection<String> keys, boolean isDirty) {
      CompoundTag flagTag = this.flagTag(stack);

      for (String key : keys) {
         flagTag.m_128379_(key, isDirty);
      }
   }

   default Collection<String> modifiableKeys(ItemStack stack) {
      return this.modifiableNetworkKeys(stack).stream().map(ItemNetworkKey::tagKey).toList();
   }

   Collection<ItemNetworkKey<?>> modifiableNetworkKeys(ItemStack var1);
}
