package com.verr1.taov.blocks.training_institution;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.entities.npcs.crew.CrewAttributes;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.training_institution.TrainingInstituteEndTrainingC2S;
import com.verr1.taov.network.packets.training_institution.TrainingInstituteUpgradeC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class TrainingInstituteScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.training_institute";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private static final int WIN_W = 580;
   private static final int WIN_H = 270;
   private static final int CREW_AREA_W = 370;
   private static final int INFO_PANEL_X_OFF = 385;
   private static final int INFO_PANEL_W = 180;
   private static final int COL_WIDTH = 170;
   private static final int COL_GAP = 12;
   private static final int PER_PAGE = 2;
   private final TrainingInstituteScreenContext ctx;
   private PagedComponent pagedComponent;

   public TrainingInstituteScreen(TrainingInstituteScreenContext ctx) {
      super(Component.m_237115_("screen.taov_core.training_institute.title"));
      this.ctx = ctx;
   }

   public void refresh(List<CrewProperties> crews, int instituteLevel, CrewProfession crewProfession) {
      this.ctx.update(crews, instituteLevel, crewProfession);
      this.m_232761_();
   }

   protected void m_7856_() {
      this.setWindowSize(580, 270);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 10;
      int pcY = y + 46;
      int pcW = 370;
      int pcH = 214;
      this.pagedComponent = new PagedComponent();
      if (this.ctx.crews.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         int pageCount = (this.ctx.crews.size() + 2 - 1) / 2;

         for (int page = 0; page < pageCount; page++) {
            List<AbstractWidget> widgets = new ArrayList<>();
            int baseY = pcY + 8;

            for (int col = 0; col < 2; col++) {
               int crewIndex = page * 2 + col;
               if (crewIndex >= this.ctx.crews.size()) {
                  break;
               }

               CrewProperties cp = this.ctx.crews.get(crewIndex);
               CrewAttributes attrs = cp.crewAttributes;
               int colX = pcX + 6 + col * 182;
               int maxLevel = cp.profession.getMaxProfessionLevel(attrs);
               Label profLabel = new Label(colX, baseY, Component.m_237119_()).withShadow();
               profLabel.text = Component.m_237110_(
                  "screen.taov_core.training_institute.profession",
                  new Object[]{Component.m_237115_("profession.taov_core." + cp.profession.name().toLowerCase())}
               );
               widgets.add(profLabel);
               Label clevernessLabel = new Label(colX, baseY + 14, Component.m_237119_()).withShadow();
               clevernessLabel.text = Component.m_237110_(
                  "screen.taov_core.training_institute.cleverness", new Object[]{String.format("%.1f", attrs.cleverness())}
               );
               widgets.add(clevernessLabel);
               Label strengthLabel = new Label(colX, baseY + 26, Component.m_237119_()).withShadow();
               strengthLabel.text = Component.m_237110_("screen.taov_core.training_institute.strength", new Object[]{String.format("%.1f", attrs.strength())});
               widgets.add(strengthLabel);
               Label swiftnessLabel = new Label(colX, baseY + 38, Component.m_237119_()).withShadow();
               swiftnessLabel.text = Component.m_237110_(
                  "screen.taov_core.training_institute.swiftness", new Object[]{String.format("%.1f", attrs.swiftness())}
               );
               widgets.add(swiftnessLabel);
               Label maxLevelLabel = new Label(colX, baseY + 52, Component.m_237119_()).withShadow();
               maxLevelLabel.text = Component.m_237110_("screen.taov_core.training_institute.max_level", new Object[]{maxLevel});
               widgets.add(maxLevelLabel);
               Label levelLabel = new Label(colX, baseY + 64, Component.m_237119_()).withShadow();
               levelLabel.text = Component.m_237110_("screen.taov_core.training_institute.level", new Object[]{cp.professionLevel});
               widgets.add(levelLabel);
               Label expLabel = new Label(colX, baseY + 76, Component.m_237119_()).withShadow();
               expLabel.text = Component.m_237110_("screen.taov_core.training_institute.experience", new Object[]{cp.experience});
               widgets.add(expLabel);
               Button endBtn = Button.m_253074_(
                     Component.m_237115_("screen.taov_core.training_institute.end_training"),
                     btn -> TaovNetworks.CHANNEL.sendToServer(new TrainingInstituteEndTrainingC2S(this.ctx.pos, crewIndex))
                  )
                  .m_252987_(colX, baseY + 94, 166, 20)
                  .m_253136_();
               widgets.add(endBtn);
            }

            this.pagedComponent.addPage(widgets);
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      int panelX = x + 385;
      int upgradeBtnY = y + 170;
      Button upgradeBtn = Button.m_253074_(
            Component.m_237115_("screen.taov_core.training_institute.upgrade"),
            btn -> TaovNetworks.CHANNEL.sendToServer(new TrainingInstituteUpgradeC2S(this.ctx.pos))
         )
         .m_252987_(panelX + 4, upgradeBtnY, 172, 20)
         .m_253136_();
      this.m_142416_(upgradeBtn);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + 580, y + 270);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.training_institute.title"), x + 14, y + 10, 723723, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.training_institute.crew_count", new Object[]{this.ctx.crews.size()}),
         x + 14,
         y + 24,
         723723,
         false
      );
      int sepX = x + 385 - 6;
      g.m_280509_(sepX, y + 6, sepX + 1, y + 270 - 6, -2009910477);
      int panelX = x + 385;
      int infoY = y + 12;
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.training_institute.info_title"), panelX + 4, infoY, 723723, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.training_institute.level", new Object[]{this.ctx.instituteLevel}),
         panelX + 4,
         infoY + 16,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.training_institute.max_train", new Object[]{TrainingInstituteBlockEntity.getMaxInstituteTrainLevel(this.ctx.instituteLevel)}
         ),
         panelX + 4,
         infoY + 30,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.training_institute.max_crew", new Object[]{this.ctx.maxCrew}),
         panelX + 4,
         infoY + 44,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.training_institute.trains",
            new Object[]{Component.m_237115_("profession.taov_core." + this.ctx.crewProfession.name().toLowerCase())}
         ),
         panelX + 4,
         infoY + 58,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.training_institute.upgrade_cost", new Object[]{this.ctx.upgradeCost()}),
         panelX + 4,
         infoY + 72,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.training_institute.exp_rate", new Object[]{TrainingInstituteBlockEntity.expPerMinute(this.ctx.instituteLevel)}),
         panelX + 4,
         infoY + 86,
         723723,
         false
      );
      if (!this.ctx.crews.isEmpty()) {
         int pcX = x + 10;
         int headerY = y + 34;

         for (int col = 0; col < 2; col++) {
            int colX = pcX + 6 + col * 182;
            g.m_280614_(
               this.f_96547_, Component.m_237110_("screen.taov_core.training_institute.crew_slot", new Object[]{col + 1}), colX, headerY, 4473924, false
            );
         }
      }

      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
