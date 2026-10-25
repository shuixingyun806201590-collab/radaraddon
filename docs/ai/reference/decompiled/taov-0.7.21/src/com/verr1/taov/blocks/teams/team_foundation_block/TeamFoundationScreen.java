package com.verr1.taov.blocks.teams.team_foundation_block;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.team.TeamFoundationLeaveC2S;
import com.verr1.taov.network.packets.team.TeamFoundationSwitchPirateC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public class TeamFoundationScreen extends AbstractSimiScreen {
   private static final int PLAYERS_PER_PAGE = 4;
   private static final int ROW_HEIGHT = 33;
   private final List<String> teammates;
   private final String team;
   private final Component teamDisplay;
   private final Map<String, Vec3> playerPos;
   private final TeamFoundationInfoTransfer info;
   private Label title;
   private PagedComponent pagedComponent;
   public static final String TEAM_LANG = "screen.taov_core.team";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");

   public TeamFoundationScreen(List<String> teammates, String team, Component teamDisplay, Map<String, Vec3> playerPos, TeamFoundationInfoTransfer info) {
      super(Component.m_237115_("screen.taov_core.team"));
      this.teammates = teammates;
      this.team = team;
      this.teamDisplay = teamDisplay;
      this.playerPos = playerPos;
      this.info = info;
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.title = new Label(x + 20, y + 20, Component.m_237113_("")).withShadow();
      this.title.text = Component.m_237115_("screen.taov_core.team.title");
      this.m_142416_(this.title);
      IconButton leave = new IconButton(x + 300, y + 230, AllIcons.I_DISABLE);
      leave.setToolTip(Component.m_237115_("screen.taov_core.team.leave"));
      leave.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new TeamFoundationLeaveC2S()));
      this.m_142416_(leave);
      IconButton switchPirate = new IconButton(x + 270, y + 230, AllIcons.I_WHITELIST);
      switchPirate.setToolTip(Component.m_237115_("screen.taov_core.team.switch_pirate"));
      switchPirate.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new TeamFoundationSwitchPirateC2S()));
      this.m_142416_(switchPirate);
      int pcX = x + 20;
      int pcY = y + 30;
      int pcW = 210;
      int pcH = 180;
      this.pagedComponent = new PagedComponent();
      int total = this.teammates.size();
      int pageCount = Math.max(1, (total + 4 - 1) / 4);

      for (int p = 0; p < pageCount; p++) {
         List<AbstractWidget> widgets = new ArrayList<>();
         int start = p * 4;
         int end = Math.min(start + 4, total);

         for (int i = 0; i < end - start; i++) {
            String playerName = this.teammates.get(start + i);
            int rowY = pcY + 6 + i * 33;
            Label nameLabel = new Label(pcX + 8, rowY + 4, Component.m_237113_(playerName)).withShadow();
            nameLabel.text = Component.m_237110_("screen.taov_core.team.name", new Object[]{playerName});
            if (this.playerPos.containsKey(playerName)) {
               Vec3 pos = this.playerPos.get(playerName);
               Label posLabel = new Label(pcX + 8, rowY + 20, Component.m_237113_(playerName + ".pos")).withShadow();
               posLabel.text = Component.m_237110_(
                  "screen.taov_core.team.pos",
                  new Object[]{String.format("%.1f", pos.f_82479_), String.format("%.1f", pos.f_82480_), String.format("%.1f", pos.f_82481_)}
               );
               widgets.add(posLabel);
            }

            widgets.add(nameLabel);
         }

         this.pagedComponent.addPage(widgets);
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.team.team", new Object[]{this.teamDisplay}), x + 260, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.team.level", new Object[]{this.info.teamLevel()}), x + 260, y + 45, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.team.exp", new Object[]{this.info.exp()}), x + 260, y + 60, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.team.vault", new Object[]{this.info.teamVault()}), x + 260, y + 75, 723723, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.team.reputation", new Object[]{String.format("%.1f", this.info.reputation())}),
         x + 260,
         y + 90,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.team.max_damage", new Object[]{this.info.historicalData().maxPeriodicStrengthShipDamage}),
         x + 260,
         y + 105,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.team.max_destroy_ship", new Object[]{this.info.historicalData().maxPeriodicDestroyedShips}),
         x + 260,
         y + 120,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.team.max_destroy_aircraft", new Object[]{this.info.historicalData().maxPeriodicDestroyedAircrafts}),
         x + 260,
         y + 135,
         723723,
         false
      );
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.team.no_pirates"), x + 260, y + 150, 723723, false);
      if (this.info.noPirates()) {
         g.m_280509_(x + 330, y + 150, x + 338, y + 158, -16206077);
      } else {
         g.m_280509_(x + 330, y + 150, x + 338, y + 158, -2021593);
      }

      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
