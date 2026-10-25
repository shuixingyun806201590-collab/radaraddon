package com.verr1.taov.items.economy_daily;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class OldEconomyDailyScreen extends AbstractSimiScreen {
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/taov_daily.png");
   private final List<Component> mainNews = new ArrayList<>();
   private final List<Component> sideNews = new ArrayList<>();
   private final ResourceLocation EVENT_FIGURE;
   private final int date;

   public OldEconomyDailyScreen(TaovWorldStatsData worldData) {
      super(Component.m_237115_("screen.taov_core.economy_daily"));
      int newsSize = worldData.news.size();
      if (!worldData.news.isEmpty()) {
         for (NewsEntry news : worldData.news.subList(0, Math.min(newsSize, EconomyDailyScreen.MAIN_BLOCK_SIZE))) {
            this.mainNews.add(news.toComponent());
         }

         if (newsSize > EconomyDailyScreen.MAIN_BLOCK_SIZE) {
            for (NewsEntry news : worldData.news.subList(EconomyDailyScreen.MAIN_BLOCK_SIZE, newsSize)) {
               this.sideNews.add(news.toComponent());
            }
         }
      }

      if (worldData.currentWorldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
         this.EVENT_FIGURE = new ResourceLocation("taov_core", "textures/gui/economy_daily/news" + worldData.days % 5 + ".png");
      } else {
         this.EVENT_FIGURE = new ResourceLocation("taov_core", "textures/gui/economy_daily/" + worldData.currentWorldStatus.toString().toLowerCase() + ".png");
      }

      this.date = worldData.days;
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, this.windowWidth, this.windowHeight, this.windowWidth, this.windowHeight);
      TaovGUIUtil.drawGraph(this.EVENT_FIGURE, g, x + 60, y + 110, x + 180, y + 170);
      int color = 8352085;
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.economy_daily.date", new Object[]{String.valueOf(this.date)}), x + 60, y + 45, color, false
      );
      EconomyDailyScreen.renderNewspaper(g, this.f_96547_, this.mainNews, this.sideNews, x, y, mouseX, mouseY, color);
   }

   public boolean m_7043_() {
      return false;
   }
}
