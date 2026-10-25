/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  kotlin.Pair
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.state.BlockState
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import kotlin.Pair;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CameraRenderer
extends SafeBlockEntityRenderer<CameraBlockEntity> {
    public CameraRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(CameraBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        CameraBlockEntity linkedCamera = ClientCameraManager.getLinkedCamera();
        if (linkedCamera != null && linkedCamera.m_58899_().equals((Object)be.m_58899_()) && !linkedCamera.thirdPerson()) {
            return;
        }
        Vector3d view = be.getLocViewForward();
        BlockState state = be.m_58900_();
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110466_());
        SuperByteBuffer lensBuffer = CachedBufferer.partialFacing(ControlCraftPartialModels.CAMERA_LENS, state);
        SuperByteBuffer yawBuffer = CachedBufferer.partialFacing(ControlCraftPartialModels.CAMERA_YAW, state);
        Direction horizontal = be.getDirection();
        Pair<Double, Double> hv = CameraRenderer.angle(horizontal, (Vector3dc)view);
        Direction vertical = switch (horizontal) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.WEST -> Direction.NORTH;
            case Direction.EAST -> Direction.SOUTH;
            case Direction.UP, Direction.SOUTH -> Direction.EAST;
            case Direction.DOWN, Direction.NORTH -> Direction.WEST;
        };
        yawBuffer.rotateCentered(horizontal, ((Double)hv.getFirst()).floatValue()).light(light).renderInto(ms, solid);
        lensBuffer.rotateCentered(horizontal, ((Double)hv.getFirst()).floatValue()).rotateCentered(vertical, ((Double)hv.getSecond()).floatValue()).light(light).renderInto(ms, solid);
    }

    public static Pair<Double, Double> angle(Direction face, Vector3dc view) {
        double horizontal = switch (face) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.NORTH -> Math.atan2(-view.x(), -view.y());
            case Direction.SOUTH -> -Math.atan2(-view.x(), -view.y());
            case Direction.EAST -> Math.atan2(-view.z(), -view.y());
            case Direction.WEST -> -Math.atan2(-view.z(), -view.y());
            case Direction.UP -> Math.atan2(-view.x(), -view.z());
            case Direction.DOWN -> -Math.atan2(-view.x(), -view.z());
        };
        double vertical = switch (face) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.NORTH -> Math.asin(view.z());
            case Direction.SOUTH -> Math.asin(-view.z());
            case Direction.EAST -> Math.asin(view.x());
            case Direction.WEST -> Math.asin(-view.x());
            case Direction.UP -> Math.asin(view.y()) + Math.PI;
            case Direction.DOWN -> Math.asin(-view.y());
        };
        return new Pair((Object)horizontal, (Object)vertical);
    }

    public int m_142163_() {
        return 1024;
    }
}

