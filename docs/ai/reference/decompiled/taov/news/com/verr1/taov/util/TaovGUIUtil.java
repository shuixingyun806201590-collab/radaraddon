/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.math.Axis
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.server.packs.resources.ResourceManager
 *  net.minecraft.util.FormattedCharSequence
 *  net.minecraft.world.item.ItemStack
 */
package com.verr1.taov.util;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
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
        double angle = Math.PI * 2 / (double)samples;
        for (double a = 0.0; a < Math.PI * 2; a += angle) {
            double x = (double)sx + (double)radius * Math.cos(a);
            double y = (double)sy + (double)radius * Math.sin(a);
            TaovGUIUtil.drawSquare((int)x, (int)y, pixelSize, color, gui);
        }
    }

    public static void drawBracketCrosshair(int cx, int cy, int radius, int length, int thickness, Color color, GuiGraphics gui) {
        TaovGUIUtil.drawRectangle(cx - radius, cy - radius - length / 2, thickness, length, color, gui);
        TaovGUIUtil.drawRectangle(cx - radius - length / 2, cy - radius, length, thickness, color, gui);
        TaovGUIUtil.drawRectangle(cx + radius, cy - radius - length / 2, thickness, length, color, gui);
        TaovGUIUtil.drawRectangle(cx + radius + length / 2, cy - radius, length, thickness, color, gui);
        TaovGUIUtil.drawRectangle(cx - radius, cy + radius + length / 2, thickness, length, color, gui);
        TaovGUIUtil.drawRectangle(cx - radius - length / 2, cy + radius, length, thickness, color, gui);
        TaovGUIUtil.drawRectangle(cx + radius, cy + radius + length / 2, thickness, length, color, gui);
        TaovGUIUtil.drawRectangle(cx + radius + length / 2, cy + radius, length, thickness, color, gui);
    }

    public static void draw\u5de5(int sx, int sy, int hh, int hw, int th, int tw, Color color, GuiGraphics gui) {
        TaovGUIUtil.drawRectangle(sx, sy - hh / 2 - 1, tw, th, color, gui);
        TaovGUIUtil.drawRectangle(sx, sy + hh / 2, tw, th, color, gui);
        TaovGUIUtil.drawRectangle(sx, sy, hw, hh, color, gui);
    }

    public static void drawLine(int x1, int y1, int x2, int y2, int thickness, Color color, GuiGraphics gui) {
        TaovGUIUtil.drawLineWithIndent(x1, y1, x2, y2, thickness, color, gui, 0);
    }

    public static void drawLineWithIndent(int x1, int y1, int x2, int y2, int thickness, Color color, GuiGraphics gui, int indent) {
        int dx = x2 - x1;
        int dy = y2 - y1;
        int steps = Math.max(Math.abs(dx), Math.abs(dy));
        if (steps <= indent) {
            TaovGUIUtil.drawSquare(x1, y1, thickness, color, gui);
            return;
        }
        float xStep = (float)dx / (float)steps;
        float yStep = (float)dy / (float)steps;
        for (int i = indent; i <= steps - indent; ++i) {
            int x = Math.round((float)x1 + xStep * (float)i);
            int y = Math.round((float)y1 + yStep * (float)i);
            TaovGUIUtil.drawSquare(x, y, thickness, color, gui);
        }
    }

    public static void drawSquare(int sx, int sy, int size, Color color, GuiGraphics gui) {
        TaovGUIUtil.drawRectangle(sx, sy, size, size, color, gui);
    }

    public static void drawRectangle(int sx, int sy, int w, int h, Color color, GuiGraphics gui) {
        int wl = w / 2;
        int wr = Math.max(wl, 1);
        int ht = h / 2;
        int hb = Math.max(ht, 1);
        gui.m_280509_(sx - wl, sy - ht, sx + wr, sy + hb, color.getRGB());
    }

    public static Color withAlpha(Color color, float alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), (int)(alpha * 255.0f));
    }

    public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd) {
        int w = xEnd - xStart;
        int h = yEnd - yStart;
        g.m_280163_(tex, xStart, yStart, 0.0f, 0.0f, w, h, w, h);
    }

    public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd, float angleDeg) {
        TaovGUIUtil.drawGraph(tex, g, xStart, yStart, xEnd, yEnd, angleDeg, (float)(xStart + xEnd) / 2.0f, (float)(yStart + yEnd) / 2.0f);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void drawGraph(ResourceLocation tex, GuiGraphics g, int xStart, int yStart, int xEnd, int yEnd, float angleDeg, float pivotX, float pivotY) {
        if (angleDeg == 0.0f) {
            TaovGUIUtil.drawGraph(tex, g, xStart, yStart, xEnd, yEnd);
            return;
        }
        int w = xEnd - xStart;
        int h = yEnd - yStart;
        PoseStack pose = g.m_280168_();
        pose.m_85836_();
        try {
            pose.m_252880_(pivotX, pivotY, 0.0f);
            pose.m_252781_(Axis.f_252403_.m_252977_(angleDeg));
            pose.m_252880_((float)xStart - pivotX, (float)yStart - pivotY, 0.0f);
            g.m_280163_(tex, 0, 0, 0.0f, 0.0f, w, h, w, h);
        }
        finally {
            pose.m_85849_();
        }
    }

    public static boolean isMouseOver(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    public static void renderHoverTooltip(GuiGraphics g, Font font, List<Component> lines, int mouseX, int mouseY, int x, int y, int w, int h) {
        if (!TaovGUIUtil.isMouseOver(mouseX, mouseY, x, y, w, h)) {
            return;
        }
        g.m_280666_(font, lines, mouseX, mouseY);
    }

    public static void renderHoverTooltip(GuiGraphics g, Font font, Component text, int mouseX, int mouseY, int x, int y, int w, int h) {
        if (!TaovGUIUtil.isMouseOver(mouseX, mouseY, x, y, w, h)) {
            return;
        }
        g.m_280557_(font, text, mouseX, mouseY);
    }

    public static void renderHoverTooltip(GuiGraphics g, Font font, String text, int mouseX, int mouseY, int x, int y, int w, int h) {
        TaovGUIUtil.renderHoverTooltip(g, font, (Component)Component.m_237113_((String)text), mouseX, mouseY, x, y, w, h);
    }

    public static void renderTooltipWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int mouseX, int mouseY) {
        if (lines.isEmpty()) {
            return;
        }
        ArrayList wrapped = new ArrayList();
        for (Component line : lines) {
            wrapped.addAll(font.m_92923_((FormattedText)line, maxLineWidth));
        }
        g.m_280245_(font, wrapped, mouseX, mouseY);
    }

    public static void renderTooltipWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int mouseX, int mouseY) {
        if (line == null) {
            return;
        }
        ArrayList wrapped = new ArrayList(font.m_92923_((FormattedText)line, maxLineWidth));
        g.m_280245_(font, wrapped, mouseX, mouseY);
    }

    public static void renderHoverTooltipWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int mouseX, int mouseY, int x, int y, int w, int h) {
        if (!TaovGUIUtil.isMouseOver(mouseX, mouseY, x, y, w, h)) {
            return;
        }
        TaovGUIUtil.renderTooltipWrapped(g, font, lines, maxLineWidth, mouseX, mouseY);
    }

    public static void renderHoverTooltipWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int mouseX, int mouseY, int x, int y, int w, int h) {
        if (!TaovGUIUtil.isMouseOver(mouseX, mouseY, x, y, w, h)) {
            return;
        }
        TaovGUIUtil.renderTooltipWrapped(g, font, line, maxLineWidth, mouseX, mouseY);
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y) {
        if (lines.isEmpty()) {
            return;
        }
        ArrayList wrapped = new ArrayList();
        for (Component line : lines) {
            wrapped.addAll(font.m_92923_((FormattedText)line, maxLineWidth));
        }
        int currentY = y;
        for (FormattedCharSequence line : wrapped) {
            g.m_280649_(font, line, x, currentY, -1, false);
            Objects.requireNonNull(font);
            currentY += 9 + 1;
        }
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int x, int y) {
        if (line == null) {
            return;
        }
        TaovGUIUtil.drawStringWrapped(g, font, List.of(line), maxLineWidth, x, y);
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y, int color) {
        if (lines.isEmpty()) {
            return;
        }
        ArrayList wrapped = new ArrayList();
        for (Component line : lines) {
            wrapped.addAll(font.m_92923_((FormattedText)line, maxLineWidth));
        }
        int currentY = y;
        for (FormattedCharSequence line : wrapped) {
            g.m_280649_(font, line, x, currentY, color, false);
            Objects.requireNonNull(font);
            currentY += 9 + 1;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y, float scale, int color, boolean shadow) {
        if (lines == null || lines.isEmpty() || scale <= 0.0f) {
            return;
        }
        int splitWidth = Math.max(1, (int)((float)maxLineWidth / scale));
        ArrayList wrapped = new ArrayList();
        for (Component line : lines) {
            wrapped.addAll(font.m_92923_((FormattedText)line, splitWidth));
        }
        if (wrapped.isEmpty()) {
            return;
        }
        PoseStack pose = g.m_280168_();
        pose.m_85836_();
        try {
            pose.m_252880_((float)x, (float)y, 0.0f);
            if (scale != 1.0f) {
                pose.m_85841_(scale, scale, 1.0f);
            }
            int currentY = 0;
            for (FormattedCharSequence line : wrapped) {
                g.drawString(font, line, 0.0f, (float)currentY, color, shadow);
                Objects.requireNonNull(font);
                currentY += 9 + 1;
            }
        }
        finally {
            pose.m_85849_();
        }
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y, float scale, int color) {
        TaovGUIUtil.drawStringWrapped(g, font, lines, maxLineWidth, x, y, scale, color, false);
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int x, int y, float scale, int color, boolean shadow) {
        if (line == null) {
            return;
        }
        TaovGUIUtil.drawStringWrapped(g, font, List.of(line), maxLineWidth, x, y, scale, color, shadow);
    }

    public static void drawStringWrapped(GuiGraphics g, Font font, Component line, int maxLineWidth, int x, int y, float scale, int color) {
        TaovGUIUtil.drawStringWrapped(g, font, line, maxLineWidth, x, y, scale, color, false);
    }

    public static void drawStringWrappedSized(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int x, int y, float fontSize, int color) {
        Objects.requireNonNull(font);
        TaovGUIUtil.drawStringWrapped(g, font, lines, maxLineWidth, x, y, fontSize / 9.0f, color, false);
    }

    public static void drawStringWrappedSized(GuiGraphics g, Font font, Component line, int maxLineWidth, int x, int y, float fontSize, int color) {
        Objects.requireNonNull(font);
        TaovGUIUtil.drawStringWrapped(g, font, line, maxLineWidth, x, y, fontSize / 9.0f, color, false);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void drawStringCentralized(GuiGraphics g, Font font, FormattedCharSequence text, int cx, int cy, float scale, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        float w = font.m_92724_(text);
        Objects.requireNonNull(font);
        float h = 9.0f;
        PoseStack pose = g.m_280168_();
        pose.m_85836_();
        try {
            pose.m_252880_((float)cx, (float)cy, 0.0f);
            if (scale != 1.0f) {
                pose.m_85841_(scale, scale, 1.0f);
            }
            pose.m_252880_(-w / 2.0f, -h / 2.0f, 0.0f);
            g.drawString(font, text, 0.0f, 0.0f, color, shadow);
        }
        finally {
            pose.m_85849_();
        }
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, Component text, int cx, int cy, float scale, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        TaovGUIUtil.drawStringCentralized(g, font, text.m_7532_(), cx, cy, scale, color, shadow);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, String text, int cx, int cy, float scale, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        TaovGUIUtil.drawStringCentralized(g, font, (Component)Component.m_237113_((String)text), cx, cy, scale, color, shadow);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, FormattedCharSequence text, int cx, int cy, float scale, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, scale, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, Component text, int cx, int cy, float scale, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, scale, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, String text, int cx, int cy, float scale, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, scale, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, FormattedCharSequence text, int cx, int cy, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, 1.0f, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, Component text, int cx, int cy, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, 1.0f, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, String text, int cx, int cy, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, text, cx, cy, 1.0f, color, false);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void drawStringCentralized(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int cx, int cy, float scale, int color, boolean shadow) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        ArrayList wrapped = new ArrayList();
        for (Component line : lines) {
            wrapped.addAll(font.m_92923_((FormattedText)line, maxLineWidth));
        }
        if (wrapped.isEmpty()) {
            return;
        }
        Objects.requireNonNull(font);
        int lineStep = 9 + 1;
        float blockHeight = wrapped.size() * lineStep - 1;
        PoseStack pose = g.m_280168_();
        pose.m_85836_();
        try {
            pose.m_252880_((float)cx, (float)cy, 0.0f);
            if (scale != 1.0f) {
                pose.m_85841_(scale, scale, 1.0f);
            }
            pose.m_252880_(0.0f, -blockHeight / 2.0f, 0.0f);
            int currentY = 0;
            for (FormattedCharSequence line : wrapped) {
                g.drawString(font, line, (float)(-font.m_92724_(line)) / 2.0f, (float)currentY, color, shadow);
                currentY += lineStep;
            }
        }
        finally {
            pose.m_85849_();
        }
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int cx, int cy, float scale, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, lines, maxLineWidth, cx, cy, scale, color, false);
    }

    public static void drawStringCentralized(GuiGraphics g, Font font, List<Component> lines, int maxLineWidth, int cx, int cy, int color) {
        TaovGUIUtil.drawStringCentralized(g, font, lines, maxLineWidth, cx, cy, 1.0f, color, false);
    }

    public static int drawTextThenItems(GuiGraphics g, Font font, List<Component> textLines, List<ItemStack> stacks, int maxLineWidth, int itemsPerRow, int x, int y, int color, int mouseX, int mouseY) {
        int currentY = y;
        if (textLines != null && !textLines.isEmpty()) {
            ArrayList wrapped = new ArrayList();
            for (Component line : textLines) {
                wrapped.addAll(font.m_92923_((FormattedText)line, maxLineWidth));
            }
            for (Component line : wrapped) {
                g.m_280649_(font, (FormattedCharSequence)line, x, currentY, color, false);
                Objects.requireNonNull(font);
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
                if (mouseX >= 0 && TaovGUIUtil.isMouseOver(mouseX, mouseY, ix, rowY, 16, 16)) {
                    g.m_280153_(font, stack, mouseX, mouseY);
                }
                if (++col < itemsPerRow) continue;
                col = 0;
                rowY += 20;
            }
            currentY = rowY + 20;
        }
        return currentY - y;
    }

    public static int drawTextThenItems(GuiGraphics g, Font font, List<Component> textLines, List<ItemStack> stacks, int maxLineWidth, int itemsPerRow, int x, int y, int color) {
        return TaovGUIUtil.drawTextThenItems(g, font, textLines, stacks, maxLineWidth, itemsPerRow, x, y, color, -1, -1);
    }

    public static boolean hasTexture(ResourceLocation location) {
        if (location == null) {
            return false;
        }
        ResourceManager manager = Minecraft.m_91087_().m_91098_();
        return manager.m_213713_(location).isPresent();
    }

    public static String afterColon(String input) {
        if (input == null) {
            return "";
        }
        int index = input.indexOf(58);
        if (index == -1 || index == input.length() - 1) {
            return "";
        }
        return input.substring(index + 1);
    }

    public static String limitLength(String str, int maxLength) {
        if (str == null || str.length() <= maxLength) {
            return str;
        }
        return str.substring(0, maxLength);
    }
}
