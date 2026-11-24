package com.verr1.taov.entities.forbes_aa;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

public class ForbesAASeatRenderer extends EntityRenderer<ForbesAASeatEntity> {
   public ForbesAASeatRenderer(Context context) {
      super(context);
   }

   public ResourceLocation getTextureLocation(ForbesAASeatEntity entity) {
      return InventoryMenu.f_39692_;
   }
}
