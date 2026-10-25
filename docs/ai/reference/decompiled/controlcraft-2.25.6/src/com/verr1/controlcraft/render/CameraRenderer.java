package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import kotlin.Pair;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3dc;

public class CameraRenderer extends SafeBlockEntityRenderer<CameraBlockEntity> {
   public CameraRenderer(Context context) {
   }

   protected void renderSafe(CameraBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      CameraBlockEntity linkedCamera = ClientCameraManager.getLinkedCamera();
      if (linkedCamera == null || !linkedCamera.m_58899_().equals(be.m_58899_()) || linkedCamera.thirdPerson()) {
         Vector3dc view = be.getLocViewForward();
         BlockState state = be.m_58900_();
         VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110466_());
         SuperByteBuffer lensBuffer = CachedBufferer.partialFacing(ControlCraftPartialModels.CAMERA_LENS, state);
         SuperByteBuffer yawBuffer = CachedBufferer.partialFacing(ControlCraftPartialModels.CAMERA_YAW, state);
         Direction horizontal = be.getDirection();
         Pair<Double, Double> hv = angle(horizontal, view);

         Direction vertical = switch (horizontal) {
            case WEST -> Direction.NORTH;
            case EAST -> Direction.SOUTH;
            case UP, SOUTH -> Direction.EAST;
            case DOWN, NORTH -> Direction.WEST;
            default -> throw new IncompatibleClassChangeError();
         };
         yawBuffer.rotateCentered(horizontal, ((Double)hv.getFirst()).floatValue()).light(light).renderInto(ms, solid);
         lensBuffer.rotateCentered(horizontal, ((Double)hv.getFirst()).floatValue())
            .rotateCentered(vertical, ((Double)hv.getSecond()).floatValue())
            .light(light)
            .renderInto(ms, solid);
      }
   }

   public static Pair<Double, Double> angle(Direction face, Vector3dc view) {
      double horizontal = switch (face) {
         case WEST -> -Math.atan2(-view.z(), -view.y());
         case EAST -> Math.atan2(-view.z(), -view.y());
         case UP -> Math.atan2(-view.x(), -view.z());
         case SOUTH -> -Math.atan2(-view.x(), -view.y());
         case DOWN -> -Math.atan2(-view.x(), -view.z());
         case NORTH -> Math.atan2(-view.x(), -view.y());
         default -> throw new IncompatibleClassChangeError();
      };

      double vertical = switch (face) {
         case WEST -> Math.asin(-view.x());
         case EAST -> Math.asin(view.x());
         case UP -> Math.asin(view.y()) + Math.PI;
         case SOUTH -> Math.asin(-view.z());
         case DOWN -> Math.asin(-view.y());
         case NORTH -> Math.asin(view.z());
         default -> throw new IncompatibleClassChangeError();
      };
      return new Pair(horizontal, vertical);
   }

   public int m_142163_() {
      return 1024;
   }
}
