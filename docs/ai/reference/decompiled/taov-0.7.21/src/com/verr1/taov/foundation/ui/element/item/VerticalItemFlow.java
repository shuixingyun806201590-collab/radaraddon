package com.verr1.taov.foundation.ui.element.item;

import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.content.gui.layouts.SwitchableTabListener;
import com.verr1.controlcraft.content.gui.layouts.VerticalFlow;
import com.verr1.controlcraft.content.gui.layouts.api.TabListener.Message;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class VerticalItemFlow extends VerticalFlow {
   private List<ItemNetworkKey<?>> itemNetworkKeys;

   protected VerticalItemFlow(List<ItemNetworkKey<?>> keys, List<? extends NetworkUIPort<?>> entries, List<SwitchableTabListener> listeners) {
      super(BlockPos.f_121853_, List.of(), entries, listeners);
      this.itemNetworkKeys = keys;
   }

   public void syncUI() {
      Minecraft mc = Minecraft.m_91087_();
      Player p = mc.f_91074_;
      if (p != null) {
         ItemStack stack = p.m_21120_(InteractionHand.MAIN_HAND);
         if (stack.m_41720_() instanceof INetworkItem networkItem) {
            networkItem.sendRequest(stack, this.itemNetworkKeys);
            AtomicInteger row = new AtomicInteger();
            this.entries.forEach(port -> {
               this.verticalLayout.m_264188_(port.layout(), row.getAndIncrement(), 0, 1, 2);
               port.setParent(this);
            });
            this.redoLayout();
            ConditionExecutable task = new com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable.builder(() -> this.entries.forEach(v -> {
                     v.readToLayout();
                     v.onMessage(Message.POST_READ);
                  }))
               .withCondition(() -> !networkItem.isAnyDirty(stack, this.itemNetworkKeys))
               .withExpirationTicks(40)
               .withOrElse(() -> p.m_213846_(Component.m_237113_("Item Data Failed To Synced " + debug_init_id)))
               .build();
            ControlCraftClient.CLIENT_EXECUTOR.execute(task);
         }
      }
   }

   public void apply() {
      Minecraft mc = Minecraft.m_91087_();
      Player p = mc.f_91074_;
      if (p != null) {
         ItemStack stack = p.m_21120_(InteractionHand.MAIN_HAND);
         if (stack.m_41720_() instanceof INetworkItem networkItem) {
            this.entries.forEach(pe -> pe.onMessage(Message.PRE_APPLY));
            this.entries.forEach(NetworkUIPort::writeFromLayout);
            networkItem.sendToServer(stack, this.itemNetworkKeys);
            this.entries.forEach(pe -> pe.onMessage(Message.POST_APPLY));
         }
      }
   }

   public static class builder {
      List<NetworkUIPort<?>> ports = new ArrayList<>();
      List<ItemNetworkKey<?>> keys = new ArrayList<>();
      List<SwitchableTabListener> listeners = new ArrayList<>();

      public VerticalItemFlow build() {
         return new VerticalItemFlow(this.keys, this.ports, this.listeners);
      }

      public VerticalItemFlow.builder withPreDoLayout(final Runnable postDoLayout) {
         return this.withListener(new SwitchableTabListener() {
            public void onDoLayout() {
               postDoLayout.run();
            }
         });
      }

      public VerticalItemFlow.builder withListener(SwitchableTabListener listener) {
         this.listeners.add(listener);
         return this;
      }

      public VerticalItemFlow.builder withKeys(ItemNetworkKey<?>... key) {
         this.keys.addAll(Arrays.asList(key));
         return this;
      }

      public VerticalItemFlow.builder withPorts(NetworkUIPort<?>... key) {
         this.ports.addAll(Arrays.asList(key));
         return this;
      }
   }
}
