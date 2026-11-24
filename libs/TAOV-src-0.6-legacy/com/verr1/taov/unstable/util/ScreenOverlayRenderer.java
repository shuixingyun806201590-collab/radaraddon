package com.verr1.taov.unstable.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.client.event.RenderGuiEvent.Post;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class ScreenOverlayRenderer {
   @SubscribeEvent
   public static void onRenderGui(Post event) {
      PoseStack poseStack = event.getGuiGraphics().m_280168_();
      int screenWidth = event.getWindow().m_85445_();
      int screenHeight = event.getWindow().m_85446_();
      renderLine(poseStack, screenWidth, screenHeight);
   }

   private static void renderLine(PoseStack poseStack, int width, int height) {
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::m_172811_);
      int startX = width / 2;
      int startY = height / 2;
      int endX = (int)Minecraft.m_91087_().f_91067_.m_91589_();
      int endY = (int)Minecraft.m_91087_().f_91067_.m_91594_();
      Tesselator tessellator = Tesselator.m_85913_();
      BufferBuilder buffer = tessellator.m_85915_();
      buffer.m_166779_(Mode.DEBUG_LINES, DefaultVertexFormat.f_85815_);
      buffer.m_252986_(poseStack.m_85850_().m_252922_(), (float)startX, (float)startY, 0.0F).m_85950_(1.0F, 0.0F, 0.0F, 1.0F).m_5752_();
      buffer.m_252986_(poseStack.m_85850_().m_252922_(), (float)endX, (float)endY, 0.0F).m_85950_(1.0F, 0.0F, 0.0F, 1.0F).m_5752_();
      tessellator.m_85914_();
      RenderSystem.disableBlend();
   }
}
