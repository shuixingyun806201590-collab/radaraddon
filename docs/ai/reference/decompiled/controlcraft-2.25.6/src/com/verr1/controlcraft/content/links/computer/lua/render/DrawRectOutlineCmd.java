package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

public record DrawRectOutlineCmd(float x, float y, float width, float height, float thickness, int rgba) implements RenderCmd {
   @Override
   public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
      float t = Math.max(0.0F, this.thickness);
      if (!(t <= 0.0F) && this.width != 0.0F && this.height != 0.0F) {
         new DrawLineCmd(this.x, this.y, this.x + this.width, this.y, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
         new DrawLineCmd(this.x + this.width, this.y, this.x + this.width, this.y + this.height, t, this.rgba)
            .execute(ms, bufferSource, light, overlay, partialTick);
         new DrawLineCmd(this.x + this.width, this.y + this.height, this.x, this.y + this.height, t, this.rgba)
            .execute(ms, bufferSource, light, overlay, partialTick);
         new DrawLineCmd(this.x, this.y + this.height, this.x, this.y, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
      }
   }
}
