package com.verr1.taov.items.economy_daily;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyClaimMissionC2S;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyTrashMissionC2S;
import com.verr1.taov.network.packets.economy_daily.IslandLocationScreenC2S;
import com.verr1.taov.util.TaovTeamUtils;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public class EconomyDailyScreen extends AbstractSimiScreen {
   private final TaovPlayerStatsData playerStats;
   private final TaovWorldStatsData worldStats;
   private Object2DoubleOpenHashMap<BlockPos> priceData;
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   private IconButton statsBtn;
   private IconButton claimComplete;
   private IconButton trash;
   public static final String DAILY_LANG = "screen.taov_core.economy_daily";
   public static final String EVENT_LANG = "event.taov_core";
   public static final String PRICE_DISPLAY = "screen.taov_core.economy_daily.price";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/economy_daily_ui.png");
   private static final ResourceLocation TAOV_2 = new ResourceLocation("taov_core", "textures/gui/taov_2_2d.png");
   private final ResourceLocation EVENT_FIGURE;
   private int missionCount = 0;
   private int page = 0;
   TaovMissionData missions;
   TaovMissionUnit mission;
   List<TaovBattleData> battles;
   TaovTeamStatisticsData teamStats;
   private final int tradeRefreshPeriod = (Integer)Config.TRADE_REFRESH_PERIOD.get();
   private final int statsRefreshPeriod = (Integer)Config.STATISTICS_REFRESH_PERIOD.get();

   public EconomyDailyScreen(
      TaovMissionData missions, TaovPlayerStatsData playerData, TaovWorldStatsData worldData, List<TaovBattleData> battles, TaovTeamStatisticsData teamStats
   ) {
      super(Component.m_237115_("screen.taov_core.economy_daily"));
      this.missions = missions;
      this.playerStats = playerData;
      this.worldStats = worldData;
      this.missionCount = missions.missions.size();
      this.battles = battles;
      this.teamStats = teamStats;
      if (this.missionCount > 0) {
         this.mission = missions.missions.get(0);
      }

      if (this.worldStats.currentWorldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
         this.EVENT_FIGURE = new ResourceLocation(
            "taov_core", "textures/gui/economy_daily/daily_adv_" + this.worldStats.days % this.tradeRefreshPeriod + ".png"
         );
      } else {
         this.EVENT_FIGURE = new ResourceLocation("taov_core", "textures/gui/economy_daily/" + this.worldStats.currentWorldStatus.getEventKey() + ".png");
      }
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.prevBtn = new IconButton(x + 35, y + 230, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 57, y + 230, AllIcons.I_MTD_RIGHT);
      this.statsBtn = new IconButton(x + 185, y + 30, AllIcons.I_3x3);
      this.claimComplete = new IconButton(x + 190, y + 230, AllIcons.I_CONFIRM);
      this.trash = new IconButton(x + 210, y + 230, AllIcons.I_TRASH);
      this.statsBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily.islands")));
      this.prevBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily.prev")));
      this.nextBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily.next")));
      this.prevBtn.withCallback(() -> {
         if (this.missionCount > 0) {
            if (this.page > 0) {
               this.page--;
            }

            this.updatePageLabel();
         }
      });
      this.nextBtn.withCallback(() -> {
         if (this.missionCount > 0) {
            if (this.page + 1 < this.missionCount) {
               this.page++;
            }

            this.updatePageLabel();
         }
      });
      this.statsBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new IslandLocationScreenC2S()));
      this.claimComplete.withCallback(() -> {
         if (this.missionCount > 0) {
            TaovNetworks.CHANNEL.sendToServer(new EconomyDailyClaimMissionC2S(this.page));
         }

         Minecraft.m_91087_().m_91152_(null);
      });
      this.trash.withCallback(() -> {
         TaovNetworks.CHANNEL.sendToServer(new EconomyDailyTrashMissionC2S(this.page));
         Minecraft.m_91087_().m_91152_(null);
      });
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.m_142416_(this.statsBtn);
      this.m_142416_(this.claimComplete);
      this.m_142416_(this.trash);
      this.pageLabel = new Label(x + 85, y + 232, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
   }

   private void updatePageLabel() {
      int totalPages = this.missionCount;
      this.page = Math.min(this.page, totalPages - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + totalPages);
      this.mission = this.missions.missions.get(this.page);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      drawGraph(TAOV_2, g, x + 30, y + 27, x + 175, y + 57);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.player_level", new Object[]{String.valueOf(this.playerStats.playerLevel)}),
         x + 35,
         y + 60,
         2368548,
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
         x + 35,
         y + 75,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.reputation", new Object[]{String.format("%.3f", this.playerStats.reputation)}),
         x + 35,
         y + 90,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.challenge", new Object[]{String.valueOf(this.playerStats.challengePeriod)}),
         x + 35,
         y + 105,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.economy_daily.curr_world_event",
            new Object[]{Component.m_237115_("event.taov_core." + this.worldStats.currentWorldStatus.getEventKey())}
         ),
         x + 270,
         y + 60,
         2368548,
         false
      );
      Component nextEvent = this.nextEventDisplay(this.playerStats.playerLevel, this.worldStats.nextWorldStatus);
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.economy_daily.next_world_event", new Object[]{nextEvent}), x + 270, y + 75, 2368548, false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.difficulty_mul", new Object[]{String.format("%.2f", this.worldStats.enemyStrengthModifier)}),
         x + 270,
         y + 90,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.trade_mul", new Object[]{String.format("%.2f", this.worldStats.stockAmplitudeModifier)}),
         x + 270,
         y + 105,
         2368548,
         false
      );
      int daysLeft = this.statsRefreshPeriod - this.worldStats.days % this.statsRefreshPeriod;
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.economy_daily.time", new Object[]{String.valueOf(daysLeft)}), x + 280, y + 30, 2368548, false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.destroy_ships", new Object[]{String.valueOf(this.teamStats.destroyedShips)}),
         x + 35,
         y + 260,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.damage_ships", new Object[]{String.valueOf(this.teamStats.strengthShipDamage)}),
         x + 135,
         y + 260,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.economy_daily.destroy_aircrafts", new Object[]{String.valueOf(this.teamStats.destroyedAircrafts)}),
         x + 235,
         y + 260,
         2368548,
         false
      );
      if (this.teamStats.destroyedShips > 0) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_(
               "screen.taov_core.economy_daily.destroy_ships_strength",
               new Object[]{String.format("%.2f", (double)this.teamStats.destroyShipStrength / (double)this.teamStats.destroyedShips)}
            ),
            x + 335,
            y + 260,
            2368548,
            false
         );
      }

      int battleScroll = 0;

      for (TaovBattleData battle : this.battles) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_(
               "screen.taov_core.economy_daily.battle_location", new Object[]{String.valueOf(battle.pos.m_123341_()), String.valueOf(battle.pos.m_123343_())}
            ),
            x + 260,
            y + 135 + battleScroll,
            2368548,
            false
         );
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.economy_daily.battle_progress", new Object[]{String.format("%.2f", battle.progress)}),
            x + 260,
            y + 150 + battleScroll,
            2368548,
            false
         );
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.economy_daily.battle_strength", new Object[]{String.valueOf(battle.strength)}),
            x + 360,
            y + 150 + battleScroll,
            2368548,
            false
         );
         battleScroll += 30;
      }

      if (this.missionCount > 0) {
         g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily.mission_task"), x + 55, y + 135, 2368548, false);
         g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily.mission_reward"), x + 175, y + 135, 2368548, false);
         int rowY = y + 155;
         int i = 0;

         for (AbstractMissionTask missionTask : this.mission.tasks) {
            for (Component component : missionTask.getDisplayComponents()) {
               g.m_280614_(this.f_96547_, component, x + 35, rowY + i, 2368548, false);
               i += 15;
            }
         }

         int j = 0;

         for (AbstractMissionReward missionReward : this.mission.rewards) {
            List<ItemStack> stacks = missionReward.getDisplayStacks();
            List<Component> text = missionReward.getDisplayComponents();

            for (ItemStack stack : stacks) {
               this.drawStackWithText(g, stack, "", x + 165, rowY + j);
               if (isMouseIn(mouseX, mouseY, x + 165, rowY + j, 16, 16)) {
                  g.m_280153_(this.f_96547_, stack, mouseX, mouseY);
               }

               j += 25;
            }

            for (Component component : text) {
               g.m_280614_(this.f_96547_, component, x + 165, rowY + j, 2368548, false);
               j += 15;
            }
         }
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

   private void drawStackWithText(GuiGraphics g, ItemStack stack, String text, int ix, int iy) {
      g.m_280480_(stack, ix, iy);
      g.m_280370_(this.f_96547_, stack, ix, iy);
      g.m_280056_(this.f_96547_, text, ix + 22, iy + 4, 15658734, false);
   }

   private Component nextEventDisplay(int playerLevel, WorldStatus nextStatus) {
      return playerLevel <= 2 ? Component.m_237115_("screen.taov_core.economy_daily.idk") : Component.m_237115_("event.taov_core." + nextStatus.getEventKey());
   }

   public boolean m_7043_() {
      return false;
   }
}
