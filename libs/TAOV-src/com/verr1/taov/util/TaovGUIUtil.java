package com.verr1.taov.util;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

public class TaovGUIUtil {
   public static final ResourceLocation BACKGROUND = new ResourceLocation("taov_core", "textures/gui/shop_background.png");
   public static final ResourceLocation RESEARCH_BACKGROUND = new ResourceLocation("taov_core", "textures/gui/research_background.png");
   public static final ResourceLocation TRADE_BAR = new ResourceLocation("taov_core", "textures/gui/trade_bar.png");
   public static final ResourceLocation MISSION_BAR = new ResourceLocation("taov_core", "textures/gui/mission_bar.png");
   public static final ResourceLocation ICON_RESEARCHED = new ResourceLocation("taov_core", "textures/gui/icon_researched.png");
   public static final ResourceLocation ICON_LOCKED = new ResourceLocation("taov_core", "textures/gui/icon_locked.png");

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

   public static void drawLine(int x1, int y1, int x2, int y2, int thickness, Color color, GuiGraphics gui) {
      drawLineWithIndent(x1, y1, x2, y2, thickness, color, gui, 0);
   }

   public static void drawLineWithIndent(int x1, int y1, int x2, int y2, int thickness, Color color, GuiGraphics gui, int indent) {
      int dx = x2 - x1;
      int dy = y2 - y1;
      int steps = Math.max(Math.abs(dx), Math.abs(dy));
      if (steps <= indent) {
         drawSquare(x1, y1, thickness, color, gui);
      } else {
         float xStep = (float)dx / (float)steps;
         float yStep = (float)dy / (float)steps;

         for (int i = indent; i <= steps - indent; i++) {
            int x = Math.round((float)x1 + xStep * (float)i);
            int y = Math.round((float)y1 + yStep * (float)i);
            drawSquare(x, y, thickness, color, gui);
         }
      }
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

   public static boolean isMouseOver(int mouseX, int mouseY, int x, int y, int w, int h) {
      return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
   }

   public static void renderHoverTooltip(GuiGraphics g, Font font, List<Component> lines, int mouseX, int mouseY, int x, int y, int w, int h) {
      if (isMouseOver(mouseX, mouseY, x, y, w, h)) {
         g.m_280666_(font, lines, mouseX, mouseY);
      }
   }

   public static void renderHoverTooltip(GuiGraphics g, Font font, Component text, int mouseX, int mouseY, int x, int y, int w, int h) {
      if (isMouseOver(mouseX, mouseY, x, y, w, h)) {
         g.m_280557_(font, text, mouseX, mouseY);
      }
   }

   public static void renderHoverTooltip(GuiGraphics g, Font font, String text, int mouseX, int mouseY, int x, int y, int w, int h) {
      renderHoverTooltip(g, font, Component.m_237113_(text), mouseX, mouseY, x, y, w, h);
   }

   public static void renderTooltipWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int mouseX, int mouseY) {
      if (!lines.isEmpty()) {
         List<FormattedCharSequence> wrapped = new ArrayList<>();

         for (Component line : lines) {
            wrapped.addAll(font.m_92923_(line, maxLineWidth));
         }

         g.m_280245_(font, wrapped, mouseX, mouseY);
      }
   }

   public static void renderTooltipWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int mouseX, int mouseY) {
      if (line != null) {
         List<FormattedCharSequence> wrapped = new ArrayList<>(font.m_92923_(line, maxLineWidth));
         g.m_280245_(font, wrapped, mouseX, mouseY);
      }
   }

   public static void renderHoverTooltipWrapped(
      GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int mouseX, int mouseY, int x, int y, int w, int h
   ) {
      if (isMouseOver(mouseX, mouseY, x, y, w, h)) {
         renderTooltipWrapped(g, font, lines, maxLineWidth, mouseX, mouseY);
      }
   }

   public static void renderHoverTooltipWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int mouseX, int mouseY, int x, int y, int w, int h) {
      if (isMouseOver(mouseX, mouseY, x, y, w, h)) {
         renderTooltipWrapped(g, font, line, maxLineWidth, mouseX, mouseY);
      }
   }

   public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y) {
      if (!lines.isEmpty()) {
         List<FormattedCharSequence> wrapped = new ArrayList<>();

         for (Component line : lines) {
            wrapped.addAll(font.m_92923_(line, maxLineWidth));
         }

         int currentY = y;

         for (FormattedCharSequence line : wrapped) {
            g.m_280649_(font, line, x, currentY, -1, false);
            currentY += 9 + 1;
         }
      }
   }

   public static void drawStringWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int x, int y) {
      if (line != null) {
         drawStringWrapped(g, font, List.of(line), maxLineWidth, x, y);
      }
   }

   public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y, int color) {
      if (!lines.isEmpty()) {
         List<FormattedCharSequence> wrapped = new ArrayList<>();

         for (Component line : lines) {
            wrapped.addAll(font.m_92923_(line, maxLineWidth));
         }

         int currentY = y;

         for (FormattedCharSequence line : wrapped) {
            g.m_280649_(font, line, x, currentY, color, false);
            currentY += 9 + 1;
         }
      }
   }

   public static int drawTextThenItems(
      GuiGraphics g,
      Font font,
      List<Component> textLines,
      List<ItemStack> stacks,
      int maxLineWidth,
      int itemsPerRow,
      int x,
      int y,
      int color,
      int mouseX,
      int mouseY
   ) {
      int currentY = y;
      if (textLines != null && !textLines.isEmpty()) {
         List<FormattedCharSequence> wrapped = new ArrayList<>();

         for (Component line : textLines) {
            wrapped.addAll(font.m_92923_(line, maxLineWidth));
         }

         for (FormattedCharSequence line : wrapped) {
            g.m_280649_(font, line, x, currentY, color, false);
            currentY += 9 + 1;
         }
      }

      if (stacks != null && !stacks.isEmpty()) {
         int ITEM_SIZE = 16;
         int ITEM_GAP = 2;
         int ITEM_STEP = 18;
         int ROW_HEIGHT = 20;
         int col = 0;
         int rowY = currentY;

         for (ItemStack stack : stacks) {
            int ix = x + col * 18;
            g.m_280480_(stack, ix, rowY);
            g.m_280370_(font, stack, ix, rowY);
            if (mouseX >= 0 && isMouseOver(mouseX, mouseY, ix, rowY, 16, 16)) {
               g.m_280153_(font, stack, mouseX, mouseY);
            }

            if (++col >= itemsPerRow) {
               col = 0;
               rowY += 20;
            }
         }

         currentY = rowY + 20;
      }

      return currentY - y;
   }

   public static int drawTextThenItems(
      GuiGraphics g, Font font, List<Component> textLines, List<ItemStack> stacks, int maxLineWidth, int itemsPerRow, int x, int y, int color
   ) {
      return drawTextThenItems(g, font, textLines, stacks, maxLineWidth, itemsPerRow, x, y, color, -1, -1);
   }

   public static boolean hasTexture(ResourceLocation location) {
      if (location == null) {
         return false;
      } else {
         ResourceManager manager = Minecraft.m_91087_().m_91098_();
         return manager.m_213713_(location).isPresent();
      }
   }

   public static String afterColon(String input) {
      if (input == null) {
         return "";
      } else {
         int index = input.indexOf(58);
         return index != -1 && index != input.length() - 1 ? input.substring(index + 1) : "";
      }
   }
}
