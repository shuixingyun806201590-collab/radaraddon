package com.verr1.taov.foundation.island.gui;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.util.TaovNameUtils;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class IslandLocationScreen extends AbstractSimiScreen {
   private final List<IslandLocationRecord> records;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   private int islandCount = 0;
   public static final String LOCATION_SCREEN = "screen.taov_core.location_screen";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private static final int ISLANDS_PER_PAGE = 12;
   private static final int ENTRY_HEIGHT = 20;
   private int page = 0;

   private int totalPages() {
      return Math.max(1, (int)Math.ceil((double)this.islandCount / 12.0));
   }

   public IslandLocationScreen(List<IslandLocationRecord> record) {
      super(Component.m_237115_("screen.taov_core.location_screen"));
      this.records = record;
      this.islandCount = this.records.size();
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.prevBtn = new IconButton(x + 30, y + 270, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 52, y + 270, AllIcons.I_MTD_RIGHT);
      this.prevBtn.withCallback(() -> {
         if (this.page > 0) {
            this.page--;
         }

         this.updatePageLabel();
      });
      this.nextBtn.withCallback(() -> {
         if (this.page + 1 < this.totalPages()) {
            this.page++;
         }

         this.updatePageLabel();
      });
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.pageLabel = new Label(x + 80, y + 272, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
   }

   private void updatePageLabel() {
      this.page = Math.min(this.page, this.totalPages() - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + this.totalPages());
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      int startIndex = this.page * 12;
      int endIndex = Math.min(startIndex + 12, this.islandCount);

      for (int i = startIndex; i < endIndex; i++) {
         IslandLocationRecord record = this.records.get(i);
         int rowY = y + 30 + (i - startIndex) * 20;
         g.m_280614_(this.f_96547_, TaovNameUtils.getDisplayName(record.name1(), record.name2()), x + 35, rowY, 2368548, false);
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.location_screen.level", new Object[]{String.valueOf(record.level())}),
            x + 185,
            rowY,
            2368548,
            false
         );
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.location_screen.dist", new Object[]{String.format("%.0f", record.distance())}),
            x + 240,
            rowY,
            2368548,
            false
         );
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.location_screen.pos", new Object[]{record.pos().m_123341_(), record.pos().m_123343_()}),
            x + 320,
            rowY,
            2368548,
            false
         );
      }
   }

   public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd) {
      int w = xEnd - xStart;
      int h = yEnd - yStart;
      g.m_280163_(tex, xStart, yStart, 0.0F, 0.0F, w, h, w, h);
   }

   private static boolean isMouseIn(int mx, int my, int left, int top, int w, int h) {
      return mx >= left && mx < left + w && my >= top && my < top + h;
   }

   public boolean m_7043_() {
      return false;
   }
}
