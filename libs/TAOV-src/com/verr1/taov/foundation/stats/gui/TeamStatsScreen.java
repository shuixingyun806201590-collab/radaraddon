package com.verr1.taov.foundation.stats.gui;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class TeamStatsScreen extends AbstractSimiScreen {
   private final Map<String, TaovTeamStatisticsData> teamStats;
   private final Map<String, String> nicknames;
   private final List<String> teamNameTable = new ArrayList<>();
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   public static final String STATS_LANG = "screen.taov_core.team_stats";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/economy_daily_ui.png");
   private static final ResourceLocation TAOV_2 = new ResourceLocation("taov_core", "textures/gui/taov_2_2d.png");
   private int teamCount = 0;
   private int page = 0;

   public TeamStatsScreen(Map<String, TaovTeamStatisticsData> teamStats, Map<String, String> nicknames) {
      super(Component.m_237115_("screen.taov_core.team_stats"));
      this.teamStats = teamStats;
      this.nicknames = nicknames;
      this.teamNameTable.addAll(teamStats.keySet());
      this.teamCount = this.teamNameTable.size();
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.prevBtn = new IconButton(x + 10, y + 270, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 32, y + 270, AllIcons.I_MTD_RIGHT);
      this.prevBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.team_stats.prev")));
      this.nextBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.team_stats.next")));
      this.prevBtn.withCallback(() -> {
         if (this.teamCount > 0) {
            if (this.page > 0) {
               this.page--;
            }

            this.updatePageLabel();
         }
      });
      this.nextBtn.withCallback(() -> {
         if (this.teamCount > 0) {
            if (this.page + 1 < this.teamCount) {
               this.page++;
            }

            this.updatePageLabel();
         }
      });
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.pageLabel = new Label(x + 60, y + 272, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
   }

   private void updatePageLabel() {
      int totalPages = this.teamCount + 1;
      this.page = Math.min(this.page, totalPages - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + (totalPages - 1));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      drawGraph(TAOV_2, g, x + 30, y + 27, x + 175, y + 57);
      if (this.teamCount > 0) {
         int rowY = y + 156;
         showStats(g, this.teamNameTable.get(this.page), this.teamStats, this.nicknames, x, rowY, this.f_96547_);
      }
   }

   public static void showStats(
      GuiGraphics g, String teamRegister, Map<String, TaovTeamStatisticsData> teamStats, Map<String, String> nicknames, int x, int rowY, Font font
   ) {
      TaovTeamStatisticsData data = teamStats.get(teamRegister);
      g.m_280614_(font, Component.m_237115_("screen.taov_core.team_stats.name"), x + 35, rowY + 15, 2368548, false);
      g.m_280056_(font, nicknames.get(teamRegister), x + 95, rowY + 15, 2368548, false);
      g.m_280614_(font, Component.m_237115_("screen.taov_core.team_stats.destroy_ships"), x + 35, rowY + 30, 2368548, false);
      g.m_280056_(font, String.valueOf(data.destroyedShips), x + 95, rowY + 30, 2368548, false);
      g.m_280614_(font, Component.m_237115_("screen.taov_core.team_stats.damage_ships"), x + 35, rowY + 45, 2368548, false);
      g.m_280056_(font, String.valueOf(data.strengthShipDamage), x + 95, rowY + 45, 2368548, false);
      g.m_280614_(font, Component.m_237115_("screen.taov_core.team_stats.average_strength"), x + 35, rowY + 60, 2368548, false);
      if (data.destroyedShips > 0) {
         g.m_280056_(font, String.format("%.1f", (double)data.destroyShipStrength / (double)data.destroyedShips), x + 95, rowY + 60, 2368548, false);
      }

      g.m_280614_(font, Component.m_237115_("screen.taov_core.team_stats.destroy_aircrafts"), x + 35, rowY + 75, 2368548, false);
      g.m_280056_(font, String.valueOf(data.destroyedAircrafts), x + 95, rowY + 75, 2368548, false);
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
