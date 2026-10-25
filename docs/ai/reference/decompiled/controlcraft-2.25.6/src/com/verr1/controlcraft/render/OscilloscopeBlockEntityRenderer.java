package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.verr1.controlcraft.content.links.scope.OscilloscopeBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Font.DisplayMode;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

public class OscilloscopeBlockEntityRenderer extends CimulinkSocketRenderer<OscilloscopeBlockEntity> {
   public OscilloscopeBlockEntityRenderer(Context context) {
      super(context);
   }

   protected void renderSafe(OscilloscopeBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      super.renderSafe(be, partialTicks, ms, bufferSource, light, overlay);
      double value = be.peekMain();
      Direction facing = be.getDirection().m_122424_();
      Font font = Minecraft.m_91087_().f_91062_;
      String valueString = String.format("%.2f", value);
      ms.m_85836_();
      int digits = Math.max(4, valueString.length());
      int basicDigits = 4;
      float scale = 0.015F * (float)basicDigits / (float)digits;
      ms.m_85841_(scale, -scale, scale);
      rotateToFace(facing, ms);
      translateToFace(facing, ms, (double)scale);
      font.m_272077_(
         Component.m_237113_(valueString).m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA)),
         (float)(-font.m_92895_(valueString)) / 2.0F,
         0.0F,
         0,
         false,
         ms.m_85850_().m_252922_(),
         bufferSource,
         DisplayMode.NORMAL,
         0,
         15728880
      );
      ms.m_85849_();
   }

   public static void rotateToFace(Direction dir, PoseStack ms) {
      switch (dir) {
         case NORTH:
            ms.m_252781_(Axis.f_252436_.m_252977_(180.0F));
            break;
         case SOUTH:
            ms.m_252781_(Axis.f_252529_.m_252977_(0.0F));
            break;
         case WEST:
            ms.m_252781_(Axis.f_252436_.m_252977_(-90.0F));
            break;
         case EAST:
            ms.m_252781_(Axis.f_252436_.m_252977_(90.0F));
            break;
         case UP:
            ms.m_252781_(Axis.f_252529_.m_252977_(90.0F));
            break;
         case DOWN:
            ms.m_252781_(Axis.f_252529_.m_252977_(-90.0F));
      }
   }

   public static void translateToFace(Direction dir, PoseStack ms, double scale) {
      double distance = 1.0;
      double offset = -0.15 / scale;
      double x_offset = 0.0 / scale;
      double y_offset = -0.15 / scale;
      switch (dir) {
         case NORTH:
            ms.m_85837_(-0.5 / scale + x_offset, -0.5 / scale + y_offset, 0.0 + offset);
            break;
         case SOUTH:
            ms.m_85837_(0.5 / scale + x_offset, -0.5 / scale + y_offset, distance / scale + offset);
            break;
         case WEST:
         case DOWN:
            ms.m_85837_(0.5 / scale + x_offset, -0.5 / scale + y_offset, 0.0 + offset);
            break;
         case EAST:
            ms.m_85837_(-0.5 / scale + x_offset, -0.5 / scale + y_offset, distance / scale + offset);
            break;
         case UP:
            ms.m_85837_(0.5 / scale + x_offset, 0.5 / scale + y_offset, distance / scale + offset);
      }
   }

   public int m_142163_() {
      return 1024;
   }
}
