package com.verr1.taov.items.economy_daily;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyClaimMissionC2S;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyTrashMissionC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public class EconomyDailyMissionScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.economy_daily_mission";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/taov_daily2.png");
   private static final int WIN_W = 450;
   private static final int WIN_H = 300;
   private static final int COL_WIDTH = 150;
   private static final int REWARD_COL_OFF = 180;
   private final TaovMissionData missions;
   private final EconomyDailyScreen parent;
   private PagedComponent pagedComponent;

   public EconomyDailyMissionScreen(TaovMissionData missions, EconomyDailyScreen parent) {
      super(Component.m_237115_("screen.taov_core.economy_daily_mission.title"));
      this.missions = missions;
      this.parent = parent;
   }

   protected void m_7856_() {
      this.setWindowSize(450, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 60;
      int pcY = y + 100;
      int pcW = 400;
      int pcH = 165;
      this.pagedComponent = new PagedComponent();
      List<TaovMissionUnit> units = this.missions.missions;
      if (units.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (int i = 0; i < units.size(); i++) {
            int index = i;
            TaovMissionUnit unit = units.get(i);
            List<AbstractWidget> widgets = new ArrayList<>();
            int actionY = pcY + pcH - 18;
            IconButton claimBtn = new IconButton(pcX + pcW - 100, actionY, AllIcons.I_CONFIRM);
            claimBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily_mission.claim")));
            claimBtn.withCallback(() -> {
               TaovNetworks.CHANNEL.sendToServer(new EconomyDailyClaimMissionC2S(index));
               Minecraft.m_91087_().m_91152_(null);
            });
            widgets.add(claimBtn);
            IconButton trashBtn = new IconButton(pcX + pcW - 78, actionY, AllIcons.I_TRASH);
            trashBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily_mission.trash")));
            trashBtn.withCallback(() -> {
               TaovNetworks.CHANNEL.sendToServer(new EconomyDailyTrashMissionC2S(index));
               Minecraft.m_91087_().m_91152_(null);
            });
            widgets.add(trashBtn);
            this.pagedComponent
               .addPage(PagedComponent.Page.of(widgets, (g, px, py, mouseX, mouseY, partialTick) -> this.renderMission(g, unit, px, py, mouseX, mouseY)));
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      IconButton backBtn = new IconButton(x + 10, y + 275, AllIcons.I_CONFIG_BACK);
      backBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.economy_daily_mission.back")));
      backBtn.withCallback(() -> Minecraft.m_91087_().m_91152_(this.parent));
      this.m_142416_(backBtn);
   }

   private void renderMission(GuiGraphics g, TaovMissionUnit unit, int x, int y, int mouseX, int mouseY) {
      int color = 8352085;
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily.mission_task"), x, y, 6970692, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily.mission_reward"), x + 180, y, 6970692, false);
      int rowY = y + 16;
      List<Component> taskText = new ArrayList<>();

      for (AbstractMissionTask missionTask : unit.tasks) {
         taskText.addAll(missionTask.getDisplayComponents());
      }

      TaovGUIUtil.drawStringWrapped(g, this.f_96547_, taskText, 150, x, rowY, color);
      List<Component> rewardText = new ArrayList<>();
      List<ItemStack> rewardStacks = new ArrayList<>();

      for (AbstractMissionReward missionReward : unit.rewards) {
         rewardText.addAll(missionReward.getDisplayComponents());
         rewardStacks.addAll(missionReward.getDisplayStacks());
      }

      TaovGUIUtil.drawTextThenItems(g, this.f_96547_, rewardText, rewardStacks, 150, 4, x + 180, rowY, color, mouseX, mouseY);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + 450, y + 300);
      TaovGUIUtil.drawStringCentralized(g, this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily_mission.title"), x + 225, y + 80, 2.25F, 8155483);
      if (this.missions.missions.isEmpty()) {
         TaovGUIUtil.drawStringCentralized(
            g, this.f_96547_, Component.m_237115_("screen.taov_core.economy_daily_mission.empty"), x + 225, y + 100, 1.0F, 8155483
         );
      }

      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
