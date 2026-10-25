package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;

public record DrawRectCmd(float x, float y, float width, float height, int rgba) implements RenderCmd {
   @Override
   public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
      VertexConsumer vertexConsumer = bufferSource.m_6299_(RenderShapeEmitter.coloredQuadRenderType());
      Matrix4f matrix4f = ms.m_85850_().m_252922_();
      RenderShapeEmitter.emitAxisAlignedQuad(vertexConsumer, matrix4f, this.x, this.y, this.x + this.width, this.y + this.height, this.rgba);
   }
}
