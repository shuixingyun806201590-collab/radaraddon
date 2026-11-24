package com.verr1.taov.blocks.vault_claimer;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public class VaultClaimerScreen extends AbstractSimiScreen {
   BlockPos claimerPos;
   List<BlockPos> positions = new ArrayList<>();
   private TaovTeamVaultData teamVaultData;
   private String team;
   private boolean hasChest;
   int stackSize = 0;
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   public static final String CLAIMER_LANG = "screen.taov_core.vault_claimer";
   private static final int ROWS = 10;
   private int page = 0;
   private double reputation;
   private final List<IconButton> tradeButtons = new ArrayList<>();

   public VaultClaimerScreen(TaovTeamVaultData vaultData, String team, boolean hasChest, BlockPos claimerPos) {
      super(Component.m_237115_("screen.taov_core.vault_claimer"));
      this.team = team;
      this.hasChest = hasChest;
      this.teamVaultData = vaultData;
      this.claimerPos = claimerPos;
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.title = new Label(x + 10, y + 10, Component.m_237113_("Create Shop")).withShadow();
      this.title.text = Component.m_237115_("screen.taov_core.vault_claimer.title");
      this.m_142416_(this.title);
      IconButton claim = new IconButton(x + 335, y + 270, AllIcons.I_CONFIRM);
      claim.withCallback(() -> {
      });
      this.m_142416_(claim);
      this.tradeButtons.add(claim);
      if (!this.teamVaultData.stacks.isEmpty()) {
         this.stackSize = this.teamVaultData.stacks.size();

         for (int i = 0; i < this.stackSize; i++) {
            BlockPos pos = new BlockPos(x + 60 + (int)(Math.random() * 300.0), y + 60 + (int)(Math.random() * 130.0), 0);
            this.positions.add(pos);
         }
      }
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      TaovGUIUtil.drawGraph(TaovGUIUtil.BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.vault_claimer.team", new Object[]{this.team}), x + 120, y + 10, 723723, false);
      g.m_280614_(
         this.f_96547_, Component.m_237110_("screen.taov_core.vault_claimer.vault", new Object[]{this.teamVaultData.vault}), x + 120, y + 22, 723723, false
      );
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.vault_claimer.chest"), x + 210, y + 22, 723723, false);
      if (this.hasChest) {
         g.m_280509_(x + 250, y + 22, x + 258, y + 30, -16206077);
      } else {
         g.m_280509_(x + 250, y + 22, x + 258, y + 30, -2021593);
      }

      List<ItemStack> stacks = this.teamVaultData.stacks;

      for (int i = 0; i < this.stackSize; i++) {
         BlockPos pos = this.positions.get(i);
         this.drawStack(g, stacks.get(i), pos.m_123341_(), pos.m_123342_());
      }

      int rawLootNum = 0;

      for (Integer num : this.teamVaultData.loots.values()) {
         rawLootNum += num;
      }

      int finalLootNum = rawLootNum / 5;
      if (rawLootNum > 0) {
         finalLootNum++;
      }

      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.vault_claimer.loots"), x + 10, y + 215, 15790320, false);
      ItemStack chest = new ItemStack(Blocks.f_50087_);
      int j = 0;

      for (int i = 0; i < finalLootNum; i++) {
         this.drawStack(g, chest, x + j + 12, y + 230);
         j += 7;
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

   private void drawStack(GuiGraphics g, ItemStack stack, int ix, int iy) {
      g.m_280480_(stack, ix, iy);
      g.m_280370_(this.f_96547_, stack, ix, iy);
   }

   public boolean m_7043_() {
      return false;
   }
}
