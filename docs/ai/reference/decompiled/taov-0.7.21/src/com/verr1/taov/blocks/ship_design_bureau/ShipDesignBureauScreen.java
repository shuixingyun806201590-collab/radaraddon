package com.verr1.taov.blocks.ship_design_bureau;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_design_bureau.ShipDesignBureauOrderC2S;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovNameUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class ShipDesignBureauScreen extends AbstractSimiScreen {
   private static final String LANG = "screen.taov_core.ship_design_bureau";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private static final int LEFT_PANEL_W = 200;
   private static final int RIGHT_PANEL_W = 180;
   private static final int PANEL_H = 220;
   private final BlockPos blockPos;
   private final List<AIVehicleUnit> vehicles;
   private final List<ShipDesignBureauScreen.ShipdockEntry> entries;
   private final boolean isMetropolitan;
   private final FactionPreference preference;
   private PagedComponent leftPanel;
   private PagedComponent rightPanel;

   public ShipDesignBureauScreen(
      BlockPos blockPos, List<AIVehicleUnit> vehicles, Map<Long, ShipDesignBureauTransfer> shipdocks, boolean isMetropolitan, FactionPreference preference
   ) {
      super(Component.m_237115_("screen.taov_core.ship_design_bureau.title"));
      this.blockPos = blockPos;
      this.vehicles = new ArrayList<>(vehicles);
      this.isMetropolitan = isMetropolitan;
      this.preference = preference;
      this.entries = new ArrayList<>();

      for (Entry<Long, ShipDesignBureauTransfer> e : shipdocks.entrySet()) {
         long islandKey = e.getKey();
         ShipDesignBureauTransfer transfer = e.getValue();

         for (BuildingData bd : transfer.shipdock()) {
            ShipdockBuildingData sd = (ShipdockBuildingData)bd;
            this.entries.add(new ShipDesignBureauScreen.ShipdockEntry(islandKey, sd.pos.m_121878_(), sd, transfer.name1(), transfer.name2()));
         }
      }
   }

   private int leftX() {
      return this.guiLeft + 8;
   }

   private int topY() {
      return this.guiTop + 24;
   }

   private int rightX() {
      return this.leftX() + 200 + 12;
   }

   protected void m_7856_() {
      int totalW = 408;
      int totalH = 256;
      this.setWindowSize(totalW, totalH);
      super.m_7856_();
      this.leftPanel = new PagedComponent();
      if (this.entries.isEmpty()) {
         this.leftPanel.addPage(List.of());
      } else {
         for (ShipDesignBureauScreen.ShipdockEntry entry : this.entries) {
            List<AbstractWidget> widgets = new ArrayList<>();
            int bx = this.leftX() + 4;
            int by = this.topY() + 8;
            Label islandLabel = new Label(bx, by, Component.m_237119_()).withShadow();
            islandLabel.text = TaovNameUtils.getDisplayName(entry.islandName1(), entry.islandName2());
            widgets.add(islandLabel);
            Button buildBtn = Button.m_253074_(Component.m_237115_("screen.taov_core.ship_design_bureau.build"), btn -> this.tryOrder(entry))
               .m_252987_(bx, by + 220 - 60, 80, 20)
               .m_253136_();
            buildBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.ship_design_bureau.build.desc")));
            widgets.add(buildBtn);
            this.leftPanel.addPage(PagedComponent.Page.of(widgets, (g, x, y, mouseX, mouseY, pt) -> this.renderShipdockInfo(g, bx, by, entry)));
         }
      }

      this.leftPanel.init(this.leftX(), this.topY(), 192, 212, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      this.rightPanel = new PagedComponent();
      if (this.vehicles.isEmpty()) {
         this.rightPanel.addPage(List.of());
      } else {
         for (AIVehicleUnit unit : this.vehicles) {
            int bx = this.rightX() + 4;
            int by = this.topY() + 8;
            this.rightPanel
               .addPage(PagedComponent.Page.of(List.of(), (g, x, y, mouseX, mouseY, pt) -> this.renderVehicleInfo(g, bx, by, unit, mouseX, mouseY)));
         }
      }

      this.rightPanel.init(this.rightX(), this.topY(), 172, 212, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      TaovGUIUtil.drawGraph(BACKGROUND, g, this.guiLeft, this.guiTop, this.guiLeft + this.windowWidth, this.guiTop + this.windowHeight);
      int divX = this.rightX() - 6;
      g.m_280509_(divX, this.topY(), divX + 1, this.topY() + 220, -2130706433);
      this.leftPanel.render(g, mouseX, mouseY, partialTicks);
      this.rightPanel.render(g, mouseX, mouseY, partialTicks);
   }

   private void renderShipdockInfo(GuiGraphics g, int bx, int by, ShipDesignBureauScreen.ShipdockEntry entry) {
      ShipdockBuildingData sd = entry.data();
      int ly = by + 16;
      if (sd.isEmpty) {
         g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.ship_design_bureau.status.empty"), bx, ly, 723723, false);
      } else {
         Component shipName = Component.m_237115_("ship." + sd.shipdock.namespace + "." + sd.shipdock.name);
         g.m_280614_(this.f_96547_, shipName, bx, ly, -1, false);
         ly += 12;
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.ship_design_bureau.status.progress", new Object[]{String.format("%.1f", sd.completion * 100.0)}),
            bx,
            ly,
            723723,
            false
         );
         ly += 12;
         if (sd.isOrder) {
            g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.ship_design_bureau.status.ordered"), bx, ly, 13469184, false);
            ly += 12;
         }
      }

      if (this.isMetropolitan) {
         g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.ship_design_bureau.metropolitan"), bx, ly + 12, 16590, false);
      }
   }

   private void renderVehicleInfo(GuiGraphics g, int bx, int by, AIVehicleUnit unit, int mouseX, int mouseY) {
      double priceModifier = this.preference.shipPriceModifier();
      int emeraldPrice = (int)((double)TaovIslandUtils.getShipdockPriceFromStrength(unit.strengthReference) * priceModifier);
      int ironCost = (int)((double)TaovIslandUtils.getShipdockIronFromStrength(unit.strengthReference) * priceModifier);
      int coalCost = (int)((double)TaovIslandUtils.getShipdockCoalFromStrength(unit.strengthReference) * priceModifier);
      int ly = by - 14;
      g.m_280614_(this.f_96547_, Component.m_237115_("ship." + unit.namespace + "." + unit.name), bx, ly, 723723, false);
      ly += 14;
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.ship_design_bureau.strength", new Object[]{unit.strengthReference}), bx, ly, 723723, false
      );
      ly += 14;
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.ship_design_bureau.price.emerald", new Object[]{emeraldPrice}), bx, ly, 962816, false);
      ly += 14;
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.ship_design_bureau.price.iron", new Object[]{ironCost}), bx, ly, 16777215, false);
      ly += 14;
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.ship_design_bureau.price.coal", new Object[]{coalCost}), bx, ly, 723723, false);
      ly += 14;
      if (unit.strengthReference >= 100) {
         int slateSteelCost = (int)((double)TaovIslandUtils.getShipdockSlateSteelFromStrength(unit.strengthReference) * priceModifier);
         g.m_280614_(
            this.f_96547_, Component.m_237110_("screen.taov_core.ship_design_bureau.price.slate_steel", new Object[]{slateSteelCost}), bx, ly, 723723, false
         );
      }

      ly += 14;
      ResourceLocation icon = new ResourceLocation(unit.namespace, "textures/vehicles/" + unit.name + ".png");
      if (TaovGUIUtil.hasTexture(icon)) {
         TaovGUIUtil.drawGraph(icon, g, bx, ly + 4, bx + 120, ly + 124);
      }

      String descKey = "ship." + unit.namespace + "." + unit.name + ".desc";
      if (I18n.m_118936_(descKey)) {
         TaovGUIUtil.renderHoverTooltipWrapped(g, this.f_96547_, Component.m_237115_(descKey), 220, mouseX, mouseY, bx, ly + 4, 110, 110);
      }
   }

   private void tryOrder(ShipDesignBureauScreen.ShipdockEntry entry) {
      if (!this.vehicles.isEmpty()) {
         AIVehicleUnit selected = this.vehicles.get(this.rightPanel.getCurrentPage());
         TaovNetworks.CHANNEL.sendToServer(new ShipDesignBureauOrderC2S(this.blockPos, entry.islandKey(), entry.shipdockKey(), selected));
         this.m_7379_();
      }
   }

   public boolean m_7043_() {
      return false;
   }

   private static record ShipdockEntry(long islandKey, long shipdockKey, ShipdockBuildingData data, String islandName1, String islandName2) {
   }
}
