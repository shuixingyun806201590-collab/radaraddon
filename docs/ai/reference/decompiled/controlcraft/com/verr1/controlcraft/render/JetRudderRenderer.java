/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.mojang.math.Axis
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  com.simibubi.create.foundation.utility.AnimationTickHolder
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.core.Direction
 *  net.minecraft.util.Mth
 *  net.minecraft.world.level.LevelAccessor
 *  org.joml.Matrix4f
 *  org.joml.Quaternionf
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelAccessor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3dc;

public class JetRudderRenderer
extends SafeBlockEntityRenderer<JetRudderBlockEntity> {
    private static final float FLAME_OFFSET = 1.0f;
    private static final float FLAME_SCALE = 1.0f;
    private static final float FLAME_THRUST_XY_BOOST = 0.35f;
    private static final float FLAME_THRUST_Z_BOOST = 1.2f;
    private static final float FLAME_GLOW_SPLIT = 0.08f;

    public JetRudderRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(JetRudderBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        Vector3dc dir = be.getRenderDirection(partialTicks);
        float exhaustX = (float)(-dir.x());
        float exhaustY = (float)(-dir.y());
        float exhaustZ = (float)(-dir.z());
        double horizontal = Math.atan2(dir.y(), dir.z());
        double vertical = Math.atan2(dir.x(), Math.sqrt(dir.y() * dir.y() + dir.z() * dir.z()));
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
        VertexConsumer translucent = bufferSource.m_6299_(RenderType.m_110466_());
        SuperByteBuffer rudder = CachedBufferer.partial(ControlCraftPartialModels.RUDDER_PART, be.m_58900_());
        rudder.rotateCentered(Direction.EAST, -((float)horizontal)).rotateCentered(Direction.UP, (float)(vertical + Math.PI)).light(light).renderInto(ms, solid);
        float thrust = (float)MathUtils.clamp((double)be.getAnimatedThrust(partialTicks) * 1.0E-5, 0.0, 1.0);
        if (thrust < 0.02f) {
            return;
        }
        float scaleXY = 1.0f * (1.0f + thrust * 0.35f);
        float scaleZ = 1.0f * (0.5f + thrust * 1.2f);
        VertexConsumer glow = bufferSource.m_6299_(RenderType.m_110502_());
        float time = AnimationTickHolder.getRenderTime((LevelAccessor)be.m_58904_()) + partialTicks;
        float flickerSeed = be.m_58899_().m_121878_() & 0x1FL;
        float flicker = 0.94f + 0.06f * Mth.m_14031_((float)(time * 0.45f + flickerSeed));
        float coreLength = (1.05f + 1.25f * thrust) * scaleZ * flicker;
        float coreStartRadius = 0.18f * scaleXY;
        float coreEndRadius = 0.012f * scaleXY;
        float outerLength = (1.65f + 2.35f * thrust) * scaleZ * flicker;
        float outerStartRadius = 0.3f * scaleXY;
        float outerEndRadius = 0.038f * scaleXY;
        int outerR = JetRudderRenderer.lerpColor(thrust, 255, 48);
        int outerG = JetRudderRenderer.lerpColor(thrust, 64, 168);
        int outerB = JetRudderRenderer.lerpColor(thrust, 32, 255);
        int innerR = JetRudderRenderer.lerpColor(thrust, 255, 255);
        int innerG = JetRudderRenderer.lerpColor(thrust, 220, 255);
        int innerB = JetRudderRenderer.lerpColor(thrust, 80, 255);
        int outerSideR = JetRudderRenderer.scaleColor(outerR, 0.62f);
        int outerSideG = JetRudderRenderer.scaleColor(outerG, 0.62f);
        int outerSideB = JetRudderRenderer.scaleColor(outerB, 0.62f);
        ms.m_85836_();
        ms.m_252880_(0.5f, 0.5f, 0.5f);
        ms.m_252781_(new Quaternionf().rotationTo(0.0f, 0.0f, 1.0f, exhaustX, exhaustY, exhaustZ));
        ms.m_252880_(0.0f, 0.0f, 1.0f);
        ms.m_252781_(Axis.f_252403_.m_252961_(time * 0.035f));
        JetRudderRenderer.drawBeam(ms, glow, outerLength, outerStartRadius, outerEndRadius, outerR, outerG, outerB, 110, 0);
        JetRudderRenderer.drawBeam(ms, glow, coreLength, coreStartRadius, coreEndRadius, innerR, innerG, innerB, 190, 12);
        ms.m_85836_();
        ms.m_252880_(0.0f, 0.08f * scaleXY, 0.0f);
        JetRudderRenderer.drawBeam(ms, glow, outerLength * 0.92f, outerStartRadius * 0.9f, outerEndRadius, outerSideR, outerSideG, outerSideB, 72, 0);
        ms.m_85849_();
        ms.m_85836_();
        ms.m_252880_(0.0f, -0.08f * scaleXY, 0.0f);
        JetRudderRenderer.drawBeam(ms, glow, outerLength * 0.92f, outerStartRadius * 0.9f, outerEndRadius, outerSideR, outerSideG, outerSideB, 72, 0);
        ms.m_85849_();
        ms.m_85849_();
    }

    public int m_142163_() {
        return 1024;
    }

    private static void drawBeam(PoseStack ms, VertexConsumer vc, float length, float startRadius, float endRadius, int r, int g, int b, int alphaStart, int alphaEnd) {
        Matrix4f pose = ms.m_85850_().m_252922_();
        float sx0 = -startRadius;
        float sx1 = startRadius;
        float sy0 = -startRadius;
        float sy1 = startRadius;
        float ex0 = -endRadius;
        float ex1 = endRadius;
        float ey0 = -endRadius;
        float ey1 = endRadius;
        JetRudderRenderer.addQuadGradient(vc, pose, sx0, sy0, 0.0f, sx1, sy0, 0.0f, ex1, ey0, length, ex0, ey0, length, r, g, b, alphaStart, alphaEnd);
        JetRudderRenderer.addQuadGradient(vc, pose, sx1, sy0, 0.0f, sx1, sy1, 0.0f, ex1, ey1, length, ex1, ey0, length, r, g, b, alphaStart, alphaEnd);
        JetRudderRenderer.addQuadGradient(vc, pose, sx1, sy1, 0.0f, sx0, sy1, 0.0f, ex0, ey1, length, ex1, ey1, length, r, g, b, alphaStart, alphaEnd);
        JetRudderRenderer.addQuadGradient(vc, pose, sx0, sy1, 0.0f, sx0, sy0, 0.0f, ex0, ey0, length, ex0, ey1, length, r, g, b, alphaStart, alphaEnd);
        JetRudderRenderer.addQuadGradient(vc, pose, 0.0f, sy0, 0.0f, 0.0f, sy1, 0.0f, 0.0f, ey1, length, 0.0f, ey0, length, r, g, b, alphaStart, alphaEnd);
        JetRudderRenderer.addQuadGradient(vc, pose, sx0, 0.0f, 0.0f, sx1, 0.0f, 0.0f, ex1, 0.0f, length, ex0, 0.0f, length, r, g, b, alphaStart, alphaEnd);
    }

    private static void addQuadGradient(VertexConsumer vc, Matrix4f pose, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, int r, int g, int b, int alphaNear, int alphaFar) {
        vc.m_252986_(pose, x0, y0, z0).m_6122_(r, g, b, alphaNear).m_5752_();
        vc.m_252986_(pose, x1, y1, z1).m_6122_(r, g, b, alphaNear).m_5752_();
        vc.m_252986_(pose, x2, y2, z2).m_6122_(r, g, b, alphaFar).m_5752_();
        vc.m_252986_(pose, x3, y3, z3).m_6122_(r, g, b, alphaFar).m_5752_();
    }

    private static int lerpColor(float t, int start, int end) {
        return Mth.m_14045_((int)Math.round(Mth.m_14179_((float)t, (float)start, (float)end)), (int)0, (int)255);
    }

    private static int scaleColor(int color, float factor) {
        return Mth.m_14045_((int)Math.round((float)color * factor), (int)0, (int)255);
    }
}

