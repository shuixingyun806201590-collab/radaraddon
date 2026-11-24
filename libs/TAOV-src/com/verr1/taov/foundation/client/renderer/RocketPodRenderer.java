package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodBlockEntity;
import com.verr1.taov.index.TaovPartialModels;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class RocketPodRenderer extends SafeBlockEntityRenderer<RocketPodBlockEntity> {
   private static final double x0 = 4.25;
   private static final double x1 = -3.25;
   private static final double y0 = 3.5;
   private static final double y1 = 4.5;
   private static final double y_ = -2.5;
   private static final double[] offset_x = new double[]{0.0, 4.25, -4.25, -3.25, 3.25, -3.25, 3.25, 0.0, 0.0};
   private static final double[] offset_y = new double[]{0.0, 0.0, 0.0, 3.5, 3.5, -3.5, -3.5, 4.5, -4.5};

   public RocketPodRenderer(Context context) {
   }

   protected void renderSafe(RocketPodBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      List<BlockState> rockets = be.renderedRockets();
      BlockState pod = be.renderedPodState();
      Vector3dc dir = be.frontLocal();
      Vector3dc bot = be.leftLocal();
      Vec3 view = VectorConversionsMCKt.toMinecraft(dir).m_82490_(-0.5);
      Vec3 bott = VectorConversionsMCKt.toMinecraft(bot).m_82490_(-0.5);
      BlockRenderDispatcher dispatcher = Minecraft.m_91087_().m_91289_();
      if (!pod.m_60795_()) {
         ms.m_85836_();
         dispatcher.m_110912_(pod, ms, bufferSource, light, overlay);

         for (int i = 0; i < rockets.size(); i++) {
            ms.m_85836_();
            BlockState state = rockets.get(i);
            Vector3dc offset = offset(i, 6, dir, bot);
            VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
            SuperByteBuffer buffer = CachedBufferer.partialFacing(TaovPartialModels.SMALL_ROCKET, state);
            buffer.translate(offset.x(), offset.y(), offset.z()).light(light).renderInto(ms, solid);
            ms.m_85849_();
         }

         ms.m_85849_();
      }
   }

   public static void renderRocket(BlockState state, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
   }

   public static Vector3dc offset(int index, int total, Vector3dc dir, Vector3dc bot) {
      index = MathUtils.clamp(index, 0, offset_x.length - 1);
      Vector3dc x = bot.cross(dir, new Vector3d()).normalize();
      double xo = offset_x[index];
      double yo = offset_y[index] + -2.5;
      return new Vector3d(x).mul(xo).add(new Vector3d(bot).mul(yo)).mul(0.0625);
   }
}
