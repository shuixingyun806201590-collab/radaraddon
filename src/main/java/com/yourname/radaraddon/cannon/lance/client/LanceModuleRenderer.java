package com.yourname.radaraddon.cannon.lance.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.cannon.lance.LanceAnimMath;
import com.yourname.radaraddon.cannon.lance.LanceAnimPose;
import com.yourname.radaraddon.cannon.lance.LanceBlockEntity;
import com.yourname.radaraddon.cannon.lance.LanceModuleBlock;
import com.yourname.radaraddon.cannon.lance.LanceModuleKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Quaternionf;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/**
 * LANCE-2 光矛可动件与发光层（BlockEntityRenderer）。
 * <p>
 * 放置的方块与组装后的 CBC 炮体走同一个 BER：Create 把带 NBT 的炮件 BE 放进 contraption 的 specialRenderedBlockEntities，
 * Flywheel 开（无实例化 → 回落 BER）/关两条路径都用炮体自己的变换画它，VS 船上的变换也由 Create/VS 负责；
 * 视距/剔除跟炮体或方块本身。本类只画少量可动件（拨杆 3、风扇 5、内镜 5、充能条 2 个 cube）与叠层，不碰全局 Tesselator。
 * <ul>
 * <li>机匣：调焦拨杆（枢轴 1.22,0.54,0.91 绕 X）、冷却风扇（0.5,0.4,2.155 绕 Z）、散热片热态叠层（warm/hot 连续插值，红热全亮）。</li>
 * <li>散热节：热态叠层。</li>
 * <li>炮口：内镜座+镜片前移、充能条（0.5,0.5,0.33 缩放）emissive 全亮、镜片按阶段色发光。</li>
 * </ul>
 * 状态来自 LanceBeamPacket（phase/stage/heat/charge），不加协议字段（light_lance 通道仍 v1）。
 */
public final class LanceModuleRenderer implements BlockEntityRenderer<BigCannonBlockEntity> {
    static final String P = "block/light_lance/";
    public static final ResourceLocation LEVER = rl("parts/receiver_lever");
    public static final ResourceLocation FAN = rl("parts/receiver_fan");
    public static final ResourceLocation SEATS = rl("parts/muzzle_focus_seats");
    public static final ResourceLocation LENS = rl("parts/muzzle_focus_lens");
    public static final ResourceLocation CHARGE = rl("parts/muzzle_charge");
    public static final ResourceLocation CHARGE_EMISSIVE = rl("parts/muzzle_charge_emissive");
    public static final ResourceLocation RECEIVER_WARM = rl("receiver_warm_fins");
    public static final ResourceLocation RECEIVER_HOT = rl("receiver_hot_fins");
    public static final ResourceLocation RADIATOR_WARM = rl("radiator_warm_fins");
    public static final ResourceLocation RADIATOR_HOT = rl("radiator_hot_fins");
    public static final ResourceLocation[] ALL = {LEVER, FAN, SEATS, LENS, CHARGE, CHARGE_EMISSIVE,
            RECEIVER_WARM, RECEIVER_HOT, RADIATOR_WARM, RADIATOR_HOT};
    private static final float DEG = (float) (Math.PI / 180.0);
    /** 热态叠层相对模块中心放大，避免与底层同面 z-fight。 */
    private static final float INFLATE = 1.002f;

    public LanceModuleRenderer(BlockEntityRendererProvider.Context ctx) {}

    static ResourceLocation rl(String path) {
        return new ResourceLocation("radaraddon", P + path);
    }

