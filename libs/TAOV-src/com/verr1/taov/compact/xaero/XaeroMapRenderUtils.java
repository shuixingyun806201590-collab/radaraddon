package com.verr1.taov.compact.xaero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

@OnlyIn(Dist.CLIENT)
public class XaeroMapRenderUtils {
   public static void drawFilledCircle(GuiGraphics guiGraphics, double cx, double cy, double radius, int argb) {
      int segments = Math.max(24, (int)(radius * 0.4));
      Matrix4f matrix = guiGraphics.m_280168_().m_85850_().m_252922_();
      int a = argb >> 24 & 0xFF;
      int r = argb >> 16 & 0xFF;
      int g = argb >> 8 & 0xFF;
      int b = argb & 0xFF;
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::m_172811_);
      RenderSystem.disableDepthTest();
      Tesselator tess = Tesselator.m_85913_();
      BufferBuilder buf = tess.m_85915_();
      buf.m_166779_(Mode.TRIANGLE_FAN, DefaultVertexFormat.f_85815_);
      buf.m_252986_(matrix, (float)cx, (float)cy, 0.0F).m_6122_(r, g, b, a).m_5752_();

      for (int i = 0; i <= segments; i++) {
         double angle = (Math.PI * 2) * (double)i / (double)segments;
         buf.m_252986_(matrix, (float)(cx + Math.cos(angle) * radius), (float)(cy + Math.sin(angle) * radius), 0.0F).m_6122_(r, g, b, a).m_5752_();
      }

