package com.verr1.taov.blocks.deploy_radio;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.compact.xaero.XaeroRadarTerrain;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.deploy_radio.DeployRadioDeployC2S;
import com.verr1.taov.network.packets.deploy_radio.DeployRadioRetireC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

public class DeployRadioScreen extends AbstractSimiScreen {
   private static final String LANG = "screen.taov_core.deploy_radio";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/control_background.png");
   private static final ResourceLocation RADAR_PANEL = new ResourceLocation("taov_core", "textures/gui/military_panel.png");
   private static final boolean XAERO_LOADED = ModList.get().isLoaded("xaeroworldmap");
   private static final int RADAR_SIZE = 300;
   private static final int HALF = 150;
   private static final int MAX_COORD = 500;
   private static int DEAD_AREA = 25;
   private static final int RIGHT_PANEL_W = 160;
   private final BlockPos blockPos;
   private final BlockPos worldCenter;
   private final List<BlockPos> enemyPixels;
   private final List<AIVehicleUnit> vehicles;
   private final Map<String, Integer> counts;
   private BlockPos selectedPixel = null;
   private PagedComponent pagedComponent;

   public DeployRadioScreen(BlockPos blockPos, BlockPos worldCenter, List<BlockPos> enemyPixels, List<AIVehicleUnit> vehicles, Map<String, Integer> counts) {
      super(Component.m_237115_("screen.taov_core.deploy_radio.title"));
      this.blockPos = blockPos;
      this.worldCenter = worldCenter;
      this.enemyPixels = new ArrayList<>(enemyPixels);
      this.vehicles = new ArrayList<>(vehicles);
      this.counts = counts;
   }

   private int radarX() {
      return this.guiLeft + 8;
   }

   private int radarY() {
      return this.guiTop + 12;
   }

   private int radarCX() {
      return this.radarX() + 150;
   }

   private int radarCY() {
      return this.radarY() + 150;
   }

   private int rightX() {
      return this.radarX() + 300 + 12;
   }

   private int rightY() {
      return this.guiTop + 12;
   }

