package com.verr1.controlcraft.foundation.managers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.controlcraft.utils.BezierCurve;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector3d;

public class WorldRenderHandler {
   private static final int CURVE_SEGMENTS = 50;
   private static final float LINE_WIDTH = 0.1F;

   @SubscribeEvent
   public static void onRenderWorld(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_SOLID_BLOCKS) {
         PoseStack poseStack = event.getPoseStack();
         BufferSource bufferSource = Minecraft.m_91087_().m_91269_().m_110104_();
         Camera camera = Minecraft.m_91087_().f_91063_.m_109153_();
         Vec3 cameraPos = camera.m_90583_();
         Vector3d p0 = new Vector3d(0.0, 64.0, 0.0);
         Vector3d p1 = new Vector3d(10.0, 80.0, 5.0);
         Vector3d p2 = new Vector3d(20.0, 60.0, 10.0);
         Vector3d p3 = new Vector3d(30.0, 70.0, 15.0);
         List<Vector3d> curvePoints = BezierCurve.calculateCubicBezier(p0, p1, p2, p3, 50);
         poseStack.m_85836_();
         poseStack.m_85837_(-cameraPos.f_82479_, -cameraPos.f_82480_, -cameraPos.f_82481_);
         renderThickLine(poseStack, bufferSource, curvePoints.stream().map(v -> new Vec3(v.x, v.y, v.z)).toList(), 0.1F, -65536);
         poseStack.m_85849_();
         bufferSource.m_109911_();
      }
   }

   private static void renderThinLine(PoseStack poseStack, MultiBufferSource buffer, List<Vec3> points, int color) {
      VertexConsumer consumer = buffer.m_6299_(RenderType.m_110504_());
      Matrix4f matrix = poseStack.m_85850_().m_252922_();

      for (int i = 0; i < points.size() - 1; i++) {
         Vec3 start = points.get(i);
         Vec3 end = points.get(i + 1);
         consumer.m_252986_(matrix, (float)start.f_82479_, (float)start.f_82480_, (float)start.f_82481_).m_193479_(color).m_5752_();
         consumer.m_252986_(matrix, (float)end.f_82479_, (float)end.f_82480_, (float)end.f_82481_).m_193479_(color).m_5752_();
      }
   }

   private static void renderThickLine(PoseStack poseStack, MultiBufferSource buffer, List<Vec3> points, float width, int color) {
      if (points.size() >= 2) {
         VertexConsumer consumer = buffer.m_6299_(RenderType.m_269313_());
         Matrix4f matrix = poseStack.m_85850_().m_252922_();
         float r = (float)(color >> 16 & 0xFF) / 255.0F;
         float g = (float)(color >> 8 & 0xFF) / 255.0F;
         float b = (float)(color & 0xFF) / 255.0F;
         List<Vec3> tangents = new ArrayList<>();

         for (int i = 0; i < points.size(); i++) {
            Vec3 tangent;
            if (i == 0) {
               tangent = points.get(1).m_82546_(points.get(0)).m_82541_();
            } else if (i == points.size() - 1) {
               tangent = points.get(i).m_82546_(points.get(i - 1)).m_82541_();
            } else {
               tangent = points.get(i + 1).m_82546_(points.get(i - 1)).m_82541_();
            }

            tangents.add(tangent);
         }

         List<Vec3> normals = new ArrayList<>();
         List<Vec3> binormals = new ArrayList<>();
         Vec3 up = new Vec3(0.0, 1.0, 0.0);

         for (Vec3 tangent : tangents) {
            Vec3 normal = tangent.m_82537_(up).m_82541_();
            if (normal.m_82556_() < 0.01) {
               normal = tangent.m_82537_(new Vec3(1.0, 0.0, 0.0)).m_82541_();
               if (normal.m_82556_() < 0.01) {
                  normal = tangent.m_82537_(new Vec3(0.0, 0.0, 1.0)).m_82541_();
               }
            }

            Vec3 binormal = tangent.m_82537_(normal).m_82541_();
            normals.add(normal);
            binormals.add(binormal);
         }

         List<Vec3[]> squareVertices = new ArrayList<>();

         for (int i = 0; i < points.size(); i++) {
            Vec3 point = points.get(i);
            Vec3 normal = normals.get(i);
            Vec3 binormal = binormals.get(i);
            float halfWidth = width / 2.0F;
            Vec3[] vertices = new Vec3[]{
               point.m_82549_(normal.m_82490_((double)halfWidth)).m_82549_(binormal.m_82490_((double)halfWidth)),
               point.m_82549_(normal.m_82490_((double)halfWidth)).m_82549_(binormal.m_82490_((double)(-halfWidth))),
               point.m_82549_(normal.m_82490_((double)(-halfWidth))).m_82549_(binormal.m_82490_((double)(-halfWidth))),
               point.m_82549_(normal.m_82490_((double)(-halfWidth))).m_82549_(binormal.m_82490_((double)halfWidth))
            };
            squareVertices.add(vertices);
         }

         for (int i = 0; i < points.size() - 1; i++) {
            Vec3[] curr = squareVertices.get(i);
            Vec3[] next = squareVertices.get(i + 1);
            addVertex(consumer, matrix, curr[0], r, g, b);
            addVertex(consumer, matrix, curr[1], r, g, b);
            addVertex(consumer, matrix, next[0], r, g, b);
            addVertex(consumer, matrix, curr[1], r, g, b);
            addVertex(consumer, matrix, next[1], r, g, b);
            addVertex(consumer, matrix, next[0], r, g, b);
            addVertex(consumer, matrix, curr[2], r, g, b);
            addVertex(consumer, matrix, curr[3], r, g, b);
            addVertex(consumer, matrix, next[2], r, g, b);
            addVertex(consumer, matrix, curr[3], r, g, b);
            addVertex(consumer, matrix, next[3], r, g, b);
            addVertex(consumer, matrix, next[2], r, g, b);
            addVertex(consumer, matrix, curr[3], r, g, b);
            addVertex(consumer, matrix, curr[0], r, g, b);
            addVertex(consumer, matrix, next[3], r, g, b);
            addVertex(consumer, matrix, curr[0], r, g, b);
            addVertex(consumer, matrix, next[0], r, g, b);
            addVertex(consumer, matrix, next[3], r, g, b);
            addVertex(consumer, matrix, curr[1], r, g, b);
            addVertex(consumer, matrix, curr[2], r, g, b);
            addVertex(consumer, matrix, next[1], r, g, b);
            addVertex(consumer, matrix, curr[2], r, g, b);
            addVertex(consumer, matrix, next[2], r, g, b);
            addVertex(consumer, matrix, next[1], r, g, b);
         }
      }
   }

   private static void addVertex(VertexConsumer consumer, Matrix4f matrix, Vec3 pos, float r, float g, float b) {
      consumer.m_252986_(matrix, (float)pos.f_82479_, (float)pos.f_82480_, (float)pos.f_82481_).m_85950_(r, g, b, 1.0F).m_5752_();
   }
}
