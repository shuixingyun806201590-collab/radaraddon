package com.verr1.taov.foundation.ui.screens;

import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

public class PagedComponent {
   private final List<PagedComponent.Page> pages = new ArrayList<>();
   private final List<AbstractWidget> activeWidgets = new ArrayList<>();
   private int currentPage = 0;
   private int x;
   private int y;
   private int width;
   private int height;
   private IconButton prevBtn;
   private IconButton nextBtn;
   private Label pageLabel;
   private Consumer<AbstractWidget> adder;
   private Consumer<AbstractWidget> remover;

   public PagedComponent addPage(PagedComponent.Page page) {
      this.pages.add(page);
      return this;
   }

   public PagedComponent addPage(PagedComponent.RenderPage renderFn) {
      this.pages.add(renderFn);
      return this;
   }

   public PagedComponent addPage(List<AbstractWidget> widgets) {
      return this.addPage(PagedComponent.Page.ofWidgets(widgets));
   }

   public void init(int x, int y, int width, int height, Consumer<AbstractWidget> adder, Consumer<AbstractWidget> remover) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      this.adder = adder;
      this.remover = remover;
      int navY = y + height - 18;
      int navX = x + 4;
      this.prevBtn = new IconButton(navX, navY, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(navX + 22, navY, AllIcons.I_MTD_RIGHT);
      this.pageLabel = new Label(navX + 48, navY + 4, Component.m_237119_()).withShadow();
      this.prevBtn.withCallback(this::prevPage);
      this.nextBtn.withCallback(this::nextPage);
      adder.accept(this.prevBtn);
      adder.accept(this.nextBtn);
      adder.accept(this.pageLabel);
      this.showPage(0);
   }

   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      if (!this.pages.isEmpty()) {
         this.pages.get(this.currentPage).render(graphics, this.x + 4, this.y + 4, mouseX, mouseY, partialTick);
      }
   }

   private void showPage(int index) {
      this.activeWidgets.forEach(this.remover);
      this.activeWidgets.clear();
      this.currentPage = Math.max(0, Math.min(index, this.pages.size() - 1));
      if (!this.pages.isEmpty()) {
         for (AbstractWidget w : this.pages.get(this.currentPage).widgets()) {
            this.adder.accept(w);
            this.activeWidgets.add(w);
         }
      }

      this.updateNav();
   }

   private void prevPage() {
      if (this.currentPage > 0) {
         this.showPage(this.currentPage - 1);
      }
   }

   private void nextPage() {
      if (this.currentPage < this.pages.size() - 1) {
         this.showPage(this.currentPage + 1);
      }
   }

   private void updateNav() {
      this.prevBtn.f_93623_ = this.currentPage > 0;
      this.nextBtn.f_93623_ = this.currentPage < this.pages.size() - 1;
      this.pageLabel.text = Component.m_237113_(this.currentPage + 1 + " / " + Math.max(1, this.pages.size()));
   }

   public void goToPage(int page) {
      if (this.adder != null) {
         this.showPage(page);
      }
   }

   public int getCurrentPage() {
      return this.currentPage;
   }

   public int getPageCount() {
      return this.pages.size();
   }

   public int getX() {
      return this.x;
   }

   public int getY() {
      return this.y;
   }

   public int getWidth() {
      return this.width;
   }

   public int getHeight() {
      return this.height;
   }

   public int getContentHeight() {
      return this.height - 20;
   }

   public interface Page {
      default List<AbstractWidget> widgets() {
         return List.of();
      }

      default void render(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float partialTick) {
      }

      static PagedComponent.Page ofWidgets(final List<AbstractWidget> widgets) {
         return new PagedComponent.Page() {
            @Override
            public List<AbstractWidget> widgets() {
               return widgets;
            }
         };
      }

      static PagedComponent.Page ofRender(PagedComponent.RenderPage renderFn) {
         return renderFn;
      }

      static PagedComponent.Page of(final List<AbstractWidget> widgets, final PagedComponent.RenderPage renderFn) {
         return new PagedComponent.Page() {
            @Override
            public List<AbstractWidget> widgets() {
               return widgets;
            }

            @Override
            public void render(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float partialTick) {
               renderFn.render(graphics, x, y, mouseX, mouseY, partialTick);
            }
         };
      }
   }

   @FunctionalInterface
   public interface RenderPage extends PagedComponent.Page {
      @Override
      void render(GuiGraphics var1, int var2, int var3, int var4, int var5, float var6);
   }
}
