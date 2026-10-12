package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 炮镜模型绘制工具：朝向基矩阵 + 带 AO 的方块烘焙（跟环境光，不发满亮）。
 */
@OnlyIn(Dist.CLIENT)
public final class CannonScopeContraptionRenderer {

    private static final ResourceLocation MODEL_RIGHT = new ResourceLocation(RadarAddonMod.MOD_ID, "block/cannon_scope");
    private static final ResourceLocation MODEL_LEFT = new ResourceLocation(RadarAddonMod.MOD_ID, "block/cannon_scope_left");

    private CannonScopeContraptionRenderer() {}

    public static void renderAttached(AbstractContraptionEntity entity,
                                      ContraptionMatrices matrices,
                                      MultiBufferSource buffers) {
        if (!(entity instanceof PitchOrientedContraptionEntity poce) || !poce.isAlive()) return;
        if (matrices == null || !matrices.isReady()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        BlockPos mount = CannonScopeInteract.mountFromPoce(poce);
        if (mount == null) return;
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(mc.level, mount);
        if (att == null || att.isEmpty()) return;

        double side = att.side();
        Direction fire = poce.getInitialOrientation();
        if (fire == null) fire = Direction.SOUTH;

        Vec3 local = CannonScopeAttachments.localAttachOnPoce(fire, side);
        PoseStack mvp = matrices.getModelViewProjection();
        BlockState state = RadarAddonMod.CANNON_SCOPE_BLOCK.get().defaultBlockState();

        mvp.pushPose();
        mvp.translate(local.x, local.y, local.z);
        mulLocalBasis(mvp, fire);
        mvp.translate(-0.5, -0.5, -0.5);
        mvp.scale(CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE, CannonScopeAttachments.MODEL_SCALE);
        renderScopeModel(mc, mvp, buffers, state, mount, side < 0);
        mvp.popPose();
    }

    private static void mulLocalBasis(PoseStack pose, Direction fire) {
        Vec3 fwd = new Vec3(fire.getStepX(), fire.getStepY(), fire.getStepZ());
        mulBasis(pose, fwd, new Vec3(0, 1, 0));
    }

    static void mulBasis(PoseStack pose, Vec3 fwd, Vec3 upHint) {
        Vector3f f = new Vector3f((float) fwd.x, (float) fwd.y, (float) fwd.z).normalize();
        Vector3f up = new Vector3f((float) upHint.x, (float) upHint.y, (float) upHint.z);
        Vector3f right = new Vector3f(f).cross(up);
        if (right.lengthSquared() < 1e-8f) {
            up.set(0f, 1f, 0f);
            right.set(f).cross(up);
        }
        right.normalize();
        up.set(right).cross(f).normalize();

        Matrix4f m = new Matrix4f();
        m.m00(right.x); m.m01(right.y); m.m02(right.z); m.m03(0f);
        m.m10(up.x);    m.m11(up.y);    m.m12(up.z);    m.m13(0f);
        m.m20(-f.x);    m.m21(-f.y);    m.m22(-f.z);    m.m23(0f);
        m.m30(0f);      m.m31(0f);      m.m32(0f);      m.m33(1f);
        pose.last().pose().mul(m);
        pose.last().normal().mul(m.normal(new org.joml.Matrix3f()));
    }

    /**
     * @param lightPos 用于采样环境光/AO 的方块坐标（炮座或挂点）
     */
    static void renderScopeModel(Minecraft mc, PoseStack pose, MultiBufferSource buffers,
                                 BlockState state, BlockPos lightPos, boolean left) {
        BakedModel model = mc.getModelManager().getModel(left ? MODEL_LEFT : MODEL_RIGHT);
        if (model == null || model == mc.getModelManager().getMissingModel()) {
            int light = LevelRenderer.getLightColor(mc.level, lightPos);
            mc.getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            return;
        }
        var rand = RandomSource.create(42L);
        // tesselateBlock：有 AO 时走环境光遮蔽，面朝向有明暗差，不再满亮平涂
        for (RenderType rt : model.getRenderTypes(state, rand, ModelData.EMPTY)) {
            mc.getBlockRenderer().getModelRenderer().tesselateBlock(
                    mc.level,
                    model,
                    state,
                    lightPos,
                    pose,
                    buffers.getBuffer(rt),
                    false,
                    rand,
                    42L,
                    OverlayTexture.NO_OVERLAY,
                    ModelData.EMPTY,
                    rt);
        }
    }
}
