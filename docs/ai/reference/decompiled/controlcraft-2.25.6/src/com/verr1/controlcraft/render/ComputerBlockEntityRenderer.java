package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;

public class ComputerBlockEntityRenderer extends SafeBlockEntityRenderer<ComputerBlockEntity> {
   public ComputerBlockEntityRenderer(Context context) {
   }

   protected void renderSafe(ComputerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      if (be.getScreen() != null) {
         List<RenderCmd> cmds = be.getScreen().getActiveDisplayList();
         if (cmds != null && !cmds.isEmpty()) {
            ComputerScreen screen = be.getScreen();
            Direction facing = be.getDirection().m_122424_();
            ComputerDisplayMetrics metrics = screen.getDisplayMetrics();
            float offsetX = screen.getOffsetX();
            float offsetY = screen.getOffsetY();
            float offsetZ = screen.getOffsetZ();
            ms.m_85836_();
            ms.m_85837_(0.5, 0.5, 0.5);
            ms.m_85837_(0.0, 1.0, 0.0);
            ms.m_85837_((double)(-facing.m_122429_()) * 0.5, (double)(-facing.m_122430_()) * 0.5, (double)(-facing.m_122431_()) * 0.5);
            if (facing == Direction.NORTH) {
               ms.m_252781_(Axis.f_252436_.m_252977_(180.0F));
            } else if (facing == Direction.SOUTH) {
               ms.m_252781_(Axis.f_252436_.m_252977_(0.0F));
            } else if (facing == Direction.WEST) {
               ms.m_252781_(Axis.f_252436_.m_252977_(-90.0F));
            } else if (facing == Direction.EAST) {
               ms.m_252781_(Axis.f_252436_.m_252977_(90.0F));
            } else if (facing == Direction.UP) {
               ms.m_252781_(Axis.f_252529_.m_252977_(90.0F));
            } else if (facing == Direction.DOWN) {
               ms.m_252781_(Axis.f_252529_.m_252977_(-90.0F));
            }

            ms.m_252880_(offsetX, offsetY, offsetZ);
            ms.m_85837_(0.0, 0.0, 0.501);
            ms.m_252880_(-metrics.surfaceWidth() * 0.5F, metrics.surfaceHeight() * 0.5F, 0.0F);
            ms.m_85841_(metrics.surfaceWidth() / (float)metrics.pixelWidth(), -metrics.surfaceHeight() / (float)metrics.pixelHeight(), 1.0F);
            float layerStep = 5.0E-4F;
            float orderStep = 1.0E-5F;
            int drawOrder = 0;

            for (RenderCmd cmd : cmds) {
               ms.m_85836_();
               float zOffset = (float)cmd.layer() * 5.0E-4F + (float)drawOrder * 1.0E-5F;
               ms.m_252880_(0.0F, 0.0F, zOffset);
               cmd.execute(ms, bufferSource, 15728880, overlay, partialTicks);
               ms.m_85849_();
               drawOrder++;
            }

            ms.m_85849_();
         }
      }
   }

   public int m_142163_() {
      return 128;
   }
}
