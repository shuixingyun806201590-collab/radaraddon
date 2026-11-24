package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;

public class SchematicAnchorRenderer extends SafeBlockEntityRenderer<SchematicAnchorBlockEntity> {
   public SchematicAnchorRenderer(Context context) {
   }

   protected void renderSafe(SchematicAnchorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      SuperRenderTypeBuffer buffer = SuperRenderTypeBuffer.getInstance();
   }
}
