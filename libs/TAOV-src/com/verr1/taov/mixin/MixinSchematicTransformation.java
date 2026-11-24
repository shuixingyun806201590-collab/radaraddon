package com.verr1.taov.mixin;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.schematics.client.SchematicTransformation;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSClientGameUtils;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin({SchematicTransformation.class})
public abstract class MixinSchematicTransformation {
   @Shadow(
      remap = false
   )
   private BlockPos target;
   @Shadow(
      remap = false
   )
   private Vec3 chasingPos;
   @Shadow(
      remap = false
   )
   private Vec3 prevChasingPos;

   @Redirect(
      method = {"applyTransformations"},
      at = @At(
         value = "INVOKE",
         target = "Lcom/jozufozu/flywheel/util/transform/TransformStack;translate(Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;",
         ordinal = 0
      ),
      remap = false
   )
   private Object redirectTranslate(TransformStack instance, Vec3 orig) {
      PoseStack ms = (PoseStack)instance;
      Ship ship = VSGameUtilsKt.getShipObjectManagingPos(
         Minecraft.m_91087_().f_91073_, (double)this.target.m_123341_(), (double)this.target.m_123342_(), (double)this.target.m_123343_()
      );
      if (ship instanceof ClientShip cs) {
         float pt = AnimationTickHolder.getPartialTicks();
         Vec3 pos = VecHelper.lerp(pt, this.prevChasingPos, this.chasingPos);
         Vec3 camera = pos.m_82546_(orig);
         VSClientGameUtils.transformRenderWithShip(
            cs.getRenderTransform(), ms, pos.f_82479_, pos.f_82480_, pos.f_82481_, camera.f_82479_, camera.f_82480_, camera.f_82481_
         );
         return instance;
      } else {
         return instance.translate(orig);
      }
   }
}
