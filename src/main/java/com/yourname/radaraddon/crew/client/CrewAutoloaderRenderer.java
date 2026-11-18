package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderRules;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * CREW-L1 (PL-027): the carousel autoloader drawn by its block entity (placeholder until ART-AL1: a part's model
 * {@code radaraddon:block/crew_autoloader_<base|carousel|lift|rammer>} is used when that file exists, else simple boxes).
 * Base still; carousel turns cell by cell in SELECT; the lift arm rises in LIFT and stays up through the rams; the rammer
 * pushes toward the gun in each ram. Turns with the turret (TurretFrames.renderTurn) and faces the gun as built. Draws
 * into the buffer the block entity dispatcher gives (no own batch). Top-level.
 */
public final class CrewAutoloaderRenderer implements BlockEntityRenderer<CrewAutoloaderBlockEntity> {
    static final String[] PARTS = {"base", "carousel", "lift", "rammer"};
    private static final BlockState BASE = Blocks.GRAY_CONCRETE.defaultBlockState(), METAL = Blocks.IRON_BLOCK.defaultBlockState(),
            ROUND = Blocks.CUT_COPPER.defaultBlockState(), CHARGE = Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState();
    static final float LIFT_UP = 70f, RAM_STROKE = 0.9f;
    /** Rammer rod (demo run 11-18: it used to sit under the breech): tip at rest this far behind the breech cell's centre, rod length. */
    static final float RAM_REST = 1.1f, ROD = 0.9f;

    public CrewAutoloaderRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static ResourceLocation part(String name) {
        return new ResourceLocation("radaraddon", "block/crew_autoloader_" + name);
    }

    @Override
    public void render(CrewAutoloaderBlockEntity be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        pose.pushPose();
        double[] turn = TurretFrames.renderTurn(be.getLevel(), be.getBlockPos(), pt);
        if (turn != null) {
            pose.translate(turn[0], turn[1], turn[2]);
            pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
            pose.translate(-turn[0], -turn[1], -turn[2]);
        }
        int phase = be.phase();
        float facingDeg = 180f - be.gunFacing().toYRot();
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);                                   // the gun's way as built is the parts' north
        pose.mulPose(Axis.YP.rotationDegrees(facingDeg));
        pose.translate(-0.5, 0, -0.5);
        float t = be.phaseTicks() + (phase == CrewAutoloaderRules.IDLE ? 0f : pt);
        float carousel = carouselDeg(be, phase, t);
        float lift = liftDeg(phase, t);
        float ram = ramOut(phase, t);

