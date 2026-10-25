package com.verr1.taov.blocks.command_radio;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.compact.xaero.XaeroRadarTerrain;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.command_radio.CommandRadioArtilleryMoveC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioArtilleryTargetC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioAutoModeC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioFollowC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioMoveToPointC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioPatrolPointC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioSetTargetC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioStopC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

public class CommandRadioScreen extends AbstractSimiScreen {
   private static final String LANG = "screen.taov_core.command_radio";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/control_background.png");
   private static final ResourceLocation RADAR_PANEL = new ResourceLocation("taov_core", "textures/gui/military_panel.png");
   private static final ResourceLocation ALLY_ICON = new ResourceLocation("taov_core", "textures/gui/icon_cl_g.png");
   private static final ResourceLocation SELECTED_ALLY_ICON = new ResourceLocation("taov_core", "textures/gui/icon_cl_w.png");
   private static final ResourceLocation ENEMY_ICON = new ResourceLocation("taov_core", "textures/gui/icon_cl_r.png");
   private static final ResourceLocation SELECTED_ENEMY_ICON = new ResourceLocation("taov_core", "textures/gui/icon_cl_o.png");
   private static final int RADAR_SIZE = 300;
   private static final int HALF = 150;
   private static final int MAX_COORD = 1000;
   private static final int HIT_RADIUS = 10;
   private static final int RIGHT_PANEL_W = 160;
   private static final int ICON_SIZE = 10;
   private static final float ICON_BASE_OFFSET = 180.0F;
   private static final boolean XAERO_LOADED = ModList.get().isLoaded("xaeroworldmap");
   private final BlockPos blockPos;
   private final BlockPos worldCenter;
   private final Map<Long, EnemyCommandEntry> enemyPixels;
   private final Map<Long, AllyCommandEntry> allies;
   private final List<Long> allyIds;
   private Long selectedEnemyId = null;
   private PagedComponent pagedComponent;
   private AITargetingTypes targetingMode = AITargetingTypes.MOVE_TO_POINT;

