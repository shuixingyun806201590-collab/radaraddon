package com.verr1.controlcraft.content.gui.layouts.api;

import java.util.Collection;
import net.minecraft.client.gui.components.AbstractWidget;

public interface TabListener {
   default void onActivatedTab() {
   }

   default void onRemovedTab() {
   }

   default void onScreenTick() {
   }

   default void onMessage(TabListener.Message msg) {
   }

   default void onAddRenderable(Collection<AbstractWidget> toAdd) {
   }

   default void onClose() {
   }

   public static record Message(String message) {
      public static TabListener.Message PRE_APPLY = new TabListener.Message("pre_apply");
      public static TabListener.Message POST_APPLY = new TabListener.Message("post_apply");
      public static TabListener.Message POST_DO_LAYOUT = new TabListener.Message("post_do_layout");
      public static TabListener.Message POST_READ = new TabListener.Message("post_READ");

      @Override
      public boolean equals(Object o) {
         return o instanceof TabListener.Message m ? m.message.equals(this.message) : false;
      }
   }
}
