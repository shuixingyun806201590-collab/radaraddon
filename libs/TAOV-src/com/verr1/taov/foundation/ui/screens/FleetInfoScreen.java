package com.verr1.taov.foundation.ui.screens;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovNameUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public class FleetInfoScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.fleet_info";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private static final double M_PER_TICK_TO_KTS = 38.876923435786985;
   private static final int SHIPS_PER_PAGE = 6;
   private final TaovFleetData fleet;
   private final String factionName1;
   private final String factionName2;
   private PagedComponent pagedComponent;
   private double totalLength = 0.0;

   public FleetInfoScreen(TaovFleetData fleet, String factionName1, String factionName2) {
      super(Component.m_237115_("screen.taov_core.fleet_info.title"));
      this.fleet = fleet;
      this.factionName1 = factionName1;
      this.factionName2 = factionName2;
      List<Vec3> posList = new ArrayList<>();
      posList.add(fleet.pos);
      posList.addAll(fleet.destinations);
      this.totalLength = TaovFleetUtils.getPathLength(posList);
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 20;
      int pcY = y + 100;
      int pcW = 200;
      int pcH = 180;
      List<AIVehicleUnit> allShips = new ArrayList<>();
      allShips.addAll(this.fleet.reservedShips);
      allShips.addAll(this.fleet.deployedShips);
      this.pagedComponent = new PagedComponent();
      if (allShips.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (int start = 0; start < allShips.size(); start += 6) {
            List<AIVehicleUnit> pageShips = allShips.subList(start, Math.min(start + 6, allShips.size()));
            this.pagedComponent
               .addPage(
                  (PagedComponent.RenderPage)((graphics, px, py, mouseX, mouseY, partialTick) -> {
                     int lineY = py;

                     for (AIVehicleUnit ship : pageShips) {
                        graphics.m_280614_(
                           this.f_96547_,
                           Component.m_237110_(
                              "screen.taov_core.fleet_info.ship_entry",
                              new Object[]{Component.m_237115_("ship." + ship.namespace + "." + ship.name), ship.strengthReference}
                           ),
                           px + 4,
                           lineY,
                           723723,
                           false
                        );
                        lineY += 14;
                     }
                  })
               );
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + this.windowWidth, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.fleet_info.title"), x + 20, y + 20, 723723, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.fleet_info.pos", new Object[]{(int)this.fleet.pos.f_82479_, (int)this.fleet.pos.f_82480_, (int)this.fleet.pos.f_82481_}
         ),
         x + 20,
         y + 40,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.fleet_info.vel", new Object[]{String.format("%.1f", this.fleet.vel * 38.876923435786985)}),
         x + 20,
         y + 54,
         723723,
         false
      );
      if (this.fleet.hasFaction && (!this.factionName1.isEmpty() || !this.factionName2.isEmpty())) {
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.fleet_info.faction", new Object[]{TaovNameUtils.getFactionDisplayName(this.factionName1, this.factionName2)}),
            x + 20,
            y + 68,
            723723,
            false
         );
      }

      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.fleet_info.length", new Object[]{String.format("%.0f", this.totalLength)}),
         x + 210,
         y + 40,
         723723,
         false
      );
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.fleet_info.ships"), x + 20, y + 86, 723723, false);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.fleet_info.mission"), x + 210, y + 86, 723723, false);
      TaovGUIUtil.drawStringWrapped(g, this.f_96547_, this.fleet.mission.getDisplayText(), 180, x + 210, y + 100, 723723);
   }

   public boolean m_7043_() {
      return false;
   }
}
