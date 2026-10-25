package com.verr1.taov.foundation.ui.element.item.v1;

import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.taov.foundation.ui.element.item.ItemLayoutFactory;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;

public abstract class TypedItemUIPort<T> extends NetworkUIPort<T> {
   private final ItemNetworkKey<T> key;
   private final T defaultValue;

   public TypedItemUIPort(ItemNetworkKey<T> key, T defaultValue) {
      this.key = key;
      this.defaultValue = defaultValue;
   }

   protected void consume(T t) {
      ItemLayoutFactory.writeToItem(t, this.key);
   }

   protected T provide() {
      return ItemLayoutFactory.readFromItem(this.key, this.defaultValue);
   }

   public ItemNetworkKey<T> key() {
      return this.key;
   }
}
