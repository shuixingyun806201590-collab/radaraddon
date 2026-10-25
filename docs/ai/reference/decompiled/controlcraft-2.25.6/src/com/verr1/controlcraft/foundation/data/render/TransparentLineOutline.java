package com.verr1.controlcraft.foundation.data.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllSpecialTextures;
import com.simibubi.create.foundation.outliner.LineOutline;
import com.simibubi.create.foundation.render.RenderTypes;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

public class TransparentLineOutline extends LineOutline {
   public void render(PoseStack ms, SuperRenderTypeBuffer buffer, Vec3 camera, float pt) {
      float width = this.params.getLineWidth();
      if (width != 0.0F) {
         VertexConsumer consumer = buffer.m_6299_(RenderTypes.getOutlineTranslucent(AllSpecialTextures.BLANK.getLocation(), true));
         this.params.loadColor(this.colorTemp);
         Vector4f color = this.colorTemp;
         int lightmap = 15728880;
         boolean disableLineNormals = false;
         this.renderInner(ms, consumer, camera, pt, width, color, lightmap, disableLineNormals);
      }
   }
}