    @Override
    public void render(BigCannonBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        if (!(be instanceof LanceBlockEntity lbe)) return;
        BlockState st = be.getBlockState();
        if (!(st.getBlock() instanceof LanceModuleBlock mb) || mb.kind() == LanceModuleKind.GUIDE) return;
        if (!st.hasProperty(BlockStateProperties.FACING)) return;
        LanceAnimPose pose = LanceClientBeams.poseFor(lbe.clientLanceId, partial);
        int[] rot = LanceAnimMath.facingRotation(st.getValue(BlockStateProperties.FACING).getSerializedName());
        ps.pushPose();
        ps.translate(0.5, 0.5, 0.5);
        ps.mulPose(new Quaternionf().rotateYXZ(-rot[1] * DEG, -rot[0] * DEG, 0f));
        ps.translate(-0.5, -0.5, -0.5);
        VertexConsumer cutout = buffers.getBuffer(Sheets.cutoutBlockSheet());
        switch (mb.kind()) {
            case RECEIVER -> {
                ps.pushPose();
                pivot(ps, LanceAnimMath.LEVER_PIVOT, () -> ps.mulPose(Axis.XP.rotationDegrees((float) pose.leverDeg)));
                model(ps, cutout, st, LEVER, 1f, 1f, 1f, light);
                ps.popPose();
                ps.pushPose();
                pivot(ps, LanceAnimMath.FAN_PIVOT, () -> ps.mulPose(Axis.ZP.rotationDegrees((float) pose.fanDeg)));
                model(ps, cutout, st, FAN, 1f, 1f, 1f, light);
                ps.popPose();
                heat(ps, buffers, st, pose, light, RECEIVER_WARM, RECEIVER_HOT, new double[]{0.5, 0.6, 1.0});
            }
            case RADIATOR -> heat(ps, buffers, st, pose, light, RADIATOR_WARM, RADIATOR_HOT, new double[]{0.5, 0.5, 0.5});
            case MUZZLE -> {
                ps.pushPose();
                ps.translate(0, 0, -pose.lensForward); // 模型前向 -Z
                model(ps, cutout, st, SEATS, 1f, 1f, 1f, light);
                model(ps, cutout, st, LENS, 1f, 1f, 1f, light);
                if (pose.lensGlow > 0.02) {
                    VertexConsumer glow = new LanceAlphaConsumer(buffers.getBuffer(Sheets.translucentCullBlockSheet()), (float) (0.6 * pose.lensGlow));
                    model(ps, glow, st, LENS, r(pose.tint), g(pose.tint), b(pose.tint), LightTexture.FULL_BRIGHT);
                }
                if (pose.chargeVisible()) {
                    pivot(ps, LanceAnimMath.CHARGE_PIVOT, () -> {
                        float s = (float) pose.chargeScale;
                        ps.scale(s, s, s);
                    });
                    model(ps, cutout, st, CHARGE, 1f, 1f, 1f, light);
                    if (pose.emissive > 0.01) {
                        VertexConsumer em = new LanceAlphaConsumer(buffers.getBuffer(Sheets.translucentCullBlockSheet()), (float) pose.emissive);
                        model(ps, em, st, CHARGE_EMISSIVE, 1f, 1f, 1f, LightTexture.FULL_BRIGHT);
                    }
                }
                ps.popPose();
            }
            default -> { }
        }
        ps.popPose();
    }

    /** 散热片热态：warm 图集按 warmAlpha、hot 图集按 hotAlpha 叠在冷模型上；越红越亮（趋向全亮）。 */
    private static void heat(PoseStack ps, MultiBufferSource buffers, BlockState st, LanceAnimPose pose, int light,
                             ResourceLocation warm, ResourceLocation hot, double[] center) {
        if (pose.warmAlpha <= 0.01) return;
        ps.pushPose();
        ps.translate(center[0], center[1], center[2]);
        ps.scale(INFLATE, INFLATE, INFLATE);
        ps.translate(-center[0], -center[1], -center[2]);
        VertexConsumer t = buffers.getBuffer(Sheets.translucentCullBlockSheet());
        model(ps, new LanceAlphaConsumer(t, (float) pose.warmAlpha), st, warm, 1f, 1f, 1f, light);
        if (pose.hotAlpha > 0.01) {
            int block = Math.max(LightTexture.block(light), (int) Math.round(15 * pose.hotLight));
            int hotLight = LightTexture.pack(block, Math.max(LightTexture.sky(light), (int) Math.round(15 * pose.hotLight)));
            model(ps, new LanceAlphaConsumer(t, (float) pose.hotAlpha), st, hot, 1f, 1f, 1f, hotLight);
        }
        ps.popPose();
    }

    private static void pivot(PoseStack ps, double[] p, Runnable op) {
        ps.translate(p[0], p[1], p[2]);
        op.run();
        ps.translate(-p[0], -p[1], -p[2]);
    }

    private static void model(PoseStack ps, VertexConsumer vc, BlockState st, ResourceLocation id, float r, float g, float b, int light) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel m = mc.getModelManager().getModel(id);
        if (m == null || m == mc.getModelManager().getMissingModel()) return;
        mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), vc, st, m, r, g, b, light,
                OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
    }

    static float r(int rgb) { return ((rgb >> 16) & 0xFF) / 255f; }
    static float g(int rgb) { return ((rgb >> 8) & 0xFF) / 255f; }
    static float b(int rgb) { return (rgb & 0xFF) / 255f; }

    @Override
    public boolean shouldRenderOffScreen(BigCannonBlockEntity be) {
        return true; // 机匣模型伸出方块 1.2 格
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
