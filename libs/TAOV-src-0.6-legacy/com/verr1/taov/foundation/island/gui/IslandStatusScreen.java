package com.verr1.taov.foundation.island.gui;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustrialBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.island.IslandDeclareWarC2S;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovNameUtils;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class IslandStatusScreen extends AbstractSimiScreen {
   private final TaovIslandStatsData islandStats;
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   private IconButton declareWar;
   private int buildingCount = 0;
   public static final String ISLAND_SCREEN = "screen.taov_core.island_screen";
   public static final String HARBOR = "screen.taov_core.island_screen.harbor";
   public static final String SHIPDOCK = "screen.taov_core.island_screen.shipdock";
   public static final String FACTORY = "screen.taov_core.island_screen.factory";
   public static final String BUILDING = "screen.taov_core.island_screen.building";
   public static final String AIRPORT = "screen.taov_core.island_screen.airport";
   private static final double hostileFriendliness = (Double)Config.ISLAND_HOSTILE_THRESHOLD.get();
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private int page = 0;
   private final int tradeRefreshPeriod = (Integer)Config.TRADE_REFRESH_PERIOD.get();
   List<BuildingData> buildings;

   public IslandStatusScreen(TaovIslandStatsData islandData) {
      super(Component.m_237115_("screen.taov_core.island_screen"));
      this.islandStats = islandData;
      this.buildings = TaovIslandUtils.collectBuildings(islandData);
      this.buildingCount = this.buildings.size();
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.prevBtn = new IconButton(x + 30, y + 270, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 52, y + 270, AllIcons.I_MTD_RIGHT);
      this.prevBtn.withCallback(() -> {
         if (this.buildingCount > 0) {
            if (this.page > 0) {
               this.page--;
            }

            this.updatePageLabel();
         }
      });
      this.nextBtn.withCallback(() -> {
         if (this.buildingCount > 0) {
            if (this.page + 1 < this.buildingCount) {
               this.page++;
            }

            this.updatePageLabel();
         }
      });
      this.declareWar = new IconButton(x + 275, y + 225, AllIcons.I_IGNORE_NBT);
      this.declareWar.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new IslandDeclareWarC2S(this.islandStats.pos.m_121878_())));
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.m_142416_(this.declareWar);
      this.pageLabel = new Label(x + 80, y + 272, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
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
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.island_screen.name", new Object[]{TaovNameUtils.getDisplayName(this.islandStats.name, this.islandStats.second_name)}
         ),
         x + 35,
         y + 30,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.island_screen.status",
            new Object[]{Component.m_237115_("screen.taov_core.island_screen.status." + this.islandStats.status.toString().toLowerCase())}
         ),
         x + 35,
         y + 45,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.level", new Object[]{String.valueOf(this.islandStats.properties.islandLevel)}),
         x + 35,
         y + 60,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.progress", new Object[]{String.format("%.3f", this.islandStats.properties.progress)}),
         x + 35,
         y + 75,
         2368548,
         false
      );
      int color = 2368548;
      if (this.islandStats.properties.friendliness < hostileFriendliness) {
         color = 13771555;
      }

      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.friendliness", new Object[]{String.format("%.3f", this.islandStats.properties.friendliness)}),
         x + 35,
         y + 90,
         color,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.development", new Object[]{String.format("%.3f", this.islandStats.properties.development)}),
         x + 35,
         y + 105,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.food", new Object[]{String.format("%.3f", this.islandStats.properties.food)}),
         x + 175,
         y + 30,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.vault", new Object[]{String.valueOf(this.islandStats.properties.vault)}),
         x + 175,
         y + 45,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.productivity", new Object[]{String.format("%.3f", this.islandStats.properties.productivity)}),
         x + 175,
         y + 60,
         2368548,
         false
      );
      if (this.islandStats.timeLeft > 0) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.island_screen.timeleft", new Object[]{String.valueOf(this.islandStats.timeLeft * 5)}),
            x + 150,
            y + 75,
            2368548,
            false
         );
      }

      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.aggressiveness", new Object[]{String.format("%.3f", this.islandStats.attributes.aggressiveness)}),
         x + 275,
         y + 30,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.attractiveness", new Object[]{String.format("%.3f", this.islandStats.attributes.attractiveness)}),
         x + 275,
         y + 45,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.food_resource", new Object[]{String.format("%.3f", this.islandStats.attributes.foodResource)}),
         x + 275,
         y + 60,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.ore_resource", new Object[]{String.format("%.3f", this.islandStats.attributes.oreResource)}),
         x + 275,
         y + 75,
         2368548,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.building_material", new Object[]{String.format("%.3f", this.islandStats.cargo.buildingMaterial)}),
         x + 275,
         y + 150,
         this.getStockColor(this.islandStats.cargo.buildingMaterial, this.islandStats.properties.islandLevel),
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.luxury", new Object[]{String.format("%.3f", this.islandStats.cargo.luxury)}),
         x + 275,
         y + 165,
         this.getStockColor(this.islandStats.cargo.luxury, this.islandStats.properties.islandLevel),
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.mechanical_parts", new Object[]{String.format("%.3f", this.islandStats.cargo.mechanical_parts)}),
         x + 275,
         y + 180,
         this.getStockColor(this.islandStats.cargo.mechanical_parts, this.islandStats.properties.islandLevel),
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.island_screen.ship_steel", new Object[]{String.format("%.3f", this.islandStats.cargo.ship_steel)}),
         x + 275,
         y + 195,
         this.getStockColor(this.islandStats.cargo.ship_steel, this.islandStats.properties.islandLevel),
         false
      );
      if (!this.buildings.isEmpty()) {
         int rowY = y + 125;
         showBuildingStats(g, this.buildings.get(this.page), x, rowY, this.f_96547_);
      }
   }

   public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd) {
      int w = xEnd - xStart;
      int h = yEnd - yStart;
      g.m_280163_(tex, xStart, yStart, 0.0F, 0.0F, w, h, w, h);
   }

   private static void showBuildingStats(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      switch (building.type) {
         case HARBOR:
            harborBuildingStatus(g, building, x, rowY, font);
            break;
         case ARSENAL:
            commonBuildingStatus(g, building, x, rowY, font);
            break;
         case SHIPYARD:
            shipdockBuildingStatus(g, building, x, rowY, font);
         case TRADE_CENTER:
            break;
         case BARRACK:
            commonBuildingStatus(g, building, x, rowY, font);
            break;
         case FACTORY:
            factoryBuildingStatus(g, building, x, rowY, font);
            break;
         case AIRPORT:
            airportBuildingStatus(g, building, x, rowY, font);
            break;
         default:
            commonBuildingStatus(g, building, x, rowY, font);
      }
   }

   public int getStockColor(double count, int level) {
      int neutral = level * 2 + 6;
      return count < (double)neutral ? 13771555 : 1223680;
   }

   public static void commonBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      g.m_280614_(
         font,
         Component.m_237110_("screen.taov_core.island_screen.building.level", new Object[]{String.valueOf(building.level)}),
         x + 35,
         rowY + 15,
         2368548,
         false
      );
      g.m_280614_(
         font,
         Component.m_237110_(
            "screen.taov_core.island_screen.building.type",
            new Object[]{Component.m_237115_("screen.taov_core.island_screen.building.types." + building.type.toString().toLowerCase())}
         ),
         x + 35,
         rowY + 30,
         2368548,
         false
      );
      g.m_280614_(
         font,
         Component.m_237110_("screen.taov_core.island_screen.building.progress", new Object[]{String.format("%.3f", building.progress)}),
         x + 35,
         rowY + 45,
         2368548,
         false
      );
   }

   public static void harborBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      commonBuildingStatus(g, building, x, rowY, font);
      HarborBuildingData harbor = (HarborBuildingData)building;
      g.m_280614_(
         font, Component.m_237110_("screen.taov_core.island_screen.harbor.size", new Object[]{String.valueOf(harbor.size)}), x + 35, rowY + 60, 2368548, false
      );
      int shipIndex = 0;

      for (IslandShipdockUnit harborship : harbor.harbor) {
         g.m_280614_(
            font,
            Component.m_237110_(
               "screen.taov_core.island_screen.harbor.ship", new Object[]{TaovIslandUtils.getShipdockUnitName(harborship.namespace, harborship.name)}
            ),
            x + 35,
            rowY + 75 + 11 * shipIndex,
            2368548,
            false
         );
         shipIndex++;
      }
   }

   public static void factoryBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      commonBuildingStatus(g, building, x, rowY, font);
      IndustrialBuildingData factory = (IndustrialBuildingData)building;
      g.m_280614_(
         font,
         Component.m_237110_(
            "screen.taov_core.island_screen.factory.industry",
            new Object[]{Component.m_237115_("factory.taov_core.type." + factory.industry_type.toString().toLowerCase())}
         ),
         x + 35,
         rowY + 60,
         2368548,
         false
      );
   }

   public static void shipdockBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      commonBuildingStatus(g, building, x, rowY, font);
      ShipdockBuildingData shipdock = (ShipdockBuildingData)building;
      if (!shipdock.isEmpty) {
         g.m_280614_(
            font,
            Component.m_237110_(
               "screen.taov_core.island_screen.shipdock.ship",
               new Object[]{TaovIslandUtils.getShipdockUnitName(shipdock.shipdock.namespace, shipdock.shipdock.name)}
            ),
            x + 150,
            rowY + 60,
            2368548,
            false
         );
         g.m_280614_(
            font,
            Component.m_237110_("screen.taov_core.island_screen.shipdock.completion", new Object[]{String.format("%.3f", shipdock.completion)}),
            x + 150,
            rowY + 75,
            2368548,
            false
         );
      }
   }

   public static void airportBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      commonBuildingStatus(g, building, x, rowY, font);
      AirportBuildingData airport = (AirportBuildingData)building;
      g.m_280614_(
         font,
         Component.m_237110_("screen.taov_core.island_screen.airport.attackers", new Object[]{String.format("%.1f", airport.attackers)}),
         x + 35,
         rowY + 60,
         2368548,
         false
      );
      g.m_280614_(
         font,
         Component.m_237110_("screen.taov_core.island_screen.airport.fighters", new Object[]{String.format("%.1f", airport.fighters)}),
         x + 35,
         rowY + 71,
         2368548,
         false
      );
      g.m_280614_(
         font,
         Component.m_237110_("screen.taov_core.island_screen.airport.bombers", new Object[]{String.format("%.1f", airport.bombers)}),
         x + 35,
         rowY + 82,
         2368548,
         false
      );
   }

   public static void arsenalBuildingStatus(GuiGraphics g, BuildingData building, int x, int rowY, Font font) {
      commonBuildingStatus(g, building, x, rowY, font);
      ArsenalBuildingData arsenal = (ArsenalBuildingData)building;
   }

   private static boolean isMouseIn(int mx, int my, int left, int top, int w, int h) {
      return mx >= left && mx < left + w && my >= top && my < top + h;
   }

   public boolean m_7043_() {
      return false;
   }
}