      tess.m_85914_();
      RenderSystem.enableDepthTest();
      RenderSystem.disableBlend();
   }

   public static void drawFilledRect(GuiGraphics guiGraphics, double x0, double y0, double x1, double y1, int argb) {
      Matrix4f matrix = guiGraphics.m_280168_().m_85850_().m_252922_();
      int a = argb >> 24 & 0xFF;
      int r = argb >> 16 & 0xFF;
      int g = argb >> 8 & 0xFF;
      int b = argb & 0xFF;
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::m_172811_);
      RenderSystem.disableDepthTest();
      Tesselator tess = Tesselator.m_85913_();
      BufferBuilder buf = tess.m_85915_();
      buf.m_166779_(Mode.QUADS, DefaultVertexFormat.f_85815_);
      buf.m_252986_(matrix, (float)x0, (float)y0, 0.0F).m_6122_(r, g, b, a).m_5752_();
      buf.m_252986_(matrix, (float)x0, (float)y1, 0.0F).m_6122_(r, g, b, a).m_5752_();
      buf.m_252986_(matrix, (float)x1, (float)y1, 0.0F).m_6122_(r, g, b, a).m_5752_();
      buf.m_252986_(matrix, (float)x1, (float)y0, 0.0F).m_6122_(r, g, b, a).m_5752_();
      tess.m_85914_();
      RenderSystem.enableDepthTest();
      RenderSystem.disableBlend();
   }

   public static void drawTexturedRect(GuiGraphics guiGraphics, ResourceLocation texture, double x0, double y0, double x1, double y1, float alpha) {
      Matrix4f matrix = guiGraphics.m_280168_().m_85850_().m_252922_();
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::m_172817_);
      RenderSystem.setShaderTexture(0, texture);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
      RenderSystem.disableDepthTest();
      Tesselator tess = Tesselator.m_85913_();
      BufferBuilder buf = tess.m_85915_();
      buf.m_166779_(Mode.QUADS, DefaultVertexFormat.f_85817_);
      buf.m_252986_(matrix, (float)x0, (float)y0, 0.0F).m_7421_(0.0F, 0.0F).m_5752_();
      buf.m_252986_(matrix, (float)x0, (float)y1, 0.0F).m_7421_(0.0F, 1.0F).m_5752_();
      buf.m_252986_(matrix, (float)x1, (float)y1, 0.0F).m_7421_(1.0F, 1.0F).m_5752_();
      buf.m_252986_(matrix, (float)x1, (float)y0, 0.0F).m_7421_(1.0F, 0.0F).m_5752_();
      tess.m_85914_();
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      RenderSystem.enableDepthTest();
      RenderSystem.disableBlend();
   }

   public static void drawRectOutline(GuiGraphics guiGraphics, double x0, double y0, double x1, double y1, double thickness, int argb) {
      drawFilledRect(guiGraphics, x0, y0, x1, y0 + thickness, argb);
      drawFilledRect(guiGraphics, x0, y1 - thickness, x1, y1, argb);
      drawFilledRect(guiGraphics, x0, y0 + thickness, x0 + thickness, y1 - thickness, argb);
      drawFilledRect(guiGraphics, x1 - thickness, y0 + thickness, x1, y1 - thickness, argb);
   }

   public static int factionColor(long factionId, int alpha) {
      long h = factionId + -7046029254386353131L;
      h = (h ^ h >>> 30) * -4658895280553007687L;
      h = (h ^ h >>> 27) * -7723592293110705685L;
      h ^= h >>> 31;
      float hue = (float)((double)(h & 4294967295L) / 4.2949673E9F);
      float saturation = 0.75F;
      float brightness = 0.92F;
      int i = (int)(hue * 6.0F);
      float f = hue * 6.0F - (float)i;
      float p = brightness * (1.0F - saturation);
      float q = brightness * (1.0F - f * saturation);
      float t = brightness * (1.0F - (1.0F - f) * saturation);
      float r;
      float g;
      float b;
      switch (i % 6) {
         case 0:
            r = brightness;
            g = t;
            b = p;
            break;
         case 1:
            r = q;
            g = brightness;
            b = p;
            break;
         case 2:
            r = p;
            g = brightness;
            b = t;
            break;
         case 3:
            r = p;
            g = q;
            b = brightness;
            break;
         case 4:
            r = t;
            g = p;
            b = brightness;
            break;
         default:
            r = brightness;
            g = p;
            b = q;
      }

      int rgb = (int)(r * 255.0F) << 16 | (int)(g * 255.0F) << 8 | (int)(b * 255.0F);
      return alpha << 24 | rgb;
   }

   public static void drawLine(GuiGraphics guiGraphics, double x0, double y0, double x1, double y1, double thickness, int argb) {
      double dx = x1 - x0;
      double dy = y1 - y0;
      double len = Math.sqrt(dx * dx + dy * dy);
      if (len != 0.0) {
         double nx = -dy / len * thickness * 0.5;
         double ny = dx / len * thickness * 0.5;
         Matrix4f matrix = guiGraphics.m_280168_().m_85850_().m_252922_();
         int a = argb >> 24 & 0xFF;
         int r = argb >> 16 & 0xFF;
         int g = argb >> 8 & 0xFF;
         int b = argb & 0xFF;
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         RenderSystem.setShader(GameRenderer::m_172811_);
         RenderSystem.disableDepthTest();
         Tesselator tess = Tesselator.m_85913_();
         BufferBuilder buf = tess.m_85915_();
         buf.m_166779_(Mode.QUADS, DefaultVertexFormat.f_85815_);
         buf.m_252986_(matrix, (float)(x0 - nx), (float)(y0 - ny), 0.0F).m_6122_(r, g, b, a).m_5752_();
         buf.m_252986_(matrix, (float)(x0 + nx), (float)(y0 + ny), 0.0F).m_6122_(r, g, b, a).m_5752_();
         buf.m_252986_(matrix, (float)(x1 + nx), (float)(y1 + ny), 0.0F).m_6122_(r, g, b, a).m_5752_();
         buf.m_252986_(matrix, (float)(x1 - nx), (float)(y1 - ny), 0.0F).m_6122_(r, g, b, a).m_5752_();
         tess.m_85914_();
         RenderSystem.enableDepthTest();
         RenderSystem.disableBlend();
      }
   }

   public static void drawCircleRing(GuiGraphics guiGraphics, double cx, double cy, double radius, double outlineWidth, int argb) {
      int segments = Math.max(24, (int)(radius * 0.4));
      double inner = Math.max(0.0, radius - outlineWidth);
      Matrix4f matrix = guiGraphics.m_280168_().m_85850_().m_252922_();
      int a = argb >> 24 & 0xFF;
      int r = argb >> 16 & 0xFF;
      int g = argb >> 8 & 0xFF;
      int b = argb & 0xFF;
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::m_172811_);
      RenderSystem.disableDepthTest();
      Tesselator tess = Tesselator.m_85913_();
      BufferBuilder buf = tess.m_85915_();
      buf.m_166779_(Mode.TRIANGLE_STRIP, DefaultVertexFormat.f_85815_);

      for (int i = 0; i <= segments; i++) {
         double angle = (Math.PI * 2) * (double)i / (double)segments;
         double cos = Math.cos(angle);
         double sin = Math.sin(angle);
         buf.m_252986_(matrix, (float)(cx + cos * radius), (float)(cy + sin * radius), 0.0F).m_6122_(r, g, b, a).m_5752_();
         buf.m_252986_(matrix, (float)(cx + cos * inner), (float)(cy + sin * inner), 0.0F).m_6122_(r, g, b, a).m_5752_();
      }

      tess.m_85914_();
      RenderSystem.enableDepthTest();
      RenderSystem.disableBlend();
   }
}
