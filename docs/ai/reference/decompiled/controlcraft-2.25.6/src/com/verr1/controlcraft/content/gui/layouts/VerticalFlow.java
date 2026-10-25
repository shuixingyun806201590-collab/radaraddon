package com.verr1.controlcraft.content.gui.layouts;

import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.api.SwitchableTab;
import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import com.verr1.controlcraft.content.gui.layouts.element.MultipleTypedUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.api.operatable.Executable;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

public class VerticalFlow implements SwitchableTab {
   protected final GridLayout verticalLayout = new GridLayout();
   protected final List<NetworkKey> map;
   protected final List<? extends NetworkUIPort<?>> entries;
   protected final BlockPos boundBlockEntityPos;
   protected final List<SwitchableTabListener> listeners;
   protected Component title;
   public static int debug_init_id = 0;

   protected VerticalFlow(BlockPos boundPos, List<NetworkKey> keys, List<? extends NetworkUIPort<?>> entries, List<SwitchableTabListener> listeners) {
      this.boundBlockEntityPos = boundPos;
      this.entries = entries;
      this.map = keys;
      this.listeners = listeners;
   }

   @Override
   public void onScreenInit() {
      this.entries.forEach(NetworkUIPort::onScreenInit);
      this.syncUI();
   }

   @Override
   public void syncUI() {
      Minecraft mc = Minecraft.m_91087_();
      Player p = mc.f_91074_;
      if (p != null) {
         this.boundBlockEntity()
            .ifPresentOrElse(
               be -> {
                  NetworkKey[] keys = this.map.toArray(NetworkKey[]::new);
                  be.handler().request(keys);
                  be.handler().setDirty(keys);
                  AtomicInteger row = new AtomicInteger();
                  this.entries.forEach(port -> {
                     this.verticalLayout.m_264188_(port.layout(), row.getAndIncrement(), 0, 1, 2);
                     port.setParent(this);
                  });
                  this.redoLayout();
                  debug_init_id++;
                  ConditionExecutable task = new ConditionExecutable.builder(() -> this.entries.forEach(v -> {
                           v.readToLayout();
                           v.onMessage(TabListener.Message.POST_READ);
                        }))
                     .withCondition(() -> !be.handler().isAnyDirty(keys))
                     .withExpirationTicks(40)
                     .withOrElse(() -> p.m_213846_(Component.m_237113_("Block Entity Data Failed To Synced " + debug_init_id)))
                     .build();
                  ControlCraftClient.CLIENT_EXECUTOR.execute((Executable)task);
               },
               () -> p.m_213846_(Component.m_237113_("Block Entity Not Found !!!"))
            );
      }
   }

   public void redoLayout() {
      this.listeners.forEach(SwitchableTabListener::onDoLayout);
      this.verticalLayout.m_267750_(4);
      this.verticalLayout.m_264036_();
   }

   @Override
   public void onActivatedTab() {
      this.entries.forEach(NetworkUIPort::onActivatedTab);
   }

   @Override
   public void onRemovedTab() {
      this.entries.forEach(NetworkUIPort::onRemovedTab);
   }

   @Override
   public void onScreenTick() {
      this.entries.forEach(TabListener::onScreenTick);
   }

   @Override
   public void onAddRenderable(Collection<AbstractWidget> toAdd) {
      this.entries.forEach(p -> p.onAddRenderable(toAdd));
   }

   @Override
   public void onMessage(TabListener.Message msg) {
      this.entries.forEach(p -> p.onMessage(msg));
   }

   private void traverse(LayoutElement root, BiConsumer<VerticalFlow.WidgetContext, LayoutElement> consumer, VerticalFlow.Context context) {
      consumer.accept(new VerticalFlow.WidgetContext(context.layer, root.getClass()), root);
      if (root instanceof Layout l) {
         l.m_264090_(c -> this.traverse(c, consumer, context.addLayer()));
      }
   }

   public void traverseAllChildWidget(BiConsumer<VerticalFlow.WidgetContext, LayoutElement> consumer) {
      this.traverse(this.verticalLayout, consumer, new VerticalFlow.Context());
   }

   @Override
   public void apply() {
      this.boundBlockEntity().ifPresent(be -> {
         this.entries.forEach(p -> p.onMessage(TabListener.Message.PRE_APPLY));
         NetworkKey[] keys = this.map.toArray(NetworkKey[]::new);
         this.entries.forEach(NetworkUIPort::writeFromLayout);
         be.handler().syncToServer(keys);
         this.entries.forEach(p -> p.onMessage(TabListener.Message.POST_APPLY));
      });
   }

   private Optional<INetworkHandle> boundBlockEntity() {
      return GenericUIFactory.boundBlockEntity(this.boundBlockEntityPos, INetworkHandle.class);
   }

   @NotNull
   public Component m_267600_() {
      return this.title;
   }

   public VerticalFlow withTitle(Component title) {
      this.title = title;
      return this;
   }

   public void m_267609_(@NotNull Consumer<AbstractWidget> consumer) {
      this.traverseAllChildWidget((ctx, w) -> {
         if (w instanceof AbstractWidget aw) {
            consumer.accept(aw);
         }
      });
   }

   public void m_267697_(@NotNull ScreenRectangle screenRectangle) {
      this.listeners.forEach(SwitchableTabListener::onDoLayout);
      this.verticalLayout.m_252865_(screenRectangle.m_274563_() + 12);
      this.verticalLayout.m_253211_(screenRectangle.m_274449_() + 4);
      this.verticalLayout.m_264036_();
   }

   public static class Context {
      public int layer = 0;

      public VerticalFlow.Context addLayer() {
         this.layer++;
         return this;
      }
   }

   public static record WidgetContext(int layer, Class<?> clazz) {
   }

   public static class builder {
      BlockPos pos;
      List<NetworkUIPort<?>> ports = new ArrayList<>();
      List<NetworkKey> keys = new ArrayList<>();
      List<SwitchableTabListener> listeners = new ArrayList<>();

      public builder(BlockPos pos) {
         this.pos = pos;
      }

      public VerticalFlow build() {
         return new VerticalFlow(this.pos, this.keys, this.ports, this.listeners);
      }

      public VerticalFlow.builder withPreDoLayout(final Runnable postDoLayout) {
         this.listeners.add(new SwitchableTabListener() {
            @Override
            public void onDoLayout() {
               postDoLayout.run();
            }
         });
         return this;
      }

      public VerticalFlow.builder withListener(SwitchableTabListener listener) {
         this.listeners.add(listener);
         return this;
      }

      public VerticalFlow.builder withPort(NetworkKey key, NetworkUIPort<?> port) {
         this.keys.add(key);
         this.ports.add(port);
         return this;
      }

      public VerticalFlow.builder withPort(TypedUIPort<?>... port) {
         for (TypedUIPort<?> p : port) {
            this.withPort(p.key(), p);
         }

         return this;
      }

      public VerticalFlow.builder withPort(UnitUIPanel... port) {
         for (UnitUIPanel p : port) {
            this.keys.add(p.key());
            this.ports.add(p);
         }

         return this;
      }

      public VerticalFlow.builder withPort(MultipleTypedUIPort mt) {
         this.keys.addAll(mt.keys());
         this.ports.add(mt);
         return this;
      }
   }
}
