package com.verr1.taov.blocks.safe_harbor;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.safe_harbor.SafeHarborAcceptMissionC2S;
import com.verr1.taov.network.packets.safe_harbor.SafeHarborSetHarborC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class SafeHarborScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.safe_harbor";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private static final int DIVIDER = 200;
   private final BlockPos pos;
   private final TaovSafeSpotData data;
   private List<TaovMissionUnit> missions;
   private PagedComponent pagedComponent;

   public SafeHarborScreen(BlockPos pos, TaovSafeSpotData data, List<TaovMissionUnit> missions) {
      super(Component.m_237115_("screen.taov_core.safe_harbor.title"));
      this.pos = pos;
      this.data = data;
      this.missions = new ArrayList<>(missions);
   }

   public void refresh(List<TaovMissionUnit> missions) {
      this.missions = new ArrayList<>(missions);
      this.m_232761_();
   }

   protected void m_7856_() {
      this.setWindowSize(500, 240);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 200 + 5;
      int pcY = y + 28;
      int pcW = this.windowWidth - 200 - 10;
      int pcH = 200;
      this.pagedComponent = new PagedComponent();
      if (this.missions.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (int i = 0; i < this.missions.size(); i++) {
            int missionIndex = i;
            TaovMissionUnit mission = this.missions.get(i);
            List<AbstractWidget> widgets = new ArrayList<>();
            int lx = pcX + 4;
            int ly = pcY + 4;
            Label tasksLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
            tasksLbl.text = Component.m_237115_("screen.taov_core.safe_harbor.tasks");
            widgets.add(tasksLbl);
            ly += 12;

            for (AbstractMissionTask task : mission.tasks) {
               for (Component line : task.getDisplayComponents(false)) {
                  Label l = new Label(lx + 4, ly, Component.m_237119_()).withShadow();
                  l.text = line;
                  widgets.add(l);
                  ly += 10;
               }
            }

            ly += 4;
            Label rewardsLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
            rewardsLbl.text = Component.m_237115_("screen.taov_core.safe_harbor.rewards");
            widgets.add(rewardsLbl);
            ly += 12;

            for (AbstractMissionReward reward : mission.rewards) {
               for (Component line : reward.getDisplayComponents()) {
                  Label l = new Label(lx + 4, ly, Component.m_237119_()).withShadow();
                  l.text = line;
                  widgets.add(l);
                  ly += 10;
               }
            }

            int btnY = pcY + pcH - 42;
            Button acceptBtn = Button.m_253074_(
                  Component.m_237115_("screen.taov_core.safe_harbor.accept"),
                  btn -> TaovNetworks.CHANNEL.sendToServer(new SafeHarborAcceptMissionC2S(this.pos, missionIndex))
               )
               .m_252987_(lx, btnY, 80, 20)
               .m_253136_();
            widgets.add(acceptBtn);
            this.pagedComponent.addPage(widgets);
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      Button setHarborBtn = Button.m_253074_(
            Component.m_237115_("screen.taov_core.safe_harbor.set_harbor"), btn -> TaovNetworks.CHANNEL.sendToServer(new SafeHarborSetHarborC2S(this.pos))
         )
         .m_252987_(this.guiLeft + 24, this.guiTop + 95, 130, 20)
         .m_253136_();
      this.m_142416_(setHarborBtn);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + this.windowWidth, y + this.windowHeight);
      g.m_280509_(x + 200, y + 5, x + 200 + 1, y + this.windowHeight - 5, -8355712);
      int lx = x + 24;
      int ly = y + 10;
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.safe_harbor.title"), lx, ly, 723723, false);
      ly += 18;
      if (this.data != null) {
         g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.safe_harbor.name", new Object[]{this.data.name}), lx, ly, 3355443, false);
         ly += 12;
         g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.safe_harbor.level", new Object[]{this.data.harborLevel}), lx, ly, 3355443, false);
         ly += 12;
         g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.safe_harbor.range", new Object[]{this.data.range}), lx, ly, 3355443, false);
         ly += 12;
         g.m_280614_(
            this.f_96547_,
            Component.m_237110_("screen.taov_core.safe_harbor.progress", new Object[]{(int)(this.data.upgradeProgress * 100.0)}),
            lx,
            ly,
            3355443,
            false
         );
         ly += 12;
      }

      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.safe_harbor.available", new Object[]{this.missions.size()}), lx, ly, 3355443, false);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
