package com.verr1.taov.foundation.client.hud.objects;

import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

public class BallisticCompassGuiObject {
   private static final int TOTAL_RANGE_DEGREES = 60;
   private static final int HALF_RANGE_DEGREES = 30;
   private static final double MAJOR_TICK_INTERVAL_DEGREES = 15.0;
   private static final float TEXT_SCALE = 0.55F;
   private static final Color PLAYER_TICK_COLOR = new Color(165, 245, 255, 220);
   private static final Color PLAYER_TEXT_COLOR = new Color(190, 250, 255, 220);
   private static final Color PLAYER_CURSOR_COLOR = new Color(200, 255, 255, 230);
   private static final Color SHIP_TICK_COLOR = new Color(140, 245, 140, 220);
   private static final Color SHIP_TEXT_COLOR = new Color(170, 255, 170, 220);
   private static final Color SHIP_CURSOR_COLOR = new Color(255, 225, 130, 230);

   public void render(
      GuiGraphics graphics, int screenWidth, int screenHeight, double playerHeadingDeg, double shipHeadingDeg, boolean showShipTape, boolean showShipCursor
   ) {
      Font font = Minecraft.m_91087_().f_91062_;
      int centerX = screenWidth / 2;
      int top = Math.max(10, screenHeight / 30);
      int width = Math.max(120, Math.min(280, screenWidth - 36));
      int halfWidth = width / 2;
      int playerAxisY = top + 4;
      this.renderTape(
         graphics, font, centerX, halfWidth, playerAxisY, playerHeadingDeg, true, PLAYER_TICK_COLOR, PLAYER_TEXT_COLOR, PLAYER_CURSOR_COLOR, "VIEW"
      );
      if (showShipTape) {
         int shipAxisY = playerAxisY + 20;
         this.renderTape(
            graphics, font, centerX, halfWidth, shipAxisY, shipHeadingDeg, showShipCursor, SHIP_TICK_COLOR, SHIP_TEXT_COLOR, SHIP_CURSOR_COLOR, "SHIP"
         );
      }
   }

   private void renderTape(
      GuiGraphics graphics,
      Font font,
      int centerX,
      int halfWidth,
      int axisY,
      double headingDeg,
      boolean drawCursor,
      Color tickColor,
      Color textColor,
      Color cursorColor,
      String prefix
   ) {
      double center = wrapDegrees360(headingDeg);
      graphics.m_280509_(centerX - halfWidth, axisY, centerX + halfWidth, axisY + 1, tickColor.getRGB());
      double left = center - 30.0;
      double right = center + 30.0;
      double majorStep = safeMajorTickStep();
      double halfStep = majorStep * 0.5;
      double firstMilestone = Math.floor(left / majorStep) * majorStep;

      for (double milestone = firstMilestone; milestone <= right + 1.0E-6; milestone += majorStep) {
         int x = xOf(milestone - center, centerX, halfWidth);
         graphics.m_280509_(x, axisY - 5, x + 1, axisY + 1, tickColor.getRGB());
         int degree = (int)Math.round(wrapDegrees360(milestone)) % 360;
         drawSmallCentered(graphics, font, labelOf(degree), x, axisY - 12, textColor.getRGB());
         double midpoint = milestone + halfStep;
         if (midpoint <= right + 1.0E-6) {
            int midX = xOf(midpoint - center, centerX, halfWidth);
            graphics.m_280509_(midX, axisY - 3, midX + 1, axisY + 1, tickColor.getRGB());
         }
      }

      if (drawCursor) {
         graphics.m_280509_(centerX - 1, axisY - 6, centerX + 1, axisY + 4, cursorColor.getRGB());
      }

      int degree = (int)Math.round(center) % 360;
      drawSmallCentered(graphics, font, String.format("%s %03d", prefix, degree), centerX, axisY + 3, textColor.getRGB());
   }

   private static int xOf(double deltaDegree, int centerX, int halfWidth) {
      int raw = centerX + (int)Math.round(deltaDegree / 30.0 * (double)halfWidth);
      int minX = centerX - halfWidth;
      int maxX = centerX + halfWidth - 1;
      if (raw < minX) {
         return minX;
      } else {
         return raw > maxX ? maxX : raw;
      }
   }

   private static void drawSmallCentered(GuiGraphics graphics, Font font, String text, int centerX, int y, int color) {
      PoseStack pose = graphics.m_280168_();
      pose.m_85836_();
      pose.m_252880_((float)centerX, (float)y, 0.0F);
      pose.m_85841_(0.55F, 0.55F, 1.0F);
      int width = font.m_92895_(text);
      graphics.drawString(font, text, (float)(-width) / 2.0F, 0.0F, color, false);
      pose.m_85849_();
   }

   private static String labelOf(int degree) {
      if (degree == 0) {
         return "N";
      } else if (degree == 90) {
         return "E";
      } else if (degree == 180) {
         return "S";
      } else {
         return degree == 270 ? "W" : String.format("%03d", degree);
      }
   }

   private static double wrapDegrees360(double value) {
      double wrapped = value % 360.0;
      if (wrapped < 0.0) {
         wrapped += 360.0;
      }

      return wrapped;
   }

   private static double safeMajorTickStep() {
      return 15.0;
   }
}
