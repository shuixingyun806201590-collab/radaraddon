package com.verr1.taov.foundation.client.info_display;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class GridGuiObject<T extends BlockEntity> {
   protected int cachedProgress = 0;
   protected float cachedNumber = -1.0F;
   protected float cachedNumber2 = -1.0F;
   private final BlockPos boundPosition;
   private final Font font = Minecraft.m_91087_().f_91062_;

   protected GridGuiObject(@NotNull BlockPos boundPosition) {
      this.boundPosition = boundPosition;
   }

   protected abstract ItemStack renderStack();

   protected abstract Color barColor();

   protected abstract int layoutPriority();

   protected BlockPos boundPosition() {
      return this.boundPosition;
   }

   protected abstract Class<T> clazz();

   protected abstract int barProgress(@Nullable T var1);

   protected abstract float numberProgress(@Nullable T var1);

   protected float numberProgress2(@Nullable T blockEntity) {
      return -1.0F;
   }

   protected Level level() {
      return Minecraft.m_91087_().f_91073_;
   }

   @Nullable
   protected T blockEntity() {
      return (T)BlockEntityGetter.getLevelBlockEntityAt(this.level(), this.boundPosition(), this.clazz()).orElse(null);
   }

   public boolean isValid() {
      return this.blockEntity() != null;
   }

   public int radius() {
      return 10;
   }

   protected void tick() {
      this.cachedProgress = this.barProgress(this.blockEntity());
      this.cachedNumber = this.numberProgress(this.blockEntity());
      this.cachedNumber2 = this.numberProgress2(this.blockEntity());
   }

   public void renderAt(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenX, int screenY) {
      int r = this.radius();
      int centerX = screenX + r;
      int centerY = screenY + r;
      int outerRadius = r;
      int innerRadius = r - 2;
      int color = this.barColor().getRGB();
      double progressFraction = (double)this.cachedProgress / 100.0;
      double maxPath = 4.0 * progressFraction;

      for (int x = -r; x <= outerRadius; x++) {
         for (int y = -outerRadius; y <= outerRadius; y++) {
            double dx = (double)x + 0.5;
            double dy = (double)y + 0.5;
            double dist = Math.max(Math.abs(dx), Math.abs(dy));
            if (dist >= (double)innerRadius && dist <= (double)outerRadius) {
               double pathPos = pathPos(dy, dx, outerRadius);
               if (pathPos <= maxPath) {
                  graphics.m_280509_(centerX + x, centerY + y, centerX + x + 1, centerY + y + 1, color);
               }
            }
         }
      }

      ItemStack stack = this.renderStack();
      if (!stack.m_41619_()) {
         graphics.m_280480_(stack, screenX + 2, screenY + 2);
      }

      graphics.m_280168_().m_85836_();
      graphics.m_280168_().m_252880_(0.0F, 0.0F, 400.0F);
      if (this.cachedNumber > 0.0F) {
         graphics.m_280488_(this.font, String.format("%.1f", this.cachedNumber), screenX + 2, screenY + 9, 16777215);
      }

      if (this.cachedNumber2 > 0.0F) {
         graphics.m_280488_(this.font, String.format("%.1f", this.cachedNumber2), screenX + 2, screenY + 1, 16777045);
      }

      graphics.m_280168_().m_85849_();
   }

   private static double pathPos(double dy, double dx, int outerRadius) {
      double pathPos = 0.0;
      if (Math.abs(dy) >= Math.abs(dx)) {
         if (dy < 0.0) {
            pathPos = (dx + (double)outerRadius) / (2.0 * (double)outerRadius);
         } else {
            pathPos = 2.0 + ((double)outerRadius - dx) / (2.0 * (double)outerRadius);
         }
      } else if (dx > 0.0) {
         pathPos = 1.0 + (dy + (double)outerRadius) / (2.0 * (double)outerRadius);
      } else {
         pathPos = 3.0 + ((double)outerRadius - dy) / (2.0 * (double)outerRadius);
      }

      return pathPos;
   }
}
