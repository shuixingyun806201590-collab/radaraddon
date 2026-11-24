package com.verr1.taov.foundation.client;

import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmetBlock;
import com.verr1.taov.util.TaovBallisticUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public final class BallisticInfoDisplay implements IGuiOverlay {
   private static int refreshCounter = 0;
   private static double distance = 0.0;
   public static final BallisticInfoDisplay INSTANCE = new BallisticInfoDisplay();

   private BallisticInfoDisplay() {
   }

   public void render(ForgeGui forgeGui, GuiGraphics guiGraphics, float v, int sw, int sh) {
      Minecraft mc = Minecraft.m_91087_();
      LocalPlayer p = mc.f_91074_;
      if (p != null) {
         ItemStack helmet = p.m_6844_(EquipmentSlot.HEAD);
         if (!helmet.m_41619_()) {
            if (helmet.m_150930_(((BallisticHelmetBlock)TaovWeaponBlocks.BALLISTIC_HELMET.get()).m_5456_())) {
               float ft = mc.m_91296_();
               float pitch = -Mth.m_14179_(ft, p.f_19860_, p.m_146909_());
               int cw = sw / 2;
               int ch = sh / 2;
               int x = cw + 20;
               int y = ch + 20;
               if (refreshCounter < 12) {
                  refreshCounter++;
               } else {
                  BallisticInfoDisplay.BallParams params = readBallParams(helmet);
                  distance = TaovBallisticUtils.solveW(0.0, Math.toRadians((double)pitch), params.gravity, params.v0, params.drag);
                  refreshCounter = 0;
               }

               guiGraphics.m_280056_(mc.f_91062_, String.format("Pitch: %.1f°", pitch), x, y, 16777215, true);
               guiGraphics.m_280056_(mc.f_91062_, String.format("Dist: %.1fm", distance), x, y + 10, 16777215, true);
            }
         }
      }
   }

   private static BallisticInfoDisplay.BallParams readBallParams(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      if (tag == null) {
         return new BallisticInfoDisplay.BallParams(160.0, 0.99, 0.05);
      } else {
         CompoundTag root = tag.m_128469_("Ballistics");
         double v0 = root.m_128441_("v0") ? root.m_128459_("v0") : 160.0;
         double drag = root.m_128441_("drag") ? root.m_128459_("drag") : 0.99;
         double bou = root.m_128441_("gravity") ? root.m_128459_("gravity") : 0.05;
         return new BallisticInfoDisplay.BallParams(v0, drag, bou);
      }
   }

   private static record BallParams(double v0, double drag, double gravity) {
   }
}
