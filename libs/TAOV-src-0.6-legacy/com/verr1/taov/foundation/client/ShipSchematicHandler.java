package com.verr1.taov.foundation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.schematics.client.SchematicRenderer;
import com.simibubi.create.content.schematics.client.SchematicTransformation;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.foundation.client.api.SimpleTickObject;
import net.minecraft.world.phys.Vec3;

public class ShipSchematicHandler extends ExpirableObjectHandler<ShipSchematicHandler.SchematicRenderObject> {
   public void render(PoseStack ms, SuperRenderTypeBuffer buffer, Vec3 camera) {
      this.objects.values().forEach(obj -> {
         ms.m_85836_();
         obj.object.transformation.applyTransformations(ms, camera);
         obj.object.renderer.render(ms, buffer);
         ms.m_85849_();
      });
   }

   public static class SchematicRenderObject implements SimpleTickObject {
      SchematicRenderer renderer;
      SchematicTransformation transformation;

      public SchematicRenderObject(SchematicAnchorBlockEntity be, SchematicTransformation transformation) {
         this.renderer = be.client().renderer();
         this.transformation = transformation;
      }

      @Override
      public boolean expired() {
         return false;
      }

      @Override
      public void tick() {
         this.renderer.tick();
         this.transformation.tick();
      }
   }
}