   protected void m_7856_() {
      int totalW = 488;
      int totalH = 336;
      this.setWindowSize(totalW, totalH);
      super.m_7856_();
      this.pagedComponent = new PagedComponent();
      if (this.vehicles.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (int i = 0; i < this.vehicles.size(); i++) {
            AIVehicleUnit unit = this.vehicles.get(i);
            List<AbstractWidget> widgets = new ArrayList<>();
            int bx = this.rightX() + 4;
            int by = this.rightY() + 8;
            int remaining = this.counts.getOrDefault(unit.namespace + "." + unit.name, 0);
            Label nameLabel = new Label(bx, by, Component.m_237119_()).withShadow();
            nameLabel.text = Component.m_237115_("ship." + unit.namespace + "." + unit.name);
            widgets.add(nameLabel);
            Label numberLabel = new Label(bx, by + 15, Component.m_237119_()).withShadow();
            numberLabel.text = Component.m_237110_("screen.taov_core.deploy_radio.number", new Object[]{remaining});
            widgets.add(numberLabel);
            Button deployBtn = Button.m_253074_(Component.m_237115_("screen.taov_core.deploy_radio.deploy"), btn -> this.tryDeploy(unit))
               .m_252987_(bx, by + 50, 80, 20)
               .m_253136_();
            widgets.add(deployBtn);
            Button retireBtn = Button.m_253074_(
                  Component.m_237115_("screen.taov_core.deploy_radio.retire"),
                  btn -> TaovNetworks.CHANNEL.sendToServer(new DeployRadioRetireC2S(this.blockPos, unit))
               )
               .m_252987_(bx + 80, by - 2, 40, 20)
               .m_253136_();
            widgets.add(retireBtn);
            ResourceLocation icon = new ResourceLocation(unit.namespace, "textures/vehicles/" + unit.name + ".png");
            this.pagedComponent.addPage(PagedComponent.Page.of(widgets, (g, x, y, mouseX, mouseY, pt) -> {
               if (TaovGUIUtil.hasTexture(icon)) {
                  TaovGUIUtil.drawGraph(icon, g, bx, by + 90, bx + 150, by + 240);
               }
            }));
         }
      }

      this.pagedComponent.init(this.rightX(), this.rightY(), 152, 292, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x - 32, y, x + this.windowWidth, y + this.windowHeight);
      this.renderRadar(g);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   private void renderRadar(GuiGraphics g) {
      int cx = this.radarCX();
      int cy = this.radarCY();
      TaovGUIUtil.drawGraph(RADAR_PANEL, g, this.radarX() - 6, this.radarY() - 6, this.radarX() + 300 + 6, this.radarY() + 300 + 6);
      if (XAERO_LOADED) {
         XaeroRadarTerrain.render(g, this.radarX(), this.radarY(), 300, this.worldCenter.m_123341_(), this.worldCenter.m_123343_(), 500);
      }

      g.m_280509_(cx, this.radarY(), cx + 1, this.radarY() + 300, -1);
      g.m_280509_(this.radarX(), cy, this.radarX() + 300, cy + 1, -1);
      g.m_280056_(this.f_96547_, "N", cx - 6, this.radarY() + 2, -1, false);
      g.m_280056_(this.f_96547_, "S", cx - 6, this.radarY() + 300 - 10, -1, false);
      g.m_280056_(this.f_96547_, "W", this.radarX() + 2, cy - 10, -1, false);
      g.m_280056_(this.f_96547_, "E", this.radarX() + 300 - 8, cy - 10, -1, false);
      g.m_280056_(this.f_96547_, "500m", cx + 4, this.radarY() + 2, -1, false);
      g.m_280056_(this.f_96547_, "500m", this.radarX() + 300 - 18, cy + 5, -1, false);

      for (BlockPos ep : this.enemyPixels) {
         int px = this.radarX() + ep.m_123341_();
         int py = this.radarY() + ep.m_123342_();
         TaovGUIUtil.drawSquare(px, py, 5, new Color(255, 32, 32, 224), g);
      }

      if (this.selectedPixel != null) {
         int px = this.radarX() + this.selectedPixel.m_123341_();
         int py = this.radarY() + this.selectedPixel.m_123342_();
         TaovGUIUtil.drawSquare(px, py, 5, new Color(255, 255, 255, 255), g);
      }

      int dl = cx - DEAD_AREA;
      int dt = cy - DEAD_AREA;
      int dr = cx + DEAD_AREA;
      int db = cy + DEAD_AREA;
      int deadColor = -1057013696;
      g.m_280509_(dl, dt, dr, dt + 1, deadColor);
      g.m_280509_(dl, db - 1, dr, db, deadColor);
      g.m_280509_(dl, dt, dl + 1, db, deadColor);
      g.m_280509_(dr - 1, dt, dr, db, deadColor);
   }

   public boolean m_6375_(double mouseX, double mouseY, int button) {
      int relX = (int)mouseX - this.radarX();
      int relY = (int)mouseY - this.radarY();
      if (relX >= 0 && relX < 300 && relY >= 0 && relY < 300) {
         this.selectedPixel = new BlockPos(relX, relY, 0);
         return true;
      } else {
         return super.m_6375_(mouseX, mouseY, button);
      }
   }

   private void tryDeploy(AIVehicleUnit unit) {
      if (this.selectedPixel != null) {
         int offsetX = Math.abs(this.selectedPixel.m_123341_() - 150);
         int offsetY = Math.abs(this.selectedPixel.m_123342_() - 150);
         if (offsetX > DEAD_AREA || offsetY > DEAD_AREA) {
            TaovNetworks.CHANNEL.sendToServer(new DeployRadioDeployC2S(this.blockPos, unit, this.selectedPixel));
         }
      }
   }

   public boolean m_7043_() {
      return false;
   }
}
