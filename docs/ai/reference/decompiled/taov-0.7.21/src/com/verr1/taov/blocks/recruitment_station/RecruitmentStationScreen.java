package com.verr1.taov.blocks.recruitment_station;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.entities.npcs.crew.CrewAttributes;
import com.verr1.taov.entities.npcs.crew.RecruitableCrew;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.recruitment_station.RecruitStationRecruitC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class RecruitmentStationScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.recruitment_station";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private final BlockPos pos;
   private List<RecruitableCrew> crew;
   private PagedComponent pagedComponent;
   private static final int PER_PAGE = 3;
   private static final int COL_WIDTH = 130;
   private static final int COL_GAP = 10;

   public RecruitmentStationScreen(BlockPos pos, List<RecruitableCrew> crew) {
      super(Component.m_237115_("screen.taov_core.recruitment_station.title"));
      this.pos = pos;
      this.crew = new ArrayList<>(crew);
   }

   public void refresh(List<RecruitableCrew> newCrew) {
      this.crew = new ArrayList<>(newCrew);
      this.m_232761_();
   }

   protected void m_7856_() {
      this.setWindowSize(460, 240);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 15;
      int pcY = y + 50;
      int pcW = 430;
      int pcH = 170;
      this.pagedComponent = new PagedComponent();
      if (this.crew.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         int pageCount = (this.crew.size() + 3 - 1) / 3;

         for (int page = 0; page < pageCount; page++) {
            List<AbstractWidget> widgets = new ArrayList<>();
            int baseY = pcY + 6;

            for (int col = 0; col < 3; col++) {
               int crewIndex = page * 3 + col;
               if (crewIndex >= this.crew.size()) {
                  break;
               }

               RecruitableCrew rc = this.crew.get(crewIndex);
               CrewAttributes attrs = rc.crewProperties.crewAttributes;
               int colX = pcX + 8 + col * 140;
               Label priceLabel = new Label(colX, baseY, Component.m_237119_()).withShadow();
               priceLabel.text = Component.m_237110_("screen.taov_core.recruitment_station.price", new Object[]{rc.price});
               widgets.add(priceLabel);
               Label clevernessLabel = new Label(colX, baseY + 16, Component.m_237119_()).withShadow();
               clevernessLabel.text = Component.m_237110_(
                  "screen.taov_core.recruitment_station.cleverness", new Object[]{String.format("%.1f", attrs.cleverness())}
               );
               widgets.add(clevernessLabel);
               Label strengthLabel = new Label(colX, baseY + 30, Component.m_237119_()).withShadow();
               strengthLabel.text = Component.m_237110_("screen.taov_core.recruitment_station.strength", new Object[]{String.format("%.1f", attrs.strength())});
               widgets.add(strengthLabel);
               Label swiftnessLabel = new Label(colX, baseY + 44, Component.m_237119_()).withShadow();
               swiftnessLabel.text = Component.m_237110_(
                  "screen.taov_core.recruitment_station.swiftness", new Object[]{String.format("%.1f", attrs.swiftness())}
               );
               widgets.add(swiftnessLabel);
               Button recruitBtn = Button.m_253074_(
                     Component.m_237115_("screen.taov_core.recruitment_station.recruit"),
                     btn -> TaovNetworks.CHANNEL.sendToServer(new RecruitStationRecruitC2S(this.pos, crewIndex))
                  )
                  .m_252987_(colX, baseY + 62, 70, 20)
                  .m_253136_();
               widgets.add(recruitBtn);
            }

            this.pagedComponent.addPage(widgets);
         }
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
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.recruitment_station.title"), x + 20, y + 20, 723723, false);
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.recruitment_station.candidates", new Object[]{this.crew.size()}), x + 20, y + 36, 723723, false
      );
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