   public CommandRadioScreen(BlockPos blockPos, BlockPos worldCenter, Map<Long, EnemyCommandEntry> enemyPixels, Map<Long, AllyCommandEntry> allies) {
      super(Component.m_237115_("screen.taov_core.command_radio.title"));
      this.blockPos = blockPos;
      this.worldCenter = worldCenter;
      this.enemyPixels = enemyPixels;
      this.allies = allies;
      this.allyIds = new ArrayList<>(allies.keySet());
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
      if (this.allyIds.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (long allyId : this.allyIds) {
            AllyCommandEntry entry = this.allies.get(allyId);
            AIVehicleUnit unit = entry.unit();
            int bx = this.rightX() + 4;
            int by = this.rightY() + 8;
            List<AbstractWidget> widgets = new ArrayList<>();
            Label nameLabel = new Label(bx, by, Component.m_237119_()).withShadow();
            nameLabel.text = Component.m_237115_("ship." + unit.namespace + "." + unit.name);
            widgets.add(nameLabel);
            Button autoBtn = Button.m_253074_(Component.m_237115_("screen.taov_core.command_radio.auto_mode"), btn -> this.sendAutoMode(allyId))
               .m_252987_(bx, by + 20, 60, 20)
               .m_253136_();
            widgets.add(autoBtn);
            this.m_142416_(
               Button.m_253074_(
                     Component.m_237115_("screen.taov_core.command_radio.stop"),
                     btn -> TaovNetworks.CHANNEL.sendToServer(new CommandRadioStopC2S(this.blockPos, allyId))
                  )
                  .m_252987_(bx + 70, by + 20, 60, 20)
                  .m_253136_()
            );
            ResourceLocation icon = new ResourceLocation(unit.namespace, "textures/vehicles/" + unit.name + ".png");
            this.pagedComponent.addPage(PagedComponent.Page.of(widgets, (g, x, y, mouseX, mouseY, pt) -> {
               if (TaovGUIUtil.hasTexture(icon)) {
                  TaovGUIUtil.drawGraph(icon, g, bx, by + 50, bx + 160 - 4, by + 188);
               }
            }));
         }
      }

      this.pagedComponent.init(this.rightX(), this.rightY(), 152, 310, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      int mbx = this.rightX() + 4;
      int mby = this.rightY() + 300 - 97;
      this.m_142416_(
         Button.m_253074_(Component.m_237115_("screen.taov_core.command_radio.mode_manual"), btn -> this.targetingMode = AITargetingTypes.MANUAL)
            .m_252987_(mbx, mby, 60, 20)
            .m_253136_()
      );
      this.m_142416_(
         Button.m_253074_(Component.m_237115_("screen.taov_core.command_radio.mode_patrol_point"), btn -> this.targetingMode = AITargetingTypes.PATROL_POINT)
            .m_252987_(mbx + 70, mby, 60, 20)
            .m_253136_()
      );
      this.m_142416_(
         Button.m_253074_(Component.m_237115_("screen.taov_core.command_radio.mode_move_to_point"), btn -> this.targetingMode = AITargetingTypes.MOVE_TO_POINT)
            .m_252987_(mbx, mby + 25, 60, 20)
            .m_253136_()
      );
      this.m_142416_(
         Button.m_253074_(Component.m_237115_("screen.taov_core.command_radio.mode_artillery"), btn -> this.targetingMode = AITargetingTypes.ARTILLERY_SUPPORT)
            .m_252987_(mbx + 70, mby + 25, 60, 20)
            .m_253136_()
      );

      for (int i = 0; i < 5; i++) {
         int slot = i + 1;
         this.m_142416_(Button.m_253074_(Component.m_237113_(String.valueOf(slot)), btn -> {
            Long allyId = this.currentAllyId();
            if (allyId != null) {
               TaovNetworks.CHANNEL.sendToServer(new CommandRadioFollowC2S(this.blockPos, allyId, slot));
            }
         }).m_252987_(mbx + i * 21, mby + 62, 18, 20).m_253136_());
      }
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      TaovGUIUtil.drawGraph(BACKGROUND, g, this.guiLeft - 32, this.guiTop, this.guiLeft + this.windowWidth, this.guiTop + this.windowHeight);
      this.renderRadar(g);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.command_radio.current_mode",
            new Object[]{Component.m_237115_("screen.taov_core.command_radio.mode." + this.targetingMode.name().toLowerCase())}
         ),
         this.rightX() + 4,
         this.rightY() + 300 - 112,
         -171,
         true
      );
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.command_radio.follow"), this.rightX() + 4, this.rightY() + 300 - 48, -171, true);
   }

   private void renderRadar(GuiGraphics g) {
      int cx = this.radarCX();
      int cy = this.radarCY();
      TaovGUIUtil.drawGraph(RADAR_PANEL, g, this.radarX() - 6, this.radarY() - 6, this.radarX() + 300 + 6, this.radarY() + 300 + 6);
      if (XAERO_LOADED) {
         XaeroRadarTerrain.render(g, this.radarX(), this.radarY(), 300, this.worldCenter.m_123341_(), this.worldCenter.m_123343_(), 1000);
      }

      g.m_280509_(cx, this.radarY(), cx + 1, this.radarY() + 300, -1);
      g.m_280509_(this.radarX(), cy, this.radarX() + 300, cy + 1, -1);
      g.m_280056_(this.f_96547_, "N", cx - 6, this.radarY() + 2, -1, false);
      g.m_280056_(this.f_96547_, "S", cx - 6, this.radarY() + 300 - 10, -1, false);
      g.m_280056_(this.f_96547_, "W", this.radarX() + 2, cy - 10, -1, false);
      g.m_280056_(this.f_96547_, "E", this.radarX() + 300 - 8, cy - 10, -1, false);
      g.m_280056_(this.f_96547_, "1000m", cx + 4, this.radarY() + 2, -1, false);

      for (Entry<Long, EnemyCommandEntry> e : this.enemyPixels.entrySet()) {
         EnemyCommandEntry entry = e.getValue();
         BlockPos ep = entry.pixel();
         ResourceLocation icon = e.getKey().equals(this.selectedEnemyId) ? SELECTED_ENEMY_ICON : ENEMY_ICON;
         this.drawShipIcon(g, icon, this.radarX() + ep.m_123341_(), this.radarY() + ep.m_123342_(), entry.heading());
      }

      Long currentAllyId = this.currentAllyId();

      for (long allyId : this.allyIds) {
         if (!Long.valueOf(allyId).equals(currentAllyId)) {
            AllyCommandEntry entry = this.allies.get(allyId);
            if (entry != null) {
               this.drawShipIcon(g, ALLY_ICON, this.radarX() + entry.pixel().m_123341_(), this.radarY() + entry.pixel().m_123342_(), entry.heading());
            }
         }
      }

      if (currentAllyId != null) {
         AllyCommandEntry entry = this.allies.get(currentAllyId);
         if (entry != null) {
            this.drawShipIcon(g, SELECTED_ALLY_ICON, this.radarX() + entry.pixel().m_123341_(), this.radarY() + entry.pixel().m_123342_(), entry.heading());
         }
      }
   }

   private void drawShipIcon(GuiGraphics g, ResourceLocation icon, int px, int py, float heading) {
      int half = 5;
      TaovGUIUtil.drawGraph(icon, g, px - half, py - half, px - half + 10, py - half + 10, heading + 180.0F);
   }

   public boolean m_6375_(double mouseX, double mouseY, int button) {
      int relX = (int)mouseX - this.radarX();
      int relY = (int)mouseY - this.radarY();
      if (relX >= 0 && relX < 300 && relY >= 0 && relY < 300) {
         this.handleRadarClick(relX, relY);
         return true;
      } else {
         return super.m_6375_(mouseX, mouseY, button);
      }
   }

   private void handleRadarClick(int relX, int relY) {
      int hitAllyPage = this.hitTestAlly(relX, relY);
      if (hitAllyPage != -1) {
         this.pagedComponent.goToPage(hitAllyPage);
      } else {
         Long allyId = this.currentAllyId();
         if (this.targetingMode == AITargetingTypes.PATROL_POINT) {
            this.selectedEnemyId = null;
            if (allyId != null) {
               TaovNetworks.CHANNEL.sendToServer(new CommandRadioPatrolPointC2S(this.blockPos, allyId, new BlockPos(relX, relY, 0)));
            }
         } else if (this.targetingMode == AITargetingTypes.MOVE_TO_POINT) {
            this.selectedEnemyId = null;
            if (allyId != null) {
               TaovNetworks.CHANNEL.sendToServer(new CommandRadioMoveToPointC2S(this.blockPos, allyId, new BlockPos(relX, relY, 0)));
            }
         } else if (this.targetingMode == AITargetingTypes.ARTILLERY_SUPPORT) {
            long hitId = this.hitTestEnemy(relX, relY);
            if (hitId != -1L) {
               this.selectedEnemyId = hitId;
               if (allyId != null) {
                  TaovNetworks.CHANNEL.sendToServer(new CommandRadioArtilleryTargetC2S(this.blockPos, allyId, hitId));
               }
            } else {
               this.selectedEnemyId = null;
               if (allyId != null) {
                  TaovNetworks.CHANNEL.sendToServer(new CommandRadioArtilleryMoveC2S(this.blockPos, allyId, new BlockPos(relX, relY, 0)));
               }
            }
         } else if (this.targetingMode == AITargetingTypes.MANUAL) {
            long bestId = this.hitTestEnemy(relX, relY);
            if (bestId == -1L) {
               this.selectedEnemyId = null;
            } else {
               this.selectedEnemyId = bestId;
               if (allyId != null) {
                  TaovNetworks.CHANNEL.sendToServer(new CommandRadioSetTargetC2S(this.blockPos, allyId, this.selectedEnemyId));
               }
            }
         }
      }
   }

   private long hitTestEnemy(int relX, int relY) {
      long bestId = -1L;
      int bestDist = 11;

      for (Entry<Long, EnemyCommandEntry> e : this.enemyPixels.entrySet()) {
         BlockPos ep = e.getValue().pixel();
         int dx = relX - ep.m_123341_();
         int dy = relY - ep.m_123342_();
         int dist = (int)Math.sqrt((double)(dx * dx + dy * dy));
         if (dist <= 10 && dist < bestDist) {
            bestDist = dist;
            bestId = e.getKey();
         }
      }

      return bestId;
   }

   private int hitTestAlly(int relX, int relY) {
      int bestPage = -1;
      int bestDist = 11;

      for (int page = 0; page < this.allyIds.size(); page++) {
         AllyCommandEntry entry = this.allies.get(this.allyIds.get(page));
         if (entry != null) {
            BlockPos ap = entry.pixel();
            int dx = relX - ap.m_123341_();
            int dy = relY - ap.m_123342_();
            int dist = (int)Math.sqrt((double)(dx * dx + dy * dy));
            if (dist <= 10 && dist < bestDist) {
               bestDist = dist;
               bestPage = page;
            }
         }
      }

      return bestPage;
   }

   private void sendAutoMode(long allyId) {
      TaovNetworks.CHANNEL.sendToServer(new CommandRadioAutoModeC2S(this.blockPos, allyId));
   }

   private Long currentAllyId() {
      if (this.allyIds.isEmpty()) {
         return null;
      } else {
         int page = this.pagedComponent != null ? this.pagedComponent.getCurrentPage() : 0;
         return page >= 0 && page < this.allyIds.size() ? this.allyIds.get(page) : null;
      }
   }

   public boolean m_7043_() {
      return false;
   }
}
