package com.verr1.taov.items.economy_daily;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.economy_daily.IslandLocationScreenC2S;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class EconomyDailyScreen extends AbstractSimiScreen {
   private final TaovPlayerStatsData playerStats;
   private final TaovWorldStatsData worldStats;
   private IconButton statsBtn;
   private IconButton missionBtn;
   public static final String DAILY_LANG = "screen.taov_core.economy_daily";
   public static final String EVENT_LANG = "event.taov_core";
   public static final String PRICE_DISPLAY = "screen.taov_core.economy_daily.price";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/taov_daily.png");
   private static final ResourceLocation TAOV_2 = new ResourceLocation("taov_core", "textures/gui/taov_2_2d.png");
   private final ResourceLocation EVENT_FIGURE;
   public static int MAIN_BLOCK_SIZE = 7;
   TaovMissionData missions;
   TaovTeamStatisticsData teamStats;
   List<Component> mainNews = new ArrayList<>();
   List<Component> sideNews = new ArrayList<>();
   private final int statsRefreshPeriod = (Integer)Config.STATISTICS_REFRESH_PERIOD.get();

   public EconomyDailyScreen(TaovMissionData missions, TaovPlayerStatsData playerData, TaovWorldStatsData worldData, TaovTeamStatisticsData teamStats) {
      super(Component.m_237115_("screen.taov_core.economy_daily"));
      this.missions = missions;
      this.playerStats = playerData;
      this.worldStats = worldData;
      this.teamStats = teamStats;
      int newsSize = worldData.news.size();
      if (!worldData.news.isEmpty()) {
         for (NewsEntry news : worldData.news.subList(0, Math.min(newsSize, MAIN_BLOCK_SIZE))) {
            this.mainNews.add(news.toComponent());
         }

         if (newsSize > MAIN_BLOCK_SIZE) {
            for (NewsEntry news : worldData.news.subList(MAIN_BLOCK_SIZE, newsSize)) {
               this.sideNews.add(news.toComponent());
            }
         }
      }

      if (worldData.currentWorldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
         this.EVENT_FIGURE = new ResourceLocation("taov_core", "textures/gui/economy_daily/news" + worldData.days % 5 + ".png");
      } else {
         this.EVENT_FIGURE = new ResourceLocation("taov_core", "textures/gui/economy_daily/" + worldData.currentWorldStatus.toString().toLowerCase() + ".png");
      }
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.statsBtn = new IconButton(x + 10, y + 275, AllIcons.I_CONFIG_PREV);
      this.statsBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily.islands")));
      this.statsBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new IslandLocationScreenC2S()));
      this.missionBtn = new IconButton(x + 420, y + 275, AllIcons.I_CONFIG_NEXT);
      this.missionBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily.missions")));
      this.missionBtn.withCallback(() -> Minecraft.m_91087_().m_91152_(new EconomyDailyMissionScreen(this.missions, this)));
      this.m_142416_(this.statsBtn);
      this.m_142416_(this.missionBtn);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      TaovGUIUtil.drawGraph(this.EVENT_FIGURE, g, x + 60, y + 110, x + 180, y + 170);
      int color = 8352085;
      renderNewspaper(g, this.f_96547_, this.mainNews, this.sideNews, x, y, mouseX, mouseY, color);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.date", new Object[]{String.valueOf(this.worldStats.days)}),
         x + 60,
         y + 45,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.player_level", new Object[]{String.valueOf(this.playerStats.playerLevel)}),
         x + 325,
         y + 100,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.exp",
            new Object[]{
               String.format("%.1f", this.playerStats.experience), String.format("%.1f", TaovTeamUtils.getExpForNextLevel(this.playerStats.playerLevel))
            }
         ),
         x + 325,
         y + 112,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.reputation", new Object[]{String.format("%.3f", this.playerStats.reputation)}),
         x + 325,
         y + 124,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.curr_world_event",
            new Object[]{Component.m_237115_("event.taov_core." + this.worldStats.currentWorldStatus.getEventKey())}
         ),
         x + 325,
         y + 136,
         color,
         false
      );
      Component nextEvent = this.nextEventDisplay(this.playerStats.playerLevel, this.worldStats.nextWorldStatus);
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.economy_daily.next_world_event", new Object[]{nextEvent}), x + 325, y + 148, color, false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.tension", new Object[]{String.format("%.2f", this.worldStats.worldPeriodicalProperties.worldTension)}
         ),
         x + 325,
         y + 160,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.abundance", new Object[]{String.format("%.2f", this.worldStats.worldPeriodicalProperties.abundance)}
         ),
         x + 325,
         y + 172,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.trade_prosperity", new Object[]{String.format("%.2f", this.worldStats.worldPeriodicalProperties.tradeProsperity)}
         ),
         x + 325,
         y + 184,
         color,
         false
      );
      int daysLeft = this.statsRefreshPeriod - this.worldStats.days % this.statsRefreshPeriod;
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.economy_daily.time", new Object[]{String.valueOf(daysLeft)}), x + 340, y + 45, color, false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.destroy_ships", new Object[]{String.valueOf(this.teamStats.destroyedShips)}),
         x + 325,
         y + 196,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.damage_ships", new Object[]{String.valueOf(this.teamStats.strengthShipDamage)}),
         x + 325,
         y + 208,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.destroy_aircrafts", new Object[]{String.valueOf(this.teamStats.destroyedAircrafts)}),
         x + 325,
         y + 220,
         color,
         false
      );
      if (this.teamStats.destroyedShips > 0) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_(
               "screen.taov_core.economy_daily.destroy_ships_strength",
               new Object[]{String.format("%.2f", (double)this.teamStats.destroyShipStrength / (double)this.teamStats.destroyedShips)}
            ),
            x + 325,
            y + 232,
            color,
            false
         );
      }
   }

   public static void renderNewspaper(GuiGraphics g, Font font, List<Component> main, List<Component> side, int x, int y, int mouseX, int mouseY, int color) {
      TaovGUIUtil.drawStringCentralized(g, font, Component.m_237115_("screen.taov_core.economy_daily.breaking"), x + 225, y + 80, 2.25F, 7892052);
      TaovGUIUtil.drawStringWrappedSized(g, font, main, 120, x + 190, y + 100, 7.25F, color);
      TaovGUIUtil.drawStringWrappedSized(g, font, side, 120, x + 60, y + 180, 7.25F, color);
   }

   public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd) {
      int w = xEnd - xStart;
      int h = yEnd - yStart;
      g.m_280163_(tex, xStart, yStart, 0.0F, 0.0F, w, h, w, h);
   }

   private Component nextEventDisplay(int playerLevel, WorldStatus nextStatus) {
      return playerLevel <= 2 ? Component.m_237115_("screen.taov_core.economy_daily.idk") : Component.m_237115_("event.taov_core." + nextStatus.getEventKey());
   }

   public boolean m_7043_() {
      return false;
   }
}
