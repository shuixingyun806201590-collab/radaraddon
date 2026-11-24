package com.verr1.taov.util;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public class TaovGUIUtil {
   public static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/shop_background.png");
   public static final ResourceLocation TRADE_BAR = new ResourceLocation("taov_core", "textures/gui/trade_bar.png");
   public static final ResourceLocation MISSION_BAR = new ResourceLocation("taov_core", "textures/gui/mission_bar.png");

   public static void drawCircle(int sx, int sy, int radius, int pixelSize, int samples, Color color, GuiGraphics gui) {
      double angle = (Math.PI * 2) / (double)samples;

      for (double a = 0.0; a < Math.PI * 2; a += angle) {
         double x = (double)sx + (double)radius * Math.cos(a);
         double y = (double)sy + (double)radius * Math.sin(a);
         drawSquare((int)x, (int)y, pixelSize, color, gui);
      }
   }

   public static void drawBracketCrosshair(int cx, int cy, int radius, int length, int thickness, Color color, GuiGraphics gui) {
      drawRectangle(cx - radius, cy - radius - length / 2, thickness, length, color, gui);
      drawRectangle(cx - radius - length / 2, cy - radius, length, thickness, color, gui);
      drawRectangle(cx + radius, cy - radius - length / 2, thickness, length, color, gui);
      drawRectangle(cx + radius + length / 2, cy - radius, length, thickness, color, gui);
      drawRectangle(cx - radius, cy + radius + length / 2, thickness, length, color, gui);
      drawRectangle(cx - radius - length / 2, cy + radius, length, thickness, color, gui);
      drawRectangle(cx + radius, cy + radius + length / 2, thickness, length, color, gui);
      drawRectangle(cx + radius + length / 2, cy + radius, length, thickness, color, gui);
   }

   public static void draw工(int sx, int sy, int hh, int hw, int th, int tw, Color color, GuiGraphics gui) {
      drawRectangle(sx, sy - hh / 2 - 1, tw, th, color, gui);
      drawRectangle(sx, sy + hh / 2, tw, th, color, gui);
      drawRectangle(sx, sy, hw, hh, color, gui);
   }

   public static void drawSquare(int sx, int sy, int size, Color color, GuiGraphics gui) {
      drawRectangle(sx, sy, size, size, color, gui);
   }

   public static void drawRectangle(int sx, int sy, int w, int h, Color color, GuiGraphics gui) {
      int wl = w / 2;
      int wr = Math.max(wl, 1);
      int ht = h / 2;
      int hb = Math.max(ht, 1);
      gui.m_280509_(sx - wl, sy - ht, sx + wr, sy + hb, color.getRGB());
   }

   public static Color withAlpha(Color color, float alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), (int)(alpha * 255.0F));
   }

   public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd) {
      int w = xEnd - xStart;
      int h = yEnd - yStart;
      g.m_280163_(tex, xStart, yStart, 0.0F, 0.0F, w, h, w, h);
   }
}
