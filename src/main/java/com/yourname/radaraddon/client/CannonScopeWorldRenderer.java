package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.Map;

/**
 * 炮镜世界渲染。组装态用挂点 + 炮前向/上向（含 VS 方向变换）；
 * Create 结构体 MVP 在船上会丢船坞变换导致模型消失，故不依赖该路径。
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CannonScopeWorldRenderer {

    private CannonScopeWorldRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Map<Long, CannonScopeAttachments.Attachment> all = CannonScopeAttachments.allClient(mc.level);
        if (all.isEmpty()) return;

        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 cam = event.getCamera().getPosition();
        float pt = event.getPartialTick();
        BlockState state = RadarAddonMod.CANNON_SCOPE_BLOCK.get().defaultBlockState();

        for (var e : all.entrySet()) {
            CannonScopeAttachments.Attachment att = e.getValue();
            if (att == null || att.isEmpty()) continue;
            BlockPos mount = BlockPos.of(e.getKey());
            double side = att.side();

            PitchOrientedContraptionEntity poce = resolvePoce(mc, mount);
            if (poce != null && poce.isAlive()) {
                renderAssembled(pose, buffers, state, cam, pt, poce, mount, side, mc);
            } else {
                renderLoose(pose, buffers, state, cam, mc, mount, side);
            }
        }
        buffers.endBatch();
    }

    private static void renderAssembled(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                        BlockState state, Vec3 cam, float pt,
                                        PitchOrientedContraptionEntity poce, BlockPos mount,
                                        double side, Minecraft mc) {
        Vec3 attach = CannonScopeAttachments.scopeWorldOnPoce(poce, side, pt);
        if (attach.distanceToSqr(mc.player.position()) > 96 * 96) return;

        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mount);
        if (ship == null) ship = VSCompat.getShipAt(mc.level, mount);

        Vec3 fwd = CannonScopeAim.worldLookFromPoce(poce, pt, ship);
        Vec3 up = CannonScopeAim.worldUpFromPoce(poce, pt, ship);

        pose.pushPose();
        pose.translate(attach.x - cam.x, attach.y - cam.y, attach.z - cam.z);
        CannonScopeContraptionRenderer.mulBasis(pose, fwd, up);
        pose.translate(-0.5, -0.5, -0.5);
        pose.scale(CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE);
        CannonScopeContraptionRenderer.renderScopeModel(
                mc, pose, buffers, state, BlockPos.containing(attach), side < 0);
        pose.popPose();
    }

    private static void renderLoose(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                    BlockState state, Vec3 cam, Minecraft mc,
                                    BlockPos mount, double side) {
        Vec3 attach = CannonScopeAttachments.scopeWorldLoose(mc.level, mount, side);
        if (attach.distanceToSqr(mc.player.position()) > 96 * 96) return;

        Direction aim = CannonScopeAttachments.aimFacing(mc.level, mount);
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mount);
        if (ship == null) ship = VSCompat.getShipAt(mc.level, mount);

        Vec3 fwd = new Vec3(aim.getStepX(), aim.getStepY(), aim.getStepZ());
        Vec3 up = new Vec3(0, 1, 0);
        if (ship != null) {
            Vec3 wf = VS2ReflectionHelper.transformDirectionToWorld(ship, fwd);
            Vec3 wu = VS2ReflectionHelper.transformDirectionToWorld(ship, up);
            if (wf != null && wf.lengthSqr() > 1e-8) fwd = wf.normalize();
            if (wu != null && wu.lengthSqr() > 1e-8) up = wu.normalize();
        }

        pose.pushPose();
        pose.translate(attach.x - cam.x, attach.y - cam.y, attach.z - cam.z);
        if (ship != null) {
            CannonScopeContraptionRenderer.mulBasis(pose, fwd, up);
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(180f - aim.toYRot()));
        }
        pose.translate(-0.5, -0.5, -0.5);
        pose.scale(CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE);
        CannonScopeContraptionRenderer.renderScopeModel(
                mc, pose, buffers, state, BlockPos.containing(attach), side < 0);
        pose.popPose();
    }

    @Nullable
    private static PitchOrientedContraptionEntity resolvePoce(Minecraft mc, BlockPos mount) {
        BlockEntity be = mc.level.getBlockEntity(mount);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce != null && poce.isAlive()) return poce;

        Vec3 center = CannonScopeAttachments.blockCenterWorld(mc.level, mount);
        AABB box = new AABB(center, center).inflate(10.0);
        for (PitchOrientedContraptionEntity e : mc.level.getEntitiesOfClass(
                PitchOrientedContraptionEntity.class, box, Entity::isAlive)) {
            BlockPos m = CannonScopeInteract.mountFromPoce(e);
            if (mount.equals(m)) return e;
        }
        return null;
    }
}
