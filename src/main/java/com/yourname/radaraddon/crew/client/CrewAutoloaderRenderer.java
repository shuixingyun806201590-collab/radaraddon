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
 * CREW-L1 (PL-027): the carousel autoloader (3 x 3 x 1 since user 11-18; drawn from the centre cell only) drawn by its block entity (placeholder until ART-AL1: a part's model
 * {@code radaraddon:block/crew_autoloader_<base|carousel|lift|rammer>} is used when that file exists, else simple boxes).
 * The rounds are the stored stacks drawn with their own CBC / add-on models ({@link CrewRoundDraw}, user 11-18), in the ring
 * and on the lift tray (the tray's round leaves the ring and rides the rammer's stroke into the breech).
 * Base still; carousel turns cell by cell in SELECT; the lift arm rises in LIFT and stays up through the rams; the rammer
 * pushes toward the gun in each ram. Turns with the turret (TurretFrames.renderTurn) and faces the gun as built. Draws
 * into the buffer the block entity dispatcher gives (no own batch). Top-level.
 */
public final class CrewAutoloaderRenderer implements BlockEntityRenderer<CrewAutoloaderBlockEntity> {
    static final String[] PARTS = {"base", "carousel", "lift", "rammer"};
    private static final BlockState BASE = Blocks.GRAY_CONCRETE.defaultBlockState(), METAL = Blocks.IRON_BLOCK.defaultBlockState();
    /**
     * User 11-18: every round at its REAL model size, lying radially nose outward with its outer end on the ring's edge
     * ({@link CrewAutoloaderRules#centreRadius}), at the middle of its units ({@link CrewAutoloaderRules#unitDeg}); the charge on
     * the floor plate, its projectile on top of it. Inside {@link #DRUM} real-size big rounds would touch their neighbours
     * ({@link CrewAutoloaderRules#clearRadius}, CBC: 0.82), so a centre drum covers their inner ends.
     */
    static final float CHARGE_Y = 0.13f;
    static final float DRUM = (float) CrewAutoloaderRules.clearRadius(0.625, CrewAutoloaderRules.BIG_UNITS);
    static final float LIFT_UP = 70f, RAM_STROKE = 0.9f;
    /** The carousel's top (the ring's half width is per size: CrewAutoloaderRules.ringEdge, 1.75 / 2.25 - user 11-18 "3.5x3.5 之类的"). */
    static final float RING_H = 0.6f;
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
        float t = be.phaseTicks() + (phase == CrewAutoloaderRules.IDLE ? 0f : pt);
        float carousel = carouselDeg(be, phase, t);
        float liftF = liftDeg(phase, t) / LIFT_UP;                        // 0 down on the ring .. 1 up behind the breech
        float ram = ramOut(phase, t);
        int size = be.size();
        float c0 = (float) CrewAutoloaderRules.ringCentre(size), ringR = (float) CrewAutoloaderRules.ringEdge(size);
        // user 11-18 "起码 3x3x1": everything about the footprint's centre (this cell's centre), the gun's way = the parts' north
        pose.pushPose();
        pose.translate(c0, 0, c0);
        pose.mulPose(Axis.YP.rotationDegrees(facingDeg));
        if (!model(pose, buf, "base", light, overlay, -0.5f)) {
            box(pose, buf, BASE, -ringR, 0, -ringR, ringR, 0.12f, ringR, light, overlay);           // floor plate 2.8 across
            box(pose, buf, BASE, -0.35f, 0.12f, -0.35f, 0.35f, RING_H, 0.35f, light, overlay);        // hub (the drum turns with the ring)
        }
        pose.pushPose();                                                    // carousel: turns about the centre
        pose.mulPose(Axis.YP.rotationDegrees(-carousel));
        boolean frame = model(pose, buf, "carousel", light, overlay, -0.5f);
        pose.popPose();
        int onTray = be.trayCell();
        int n = CrewAutoloaderRules.SLOTS;
        for (int u = 0; u < n; u++) {                                        // 16 units: a round (+ its charge) per start unit
            int units = Math.max(1, be.unitsAt(u));
            if (be.unitsAt(u) == 0 && !be.filled(n + u)) {                   // empty unit: its rail only
                if (!frame) rail(pose, buf, light, overlay, (float) CrewAutoloaderRules.unitDeg(u, 1, carousel), ringR);
                continue;
            }
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) CrewAutoloaderRules.unitDeg(u, units, carousel)));   // its outward = -z
            float chargeH = 0f;
            if (n + u != onTray && be.filled(n + u)) chargeH = cell(be.stack(n + u), pose, buf, light, overlay, CHARGE_Y, size);
            else if (be.filled(n + u)) chargeH = CrewRoundDraw.size(be.stack(n + u))[2];
            if (u != onTray && be.unitsAt(u) > 0) cell(be.stack(u), pose, buf, light, overlay, CHARGE_Y + Math.max(chargeH, 0.0f) + 0.01f, size);
            pose.popPose();
        }
        if (!frame) {                                                        // the centre drum over the rounds' inner ends
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-carousel));
            box(pose, buf, BASE, -DRUM * 0.75f, 0.12f, -DRUM * 0.75f, DRUM * 0.75f, 1.32f, DRUM * 0.75f, light, overlay);
            pose.popPose();
        }
        pose.popPose();
        // lift: a tray from the ring's edge nearest the breech's rear up to the rammer's start behind the breech, along the gun
        int[] g = be.gunOffset();
        double fx = be.gunFacing().getStepX(), fz = be.gunFacing().getStepZ();       // the gun's way (built frame)
        double rx, ry, rz;                                                  // the rammer's start: behind the breech centre
        if (g != null) {
            rx = g[0] + 0.5 - fx * RAM_REST;
            ry = g[1] + 1.5;
            rz = g[2] + 0.5 - fz * RAM_REST;
        } else {                                                            // gun not seen yet: above the ring's front edge
            rx = c0 + fx * (ringR - 0.3);
            ry = 1.5;
            rz = c0 + fz * (ringR - 0.3);
        }
        double hx = rx - c0, hz = rz - c0, hl = Math.hypot(hx, hz);
        if (hl < 0.3) { hx = -fx; hz = -fz; hl = 1; }                        // the breech right above the centre: rise behind it
        double sx = c0 + hx / hl * (ringR - 0.35), sz = c0 + hz / hl * (ringR - 0.35), sy = RING_H;   // tray start on the ring
        double tx = sx + (rx - sx) * liftF, ty = sy + (ry - 0.12 - sy) * liftF, tz = sz + (rz - sz) * liftF;
        pose.pushPose();
        pose.translate(tx, ty, tz);
        pose.mulPose(Axis.YP.rotationDegrees(facingDeg));
        if (!model(pose, buf, "lift", light, overlay, 0f)) {
            box(pose, buf, METAL, -0.15f, -0.06f, -0.3f, 0.15f, 0f, 0.3f, light, overlay);           // the tray
        }
        if (onTray >= 0) {                                                  // the real round riding up, then pushed with the rammer
            pose.pushPose();
            pose.translate(0, 0, -Math.min(ram, RAM_STROKE));               // the gun is -z here
            CrewRoundDraw.drawReal(be.stack(onTray), pose, buf, light, overlay);   // real size (user 11-18)
            pose.popPose();
        }
        pose.popPose();
        float armTop = (float) (ty - 0.06), armX = (float) tx, armZ = (float) tz;
        if (armTop > RING_H + 0.05f) {                                      // the arm under the tray, down to the floor plate
            pose.pushPose();
            pose.translate(armX, 0, armZ);
            box(pose, buf, METAL, -0.05f, 0.12f, -0.05f, 0.05f, armTop, 0.05f, light, overlay);
            pose.popPose();
        }
        // rammer (demo run 11-18): along the gun's axis into the breech, the cell above the trunnion (TK-022: the gun sits on
        // top of it); the loading angle is level, so the stroke is horizontal toward the muzzle
        pose.pushPose();
        pose.translate(rx + fx * RAM_REST, ry, rz + fz * RAM_REST);
        pose.mulPose(Axis.YP.rotationDegrees(facingDeg));
        float tip = RAM_REST - ram;                                         // + = behind the breech centre (the gun points to -z here)
        if (!model(pose, buf, "rammer", light, overlay, 0f)) box(pose, buf, METAL, -0.05f, -0.05f, tip, 0.05f, 0.05f, tip + ROD, light, overlay);
        pose.popPose();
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

    /**
     * ART-AL1's part model when its file exists (registered by CrewClient); false: draw the placeholder. {@code shift}: the
     * frame here is centred (the footprint's centre / the tray), the model's 0..16 is the centre cell (its -16..32 the 3 x 3).
     */
    private static boolean model(PoseStack pose, MultiBufferSource buf, String name, int light, int overlay, float shift) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel m = mc.getModelManager().getModel(part(name));
        if (m == null || m == mc.getModelManager().getMissingModel()) return false;
        pose.pushPose();
        pose.translate(shift, 0, shift);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(RenderType.cutout()), null, m, 1f, 1f, 1f,
                light, overlay, ModelData.EMPTY, RenderType.cutout());
        pose.popPose();
        return true;
    }

    /** One round at real size (user 11-18), lying radially nose outward (-z), outer end on the ring's edge, bottom at {@code y}; its height. */
    private static float cell(net.minecraft.world.item.ItemStack s, PoseStack pose, MultiBufferSource buf, int light, int overlay, float y, int size) {
        if (s.isEmpty()) return 0f;
        float[] z = CrewRoundDraw.size(s);
        pose.pushPose();
        pose.translate(0, y, -CrewAutoloaderRules.centreRadius(size, z[0]));
        CrewRoundDraw.drawReal(s, pose, buf, light, overlay);
        pose.popPose();
        return z[2];
    }

    /** An empty unit's rail on the floor plate (placeholder frame). */
    private static void rail(PoseStack pose, MultiBufferSource buf, int light, int overlay, float deg, float ringR) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(deg));
        box(pose, buf, METAL, -0.03f, 0.11f, -ringR + 0.05f, 0.03f, CHARGE_Y, -DRUM, light, overlay);
        pose.popPose();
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
