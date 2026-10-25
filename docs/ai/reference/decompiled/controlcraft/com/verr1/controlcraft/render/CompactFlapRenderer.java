/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.jozufozu.flywheel.core.PartialModel
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  com.simibubi.create.foundation.render.CachedBufferer
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  com.simibubi.create.foundation.utility.AngleHelper
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.renderer.ItemBlockRenderTypes
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.client.renderer.texture.TextureAtlasSprite
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.world.inventory.InventoryMenu
 *  net.minecraft.world.level.BlockAndTintGetter
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix3f
 *  org.joml.Matrix4f
 *  org.joml.Quaternionf
 */
package com.verr1.controlcraft.render;

import com.jozufozu.flywheel.core.PartialModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlock;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public class CompactFlapRenderer
extends SafeBlockEntityRenderer<CompactFlapBlockEntity> {
    private static final float FLAP_MIN_Y = 0.4375f;
    private static final float FLAP_MAX_Y = 0.5625f;
    private static final float FULL_TEXTURE_UNITS = 16.0f;
    private static final float DEFAULT_VISIBLE_DEPTH_UNITS = 14.0f;

    public CompactFlapRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(CompactFlapBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        float angle = be.getClientAnimatedAngle().getValue(partialTicks);
        float tilt = be.getClientAnimatedTilt().getValue(partialTicks);
        Direction facing = be.getDirection();
        boolean invisibleBase = MinecraftUtils.getValueOptional(be.m_58900_(), CompactFlapBlock.INVISIBLE).orElse(false);
        Direction offsetDirection = be.clientRenderVertical();
        double offsetDistance = be.clientRenderOffset();
        Vec3 renderOffset = new Vec3((double)offsetDirection.m_122429_(), (double)offsetDirection.m_122430_(), (double)offsetDirection.m_122431_()).m_82490_(offsetDistance);
        BlockState renderMaterial = be.renderMaterial();
        if (!be.hasRenderMaterial()) {
            CompactFlapRenderer.renderPartialModel(be, ms, bufferSource, light, facing, invisibleBase, renderOffset, angle, tilt);
            return;
        }
        TextureAtlasSprite sprite = CompactFlapRenderer.getSprite(renderMaterial, be.hasRenderMaterial());
        int tint = CompactFlapRenderer.getTint(be, renderMaterial, be.hasRenderMaterial());
        RenderType renderType = be.hasRenderMaterial() ? ItemBlockRenderTypes.m_109282_((BlockState)renderMaterial) : RenderType.m_110451_();
        VertexConsumer consumer = bufferSource.m_6299_(renderType);
        float widthUnits = (float)(16.0 * be.clientFlapWidth());
        float depthUnits = invisibleBase ? 16.0f : 14.0f;
        float minX = (16.0f - widthUnits) / 2.0f / 16.0f;
        float maxX = (16.0f + widthUnits) / 2.0f / 16.0f;
        float minZ = invisibleBase ? 0.0f : 0.3125f;
        float maxZ = minZ + depthUnits / 16.0f;
        float widthCropMin = (16.0f - widthUnits) / 2.0f / 16.0f;
        float widthCropMax = 1.0f - widthCropMin;
        float depthCropMin = (16.0f - depthUnits) / 2.0f / 16.0f;
        float depthCropMax = 1.0f - depthCropMin;
        ms.m_85836_();
        ms.m_85837_(renderOffset.f_82479_, renderOffset.f_82480_, renderOffset.f_82481_);
        CompactFlapRenderer.rotateCentered(ms, be.leftDirection(), tilt);
        CompactFlapRenderer.rotateCentered(ms, facing, angle);
        CompactFlapRenderer.orientModelToFacing(ms, facing);
        CompactFlapRenderer.renderBox(ms, consumer, sprite, light, overlay, tint, minX, 0.4375f, minZ, maxX, 0.5625f, maxZ, widthCropMin, widthCropMax, depthCropMin, depthCropMax);
        ms.m_85849_();
    }

    private static void renderPartialModel(CompactFlapBlockEntity be, PoseStack ms, MultiBufferSource bufferSource, int light, Direction facing, boolean invisibleBase, Vec3 renderOffset, float angle, float tilt) {
        BlockState state = be.m_58900_();
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
        float widthScale = (float)be.clientFlapWidth();
        SuperByteBuffer flapBuffer = CachedBufferer.partialFacing((PartialModel)(invisibleBase ? ControlCraftPartialModels.WING_CONTROLLER_TOP_WIDER : ControlCraftPartialModels.WING_CONTROLLER_TOP), (BlockState)state);
        float wx = facing.m_122434_() == Direction.Axis.X ? 1.0f : widthScale;
        float wz = facing.m_122434_() == Direction.Axis.X ? widthScale : 1.0f;
        ((SuperByteBuffer)((SuperByteBuffer)((SuperByteBuffer)flapBuffer.translate(renderOffset)).rotateCentered(be.leftDirection(), (float)Math.toRadians(tilt)).rotateCentered(facing, (float)Math.toRadians(angle)).centre()).scale(wx, 1.0f, wz).unCentre()).light(light).renderInto(ms, solid);
    }

    private static void orientModelToFacing(PoseStack ms, Direction facing) {
        float horizontal = AngleHelper.horizontalAngle((Direction)facing);
        float vertical = AngleHelper.verticalAngle((Direction)facing);
        CompactFlapRenderer.rotateCentered(ms, Direction.UP, horizontal);
        CompactFlapRenderer.rotateCentered(ms, Direction.EAST, vertical);
    }

    private static TextureAtlasSprite getSprite(BlockState material, boolean useMaterial) {
        Minecraft minecraft = Minecraft.m_91087_();
        if (useMaterial) {
            return minecraft.m_91289_().m_110907_().m_110893_(material).m_6160_();
        }
        return (TextureAtlasSprite)minecraft.m_91258_(InventoryMenu.f_39692_).apply(ControlCraft.asResource("block/compact_flap/flap_rotation"));
    }

    private static int getTint(CompactFlapBlockEntity be, BlockState material, boolean useMaterial) {
        if (!useMaterial || be.m_58904_() == null) {
            return 0xFFFFFF;
        }
        int tint = Minecraft.m_91087_().m_91298_().m_92577_(material, (BlockAndTintGetter)be.m_58904_(), be.m_58899_(), 0);
        return tint == -1 ? 0xFFFFFF : tint;
    }

    private static void rotateCentered(PoseStack ms, Direction axis, float angleDegrees) {
        if (angleDegrees == 0.0f) {
            return;
        }
        Quaternionf rotation = new Quaternionf().fromAxisAngleDeg((float)axis.m_122429_(), (float)axis.m_122430_(), (float)axis.m_122431_(), angleDegrees);
        CompactFlapRenderer.rotateCentered(ms, rotation);
    }

    private static void rotateCentered(PoseStack ms, Quaternionf rotation) {
        ms.m_252880_(0.5f, 0.5f, 0.5f);
        ms.m_252781_(rotation);
        ms.m_252880_(-0.5f, -0.5f, -0.5f);
    }

    private static void renderBox(PoseStack ms, VertexConsumer consumer, TextureAtlasSprite sprite, int light, int overlay, int tint, float minX, float minY, float minZ, float maxX, float maxY, float maxZ, float widthCropMin, float widthCropMax, float depthCropMin, float depthCropMax) {
        Matrix4f pose = ms.m_85850_().m_252922_();
        Matrix3f normal = ms.m_85850_().m_252943_();
        float uWidthMin = CompactFlapRenderer.lerpU(sprite, widthCropMin);
        float uWidthMax = CompactFlapRenderer.lerpU(sprite, widthCropMax);
        float uDepthMin = CompactFlapRenderer.lerpU(sprite, depthCropMin);
        float uDepthMax = CompactFlapRenderer.lerpU(sprite, depthCropMax);
        float vDepthMin = CompactFlapRenderer.lerpV(sprite, depthCropMin);
        float vDepthMax = CompactFlapRenderer.lerpV(sprite, depthCropMax);
        float vHeightMin = CompactFlapRenderer.lerpV(sprite, 0.4375f);
        float vHeightMax = CompactFlapRenderer.lerpV(sprite, 0.5625f);
        float r = (float)(tint >> 16 & 0xFF) / 255.0f;
        float g = (float)(tint >> 8 & 0xFF) / 255.0f;
        float b = (float)(tint & 0xFF) / 255.0f;
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, 0.0f, -1.0f, 0.0f, minX, minY, maxZ, uWidthMin, vDepthMax, maxX, minY, maxZ, uWidthMax, vDepthMax, maxX, minY, minZ, uWidthMax, vDepthMin, minX, minY, minZ, uWidthMin, vDepthMin);
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, 0.0f, 1.0f, 0.0f, minX, maxY, minZ, uWidthMin, vDepthMin, maxX, maxY, minZ, uWidthMax, vDepthMin, maxX, maxY, maxZ, uWidthMax, vDepthMax, minX, maxY, maxZ, uWidthMin, vDepthMax);
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, 0.0f, 0.0f, -1.0f, maxX, maxY, minZ, uWidthMax, vHeightMin, minX, maxY, minZ, uWidthMin, vHeightMin, minX, minY, minZ, uWidthMin, vHeightMax, maxX, minY, minZ, uWidthMax, vHeightMax);
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, 0.0f, 0.0f, 1.0f, minX, maxY, maxZ, uWidthMin, vHeightMin, maxX, maxY, maxZ, uWidthMax, vHeightMin, maxX, minY, maxZ, uWidthMax, vHeightMax, minX, minY, maxZ, uWidthMin, vHeightMax);
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, -1.0f, 0.0f, 0.0f, minX, maxY, minZ, uDepthMin, vHeightMin, minX, maxY, maxZ, uDepthMax, vHeightMin, minX, minY, maxZ, uDepthMax, vHeightMax, minX, minY, minZ, uDepthMin, vHeightMax);
        CompactFlapRenderer.putFace(consumer, pose, normal, light, overlay, r, g, b, 1.0f, 0.0f, 0.0f, maxX, maxY, maxZ, uDepthMax, vHeightMin, maxX, maxY, minZ, uDepthMin, vHeightMin, maxX, minY, minZ, uDepthMin, vHeightMax, maxX, minY, maxZ, uDepthMax, vHeightMax);
    }

    private static void putFace(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, int light, int overlay, float r, float g, float b, float nx, float ny, float nz, float x0, float y0, float z0, float u0, float v0, float x1, float y1, float z1, float u1, float v1, float x2, float y2, float z2, float u2, float v2, float x3, float y3, float z3, float u3, float v3) {
        CompactFlapRenderer.putVertex(consumer, pose, normal, x0, y0, z0, u0, v0, light, overlay, r, g, b, nx, ny, nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x1, y1, z1, u1, v1, light, overlay, r, g, b, nx, ny, nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x2, y2, z2, u2, v2, light, overlay, r, g, b, nx, ny, nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x3, y3, z3, u3, v3, light, overlay, r, g, b, nx, ny, nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x3, y3, z3, u3, v3, light, overlay, r, g, b, -nx, -ny, -nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x2, y2, z2, u2, v2, light, overlay, r, g, b, -nx, -ny, -nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x1, y1, z1, u1, v1, light, overlay, r, g, b, -nx, -ny, -nz);
        CompactFlapRenderer.putVertex(consumer, pose, normal, x0, y0, z0, u0, v0, light, overlay, r, g, b, -nx, -ny, -nz);
    }

    private static void putVertex(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, float x, float y, float z, float u, float v, int light, int overlay, float r, float g, float b, float nx, float ny, float nz) {
        consumer.m_252986_(pose, x, y, z).m_85950_(r, g, b, 1.0f).m_7421_(u, v).m_86008_(overlay).m_85969_(light).m_252939_(normal, nx, ny, nz).m_5752_();
    }

    private static float lerpU(TextureAtlasSprite sprite, float fraction) {
        return sprite.m_118409_() + (sprite.m_118410_() - sprite.m_118409_()) * fraction;
    }

    private static float lerpV(TextureAtlasSprite sprite, float fraction) {
        return sprite.m_118411_() + (sprite.m_118412_() - sprite.m_118411_()) * fraction;
    }

    public int m_142163_() {
        return 1024;
    }
}

