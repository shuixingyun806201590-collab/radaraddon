package com.verr1.taov.foundation.island.gui;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.island.FactionCondemnC2S;
import com.verr1.taov.network.packets.island.FactionDeclareWarC2S;
import com.verr1.taov.network.packets.island.FactionFormAllyC2S;
import com.verr1.taov.network.packets.island.FactionGetSupportiveShipC2S;
import com.verr1.taov.network.packets.island.FactionLobbyC2S;
import com.verr1.taov.network.packets.island.FactionQuitAllyC2S;
import com.verr1.taov.network.packets.island.FactionSupportAgricultureC2S;
import com.verr1.taov.network.packets.island.FactionSupportMilitaryC2S;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovNameUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class FactionStatusScreen extends AbstractSimiScreen {
   private final TaovFactionData faction;
   private final TaovIslandStatsData islandStats;
   private final String teamKey;
   private final int relationSupport;
   public static final String FACTION_SCREEN = "screen.taov_core.faction_screen";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");

   public FactionStatusScreen(TaovFactionData faction, TaovIslandStatsData islandStats, String teamKey, int relationSupport) {
      super(Component.m_237115_("screen.taov_core.faction_screen"));
      this.faction = faction;
      this.islandStats = islandStats;
      this.teamKey = teamKey;
      this.relationSupport = relationSupport;
   }

   protected void m_7856_() {
      this.setWindowSize(420, 270);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      IconButton backBtn = new IconButton(x + 20, y + 215, AllIcons.I_MTD_LEFT);
      backBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.back"));
      backBtn.withCallback(() -> this.f_96541_.m_91152_(new IslandStatusScreen(this.islandStats, this.faction, this.teamKey, this.relationSupport)));
      this.m_142416_(backBtn);
      IconButton declareWarBtn = new IconButton(x + 60, y + 215, AllIcons.I_IGNORE_NBT);
      declareWarBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.declare_war"));
      declareWarBtn.withCallback(() -> {
         TaovNetworks.CHANNEL.sendToServer(new FactionDeclareWarC2S(this.faction.factionId));
         this.f_96541_.m_91152_(null);
      });
      this.m_142416_(declareWarBtn);
      IconButton condemnBtn = new IconButton(x + 100, y + 215, AllIcons.I_ACTIVE);
      condemnBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.condemn"));
      condemnBtn.withCallback(() -> {
         TaovNetworks.CHANNEL.sendToServer(new FactionCondemnC2S(this.faction.factionId));
         this.f_96541_.m_91152_(null);
      });
      this.m_142416_(condemnBtn);
      IslandPlayerRelationData relation = this.faction.playerRelations.get(this.teamKey);
      if (relation != null) {
         IconButton lobbyBtn = new IconButton(x + 140, y + 215, AllIcons.I_PASSIVE);
         lobbyBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.lobby"));
         lobbyBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionLobbyC2S(this.faction.factionId)));
         this.m_142416_(lobbyBtn);
         IconButton formAllyBtn = new IconButton(x + 180, y + 215, AllIcons.I_ADD);
         formAllyBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.form_ally"));
         formAllyBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionFormAllyC2S(this.faction.factionId)));
         this.m_142416_(formAllyBtn);
         IconButton supportMilitaryBtn = new IconButton(x + 220, y + 215, AllIcons.I_PRIORITY_VERY_HIGH);
         supportMilitaryBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.support_military"));
         supportMilitaryBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionSupportMilitaryC2S(this.faction.factionId)));
         this.m_142416_(supportMilitaryBtn);
         IconButton supportAgricultureBtn = new IconButton(x + 260, y + 215, AllIcons.I_PRIORITY_HIGH);
         supportAgricultureBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.support_agriculture"));
         supportAgricultureBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionSupportAgricultureC2S(this.faction.factionId)));
         this.m_142416_(supportAgricultureBtn);
         IconButton supportiveShipBtn = new IconButton(x + 340, y + 215, AllIcons.I_ADD);
         supportiveShipBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.get_supportive_ship"));
         supportiveShipBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionGetSupportiveShipC2S(this.faction.factionId)));
         this.m_142416_(supportiveShipBtn);
         if (relation.isAlly && !relation.isMetropolitan) {
            IconButton quitAllyBtn = new IconButton(x + 300, y + 215, AllIcons.I_DISABLE);
            quitAllyBtn.setToolTip(Component.m_237115_("screen.taov_core.faction_screen.quit_ally"));
            quitAllyBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new FactionQuitAllyC2S(this.faction.factionId)));
            this.m_142416_(quitAllyBtn);
         }
      }
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      g.m_280163_(BACKGROUND, x, y, 0.0F, 0.0F, w, this.windowHeight, w, this.windowHeight);
      BlockPos capitalPos = BlockPos.m_122022_(this.faction.factionId);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.name", new Object[]{TaovNameUtils.getFactionDisplayName(this.faction.name1, this.faction.name2)}),
         x + 35,
         y + 30,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.capital", new Object[]{capitalPos.m_123341_(), capitalPos.m_123343_()}),
         x + 35,
         y + 45,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.faction_screen.preference",
            new Object[]{Component.m_237115_("screen.taov_core.faction_screen.preference." + this.faction.factionPreference.name().toLowerCase())}
         ),
         x + 35,
         y + 60,
         2368548,
         false
      );
      TaovGUIUtil.renderHoverTooltipWrapped(g, this.f_96547_, this.faction.factionPreference.getDescription(), 270, mouseX, mouseY, x + 35, y + 60, 80, 15);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.relation_support", new Object[]{String.valueOf(this.relationSupport)}),
         x + 35,
         y + 195,
         2368548,
         false
      );
      TaovGUIUtil.renderHoverTooltipWrapped(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.faction_screen.relation_support.tooltip"), 180, mouseX, mouseY, x + 35, y + 195, 40, 15
      );
      IslandPlayerRelationData relation = this.faction.playerRelations.get(this.teamKey);
      FactionProperties properties = this.faction.factionProperties;
      if (relation != null) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.faction_screen.friendliness", new Object[]{String.format("%.3f", relation.friendliness)}),
            x + 245,
            y + 30,
            2368548,
            false
         );
         if (relation.isAlly) {
            g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.faction_screen.ally"), x + 245, y + 45, 2008832, false);
         } else {
            g.m_280614_(
               this.f_96547_,
               Component.m_237110_(
                  "screen.taov_core.faction_screen.status",
                  new Object[]{Component.m_237115_("screen.taov_core.faction_screen.status." + relation.status.name().toLowerCase())}
               ),
               x + 245,
               y + 45,
               2368548,
               false
            );
         }

         if (!relation.status.equals(IslandStatus.NORMAL)) {
            g.m_280614_(
               this.f_96547_,
               Component.m_237110_(
                  "screen.taov_core.faction_screen.time_left", new Object[]{String.format("%.1f", (double)relation.timeLeft * 6000.0 / 1200.0)}
               ),
               x + 245,
               y + 60,
               2368548,
               false
            );
         }

         if (relation.status.equals(IslandStatus.CONFLICT)) {
            g.m_280614_(
               this.f_96547_,
               Component.m_237110_("screen.taov_core.faction_screen.conflict_points", new Object[]{relation.conflictPoints}),
               x + 245,
               y + 75,
               2368548,
               false
            );
         }

         if (relation.isAlly) {
            g.m_280614_(
               this.f_96547_,
               Component.m_237110_("screen.taov_core.faction_screen.available_ship_strength", new Object[]{properties.availableShipStrength}),
               x + 35,
               y + 180,
               2368548,
               false
            );
         }
      }

      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.island_count", new Object[]{this.faction.islands.size()}),
         x + 35,
         y + 75,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.tech_level", new Object[]{String.format("%.1f", properties.techLevel)}),
         x + 35,
         y + 90,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.industry_level", new Object[]{String.format("%.1f", properties.industryLevel)}),
         x + 35,
         y + 105,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.military_level", new Object[]{String.format("%.1f", properties.militaryLevel)}),
         x + 35,
         y + 120,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.economy_level", new Object[]{String.format("%.1f", properties.economyLevel)}),
         x + 35,
         y + 135,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.agricultural_level", new Object[]{String.format("%.1f", properties.agriculturalLevel)}),
         x + 35,
         y + 150,
         2368548,
         false
      );
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.faction_screen.vault", new Object[]{properties.vault}), x + 35, y + 165, 2368548, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.faction_screen.deployed_fleets", new Object[]{this.faction.deployedFleets}),
         x + 245,
         y + 115,
         2368548,
         false
      );
   }

   public boolean m_7043_() {
      return false;
   }
}
