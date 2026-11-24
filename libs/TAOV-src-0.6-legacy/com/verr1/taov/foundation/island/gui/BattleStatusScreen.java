package com.verr1.taov.foundation.island.gui;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.util.TaovNameUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class BattleStatusScreen extends AbstractSimiScreen {
   private final TaovBattleData battleData;
   private final String name;
   private final String second_name;
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   private IconButton declareWar;
   private int buildingCount = 0;
   public static final String BATTLE_SCREEN = "screen.taov_core.battle_screen";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private int page = 0;
   private static final int ISLAND_REFRESH_PERIOD = 6000;
   private final int tradeRefreshPeriod = (Integer)Config.TRADE_REFRESH_PERIOD.get();

   public BattleStatusScreen(TaovBattleData battleData, String name, String second_name) {
      super(Component.m_237115_("screen.taov_core.battle_screen"));
      this.battleData = battleData;
      this.name = name;
      this.second_name = second_name;
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
   }

   private void updatePageLabel() {
      int totalPages = this.buildingCount + 1;
      this.page = Math.min(this.page, totalPages - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + (totalPages - 1));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      if (this.battleData.withIsland) {
         g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.name"), x + 35, y + 30, 2368548, false);
         g.m_280614_(this.f_96547_, TaovNameUtils.getDisplayName(this.name, this.second_name), x + 85, y + 30, 2368548, false);
      }

      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.battle_screen.pos", new Object[]{this.battleData.pos.m_123341_(), this.battleData.pos.m_123343_()}),
         x + 35,
         y + 45,
         2368548,
         false
      );
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.range"), x + 35, y + 60, 2368548, false);
      g.m_280056_(this.f_96547_, String.valueOf(this.battleData.range), x + 85, y + 60, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.type"), x + 35, y + 75, 2368548, false);
      g.m_280056_(this.f_96547_, String.valueOf(this.battleData.battleType.name()), x + 85, y + 75, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.progress"), x + 35, y + 90, 2368548, false);
      g.m_280056_(this.f_96547_, String.format("%.3f", this.battleData.progress), x + 85, y + 90, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.strength"), x + 35, y + 105, 2368548, false);
      g.m_280056_(this.f_96547_, String.valueOf(this.battleData.strength), x + 85, y + 105, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.max_ai"), x + 160, y + 30, 2368548, false);
      g.m_280056_(this.f_96547_, String.valueOf(this.battleData.maxAICount), x + 220, y + 30, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.elite_left"), x + 160, y + 45, 2368548, false);
      g.m_280056_(this.f_96547_, String.valueOf(this.battleData.eliteLeft), x + 220, y + 45, 2368548, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.battle_screen.time_left"), x + 160, y + 60, 2368548, false);
      g.m_280056_(this.f_96547_, String.format("%.1f", (double)this.battleData.timeLeft * 6000.0 / 1200.0), x + 220, y + 60, 2368548, false);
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