        if (!model(pose, buf, "base", light, overlay)) box(pose, buf, BASE, 0, 0, 0, 1, 0.22f, 1, light, overlay);
        pose.pushPose();                                                // carousel about the block's vertical centre line
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-carousel));
        pose.translate(-0.5, 0, -0.5);
        if (!model(pose, buf, "carousel", light, overlay)) {
            box(pose, buf, METAL, 0.08f, 0.22f, 0.08f, 0.92f, 0.3f, 0.92f, light, overlay);
            for (int i = 0; i < CrewAutoloaderRules.SLOTS; i++) {     // the rounds aboard, a cell each
                double a = Math.toRadians(i * 360.0 / CrewAutoloaderRules.SLOTS);
                float x = (float) (0.5 + 0.34 * Math.sin(a)), z = (float) (0.5 - 0.34 * Math.cos(a));
                if (be.filled(CrewAutoloaderRules.SLOTS + i)) box(pose, buf, CHARGE, x - 0.04f, 0.3f, z - 0.04f, x + 0.04f, 0.38f, z + 0.04f, light, overlay);
                if (be.filled(i)) box(pose, buf, ROUND, x - 0.03f, 0.38f, z - 0.03f, x + 0.03f, 0.46f, z + 0.03f, light, overlay);
            }
        }
        pose.popPose();
        pose.pushPose();                                                // lift arm: hinged at the back edge, rises toward the gun
        pose.translate(0.5, 0.3, 0.85);
        pose.mulPose(Axis.XP.rotationDegrees(lift));
        pose.translate(-0.5, -0.3, -0.85);
        if (!model(pose, buf, "lift", light, overlay)) box(pose, buf, METAL, 0.42f, 0.3f, 0.3f, 0.58f, 0.36f, 0.85f, light, overlay);
        pose.popPose();
        int[] g = be.gunOffset();
        if (g == null) {                                                // gun not seen yet: the old spot on the block
            pose.pushPose();
            pose.translate(0, 0, -ram);
            if (!model(pose, buf, "rammer", light, overlay)) box(pose, buf, METAL, 0.46f, 0.62f, 0.55f, 0.54f, 0.7f, 1.0f, light, overlay);
            pose.popPose();
        }
        pose.popPose();
        if (g != null) {
            // rammer (demo run 11-18): along the gun's axis into the breech, the cell above the trunnion (TK-022: the gun sits
            // on top of it); the loading angle is level, so the stroke is horizontal toward the muzzle
            pose.pushPose();
            pose.translate(g[0] + 0.5, g[1] + 1.5, g[2] + 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(facingDeg));
            float tip = RAM_REST - ram;                                 // + = behind the breech centre (the gun points to -z here)
            if (!model(pose, buf, "rammer", light, overlay)) box(pose, buf, METAL, -0.05f, -0.05f, tip, 0.05f, 0.05f, tip + ROD, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** The carousel's turn (deg): the cell under the lift, turning on to the target cell through SELECT. */
    static float carouselDeg(CrewAutoloaderBlockEntity be, int phase, float t) {
        float step = 360f / CrewAutoloaderRules.SLOTS;
        float base = be.cellUnder() * step;
        if (phase != CrewAutoloaderRules.SELECT || be.targetCell() < 0) return base;
        float f = Math.min(1f, t / Math.max(1, be.selectTicks()));
        return base + CrewAutoloaderRules.cellsBetween(be.cellUnder(), be.targetCell()) * step * f;
    }

    static float liftDeg(int phase, float t) {
        if (phase == CrewAutoloaderRules.LIFT) return LIFT_UP * Math.min(1f, t / CrewAutoloaderRules.LIFT_TICKS);
        if (phase == CrewAutoloaderRules.RAM_SHOT || phase == CrewAutoloaderRules.RAM_CHARGE) return LIFT_UP;
        if (phase == CrewAutoloaderRules.RETURN) return LIFT_UP * Math.max(0f, 1f - t / CrewAutoloaderRules.RETURN_TICKS);
        return 0f;
    }

    static float ramOut(int phase, float t) {
        if (phase != CrewAutoloaderRules.RAM_SHOT && phase != CrewAutoloaderRules.RAM_CHARGE) return 0f;
        float f = Math.min(1f, t / CrewAutoloaderRules.RAM_TICKS);
        return RAM_STROKE * (f < 0.5f ? f * 2f : (1f - f) * 2f);     // out and back each ram
    }

    /** ART-AL1's part model when its file exists (registered by CrewClient); false: draw the placeholder. */
    private static boolean model(PoseStack pose, MultiBufferSource buf, String name, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel m = mc.getModelManager().getModel(part(name));
        if (m == null || m == mc.getModelManager().getMissingModel()) return false;
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(RenderType.cutout()), null, m, 1f, 1f, 1f,
                light, overlay, ModelData.EMPTY, RenderType.cutout());
        return true;
    }

    private static void box(PoseStack pose, MultiBufferSource buf, BlockState s, float x0, float y0, float z0, float x1, float y1, float z1,
                            int light, int overlay) {
        pose.pushPose();
        pose.translate(x0, y0, z0);
        pose.scale(x1 - x0, y1 - y0, z1 - z0);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buf, light, overlay, ModelData.EMPTY, RenderType.solid());
        pose.popPose();
    }
}
