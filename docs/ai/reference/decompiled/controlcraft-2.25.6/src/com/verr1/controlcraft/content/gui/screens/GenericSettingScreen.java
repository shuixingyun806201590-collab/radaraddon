package com.verr1.controlcraft.content.gui.screens;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.element.GuiGameElement;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.content.gui.layouts.TabSwitch;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.SwitchableTab;
import com.verr1.controlcraft.content.gui.widgets.PressableIconButton;
import com.verr1.controlcraft.content.gui.widgets.TabIconButton;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.navigation.ScreenAxis;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class GenericSettingScreen extends AbstractSimiScreen {
   List<Runnable> tickTasks;
   ItemStack renderedStack;
   List<GenericSettingScreen.TabWithButton> tabs;
   TabSwitch tabManager;
   SizedScreenElement background;
   SizedScreenElement tabBar = ControlCraftGuiTextures.TAB_BAR;
   GridLayout buttonLayout = new GridLayout();
   PressableIconButton applyButton = (PressableIconButton)new PressableIconButton(0, 0, ControlCraftGuiTextures.YES, ControlCraftGuiTextures.YES_DOWN)
      .withCallback(this::apply);
   PressableIconButton refreshButton = (PressableIconButton)new PressableIconButton(0, 0, ControlCraftGuiTextures.REFRESH, ControlCraftGuiTextures.REFRESH_DOWN)
      .withCallback(this::refresh);

   GenericSettingScreen(
      BlockPos pos,
      List<GenericSettingScreen.TabWithButton> tabs,
      TabSwitch tabManager,
      SizedScreenElement background,
      ItemStack renderedStack,
      List<Runnable> tasks
   ) {
      this.tabs = tabs;
      this.tickTasks = tasks;
      this.tabManager = tabManager;
      this.background = background;
      this.renderedStack = renderedStack;
      AtomicInteger x = new AtomicInteger(0);
      this.tabs.forEach(t -> this.buttonLayout.m_264379_(t.button, 0, x.getAndIncrement()));
      if (this.tabs.size() <= 1) {
         this.buttonLayout.m_264090_(w -> {
            if (w instanceof AbstractWidget ab) {
               ab.f_93624_ = false;
            }
         });
      }
   }

   protected void m_7856_() {
      this.setWindowSize(this.background.width(), this.background.height());
      super.m_7856_();
      this.buttonLayout.m_267749_(4);
      this.buttonLayout.m_264036_();
      this.buttonLayout.m_252865_(this.guiLeft + 28);
      int common_button_y = this.guiTop - this.buttonLayout.m_93694_() - 8;
      this.buttonLayout.m_253211_(common_button_y);
      this.applyButton.m_252865_(this.guiLeft + 3);
      this.applyButton.m_253211_(common_button_y);
      this.refreshButton.m_252865_(this.guiLeft + this.background.width() - 21);
      this.refreshButton.m_253211_(common_button_y);
      this.tabManager
         .setTabArea(ScreenRectangle.m_264109_(ScreenAxis.HORIZONTAL, this.guiLeft, this.guiTop, this.background.width(), this.background.height()));
      this.tabs.forEach(tab -> {
         tab.tab.onScreenInit();
         this.addRenderableWidgets(new IconButton[]{tab.button});
      });
      ArrayList<AbstractWidget> widgets = new ArrayList<>();
      widgets.add(this.applyButton);
      widgets.add(this.refreshButton);
      this.tabs.forEach(tab -> tab.tab.onAddRenderable(widgets));
      widgets.forEach(x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      });
      this.tabs.forEach(t -> this.tabManager.setCurrentTab(t.tab, false));
      this.tabs.stream().findFirst().ifPresent(t -> this.tabManager.setCurrentTab(t.tab, true));
   }

   public void apply() {
      this.tabs.forEach(t -> {
         t.tab.apply();
         t.tab.syncUI();
      });
   }

   public void m_7379_() {
      super.m_7379_();
   }

   public void refresh() {
      this.tabs.forEach(t -> t.tab.syncUI());
   }

   public void m_86600_() {
      super.m_86600_();
      this.tabs.forEach(t -> t.tab.onScreenTick());
      this.tickTasks.forEach(Runnable::run);
   }

   protected void renderWindow(GuiGraphics graphics, int i, int i1, float v) {
      this.background.render(graphics, this.guiLeft, this.guiTop);
      this.tabBar.render(graphics, this.guiLeft, this.guiTop - 30);
      ItemStack renderStack = this.renderedStack();
      int x = this.guiLeft + 30;
      int y = this.guiTop + this.background.height();
      if (renderStack != null) {
         GuiGameElement.of(renderStack).scale(3.0).at((float)x, (float)y, 0.0F).render(graphics);
      }
   }

   @Nullable
   protected ItemStack renderedStack() {
      return this.renderedStack;
   }

   public static record TabWithButton(SwitchableTab tab, IconButton button) {
   }

   public static class builder {
      ArrayList<Runnable> tickTasks = new ArrayList<>();
      ItemStack renderedStack = null;
      List<GenericSettingScreen.TabWithButton> tabs = new ArrayList<>();
      TabSwitch tabManager = new TabSwitch();
      SizedScreenElement background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_QUARTER;
      BlockPos pos;

      public builder(BlockPos pos) {
         this.pos = pos;
      }

      public GenericSettingScreen.builder withTab(String name, SwitchableTab tab) {
         IconButton button = new TabIconButton(0, 0, ControlCraftGuiTextures.TOOL, ControlCraftGuiTextures.TOOL_DOWN, tab, this.tabManager)
            .withTooltip(List.of(Component.m_237113_(name)));
         this.tabs.add(new GenericSettingScreen.TabWithButton(tab, button));
         return this;
      }

      public GenericSettingScreen.builder withTab(Descriptive<?> name, SwitchableTab tab) {
         Descriptive<?> converted = name.convertTo(s -> s, s -> s.m_131155_(true).m_131136_(true).m_131140_(ChatFormatting.GOLD), s -> s);
         List<Component> tooltips = new ArrayList<>(List.of(converted.asComponent()));
         tooltips.addAll(converted.specific().stream().map(s -> s.m_6881_().m_130938_(s1 -> s1.m_131140_(ChatFormatting.AQUA).m_131155_(true))).toList());
         IconButton button = new TabIconButton(0, 0, ControlCraftGuiTextures.TOOL, ControlCraftGuiTextures.TOOL_DOWN, tab, this.tabManager)
            .withTooltip(tooltips);
         this.tabs.add(new GenericSettingScreen.TabWithButton(tab, button));
         return this;
      }

      public GenericSettingScreen.builder withBackground(SizedScreenElement background) {
         this.background = background;
         return this;
      }

      public GenericSettingScreen.builder withRenderedStack(ItemStack stack) {
         this.renderedStack = stack;
         return this;
      }

      public GenericSettingScreen build() {
         return new GenericSettingScreen(this.pos, this.tabs, this.tabManager, this.background, this.renderedStack, this.tickTasks);
      }

      public GenericSettingScreen.builder withTickTask(Runnable task) {
         this.tickTasks.add(task);
         return this;
      }
   }
}
