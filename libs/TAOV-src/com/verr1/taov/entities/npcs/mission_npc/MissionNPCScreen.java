package com.verr1.taov.entities.npcs.mission_npc;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.npc.mission.MissionNPCClaimC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class MissionNPCScreen extends AbstractSimiScreen {
   private final int entityId;
   private List<TaovMissionUnit> missions = new ArrayList<>();
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   public static final String MISSION_NPC_LANG = "screen.taov_core.mission_npc";
   private static final int ROWS = 3;
   private int page = 0;
   private final List<IconButton> tradeButtons = new ArrayList<>();

   public MissionNPCScreen(int entityId, List<TaovMissionUnit> offers) {
      super(Component.m_237115_("screen.taov_core.mission_npc"));
      this.entityId = entityId;
      this.missions = offers;
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.title = new Label(x + 10, y + 10, Component.m_237113_("Create Shop")).withShadow();
      this.title.text = Component.m_237115_("screen.taov_core.mission_npc.title");
      this.m_142416_(this.title);
      this.prevBtn = new IconButton(x + 10, y + 270, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 32, y + 270, AllIcons.I_MTD_RIGHT);
      this.prevBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.mission_npc.prev")));
      this.nextBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.mission_npc.next")));
      this.prevBtn.withCallback(() -> {
         if (this.page > 0) {
            this.page--;
         }

         this.updatePageLabel();
      });
      this.nextBtn.withCallback(() -> {
         if ((this.page + 1) * 3 < this.missions.size()) {
            this.page++;
         }

         this.updatePageLabel();
      });
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.pageLabel = new Label(x + 60, y + 272, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
   }

   private void updatePageLabel() {
      int totalPages = Math.max(1, (this.missions.size() + 3 - 1) / 3);
      this.page = Math.min(this.page, totalPages - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + totalPages);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      TaovGUIUtil.drawGraph(TaovGUIUtil.BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.mission_npc.task"), x + 55, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.mission_npc.reward"), x + 205, y + 30, 723723, false);
      int start = this.page * 3;
      int end = Math.min(start + 3, this.missions.size());
      int rowY = y + 46;
      this.tradeButtons.forEach(x$0 -> this.m_169411_(x$0));
      this.tradeButtons.clear();

      for (int i = start; i < end; i++) {
         TaovMissionUnit mission = this.missions.get(i);
         int index = i;
         int k = 2;
         TaovGUIUtil.drawGraph(TaovGUIUtil.MISSION_BAR, g, x + 10, rowY, x + 330, rowY + 72);
         int sellX = x + 14;
         int buyX = x + 70;

         for (AbstractMissionTask missionTask : mission.tasks) {
            for (Component component : missionTask.getDisplayComponents(false)) {
               g.m_280614_(this.f_96547_, component, x + 35, rowY + k, 16185078, false);
               k += 11;
            }
         }

         int j = 2;

         for (AbstractMissionReward missionReward : mission.rewards) {
            List<ItemStack> stacks = missionReward.getDisplayStacks();
            List<Component> text = missionReward.getDisplayComponents();
            boolean hasStack = false;
            int m = 0;

            for (ItemStack stack : stacks) {
               this.drawStackWithText(g, stack, "", x + 185 + m, rowY + j);
               if (isMouseIn(mouseX, mouseY, x + 185 + m, rowY + j, 16, 16)) {
                  g.m_280153_(this.f_96547_, stack, mouseX, mouseY);
               }

               m += 20;
               hasStack = true;
            }

            if (hasStack) {
               j += 20;
            }

            for (Component component : text) {
               g.m_280614_(this.f_96547_, component, x + 185, rowY + j, 16185078, false);
               j += 11;
            }
         }

         int bx = x + 315;
         int by = rowY - 1;
         IconButton claim = new IconButton(x + 355, rowY + 25, AllIcons.I_CONFIRM);
         claim.withCallback(() -> {
            TaovNetworks.CHANNEL.sendToServer(new MissionNPCClaimC2S(this.entityId, index));
            Minecraft.m_91087_().m_91152_(null);
         });
         this.m_142416_(claim);
         this.tradeButtons.add(claim);
         rowY += 71;
      }
   }

   private static boolean isMouseIn(int mx, int my, int left, int top, int w, int h) {
      return mx >= left && mx < left + w && my >= top && my < top + h;
   }

   private void drawStackWithText(GuiGraphics g, ItemStack stack, String text, int ix, int iy) {
      g.m_280480_(stack, ix, iy);
      g.m_280370_(this.f_96547_, stack, ix, iy);
      g.m_280056_(this.f_96547_, text, ix + 22, iy + 4, 15658734, false);
   }

   public boolean m_7043_() {
      return false;
   }
}
