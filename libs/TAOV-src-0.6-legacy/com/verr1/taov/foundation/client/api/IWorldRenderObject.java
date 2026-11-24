package com.verr1.taov.foundation.client.api;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

public interface IWorldRenderObject {
   boolean isRemoved();

   void tick();

   void render(PoseStack var1, MultiBufferSource var2, Vec3 var3, float var4);
}
