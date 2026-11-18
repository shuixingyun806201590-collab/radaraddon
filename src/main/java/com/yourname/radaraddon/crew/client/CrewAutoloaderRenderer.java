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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * CREW-L1 (PL-027): the carousel autoloader, drawn by its controller's block entity (3 x 3 drawn to 3.5, 4 x 4 drawn to 4.5;
 * user 11-18). User 11-18 "这个装弹臂细节约等于0 需要重新设计 完全参考 t90 的自动装弹机": placeholder parts after the T-72 / T-90
 * AZ autoloader, each replaced by ART-AL1's model {@code radaraddon:block/crew_autoloader_<part>} once that file exists:
 * <ul>
 *   <li>base plate and centre drum; the carousel of two-tier CASSETTES (one per round, 2 units wide for a big round): the
 *   projectile lies in the lower tier, its charge in the upper, both radial with the NOSE INWARD; the carousel turns the
 *   cassettes so the selected one comes to the loading position (behind the gun, the frame's +z);</li>
 *   <li>the elevator: a lift frame with two guide rails at the loading position and a carriage that grips the whole cassette and
 *   lifts it until the projectile tier is on the breech line, then steps it one tier (down) for the charge, then lowers it;</li>
 *   <li>the chain rammer: a housing behind the lift and a chain of linked segments that runs out along the line into the
 *   breech and back, once for the projectile and once for the charge (the rammed round rides in front of it);</li>
 *   <li>the spent-cartridge catcher beside the breech: the cartridge CBC hands back on the next load drops into it.</li>
 * </ul>
 * Rounds are the stored stacks drawn with their own CBC / add-on models at real size ({@link CrewRoundDraw}, user 11-18).
 * Turns with the turret (TurretFrames.renderTurn), faces the gun as built; draws into the buffer the dispatcher gives.
 * Top-level.
 */
public final class CrewAutoloaderRenderer implements BlockEntityRenderer<CrewAutoloaderBlockEntity> {
    /** ART-AL1 part models (registered by CrewClient when the file exists). */
    static final String[] PARTS = {"base", "drum", "cassette", "cassette_large", "lift_frame", "lift_carriage", "rammer_housing", "chain", "catcher"};
    private static final BlockState PLATE_S = Blocks.GRAY_CONCRETE.defaultBlockState(), METAL = Blocks.IRON_BLOCK.defaultBlockState(),
            DARK = Blocks.BLACK_CONCRETE.defaultBlockState(), GREEN = Blocks.GREEN_TERRACOTTA.defaultBlockState(),
            LINK_A = Blocks.IRON_BLOCK.defaultBlockState(), LINK_B = Blocks.GRAY_CONCRETE.defaultBlockState();
    /** Base plate thickness, a tray floor's thickness, the gap between the two tiers' round bottoms (≈ 0.625 round + floor). */
    static final float PLATE = 0.03f, FLOOR = 0.025f, TIER = 0.66f;
    /** The lower tier's round bottom above the carousel's base; a cassette's length (radial) and its frame height. */
    static final float Y0 = PLATE + FLOOR, CASSETTE_LEN = 1.04f, FRAME_H = 1.32f;
    /** Ticks a spent cartridge is drawn dropping into the catcher. */
    static final int EJECT_TICKS = 16;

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
        int size = be.size();
        float t = be.phaseTicks() + (phase == CrewAutoloaderRules.IDLE ? 0f : pt);
        float c0 = (float) CrewAutoloaderRules.ringCentre(size), edge = (float) CrewAutoloaderRules.ringEdge(size);
        float facingDeg = 180f - be.gunFacing().toYRot();
        float carousel = carouselDeg(be, phase, t);
        int lifted = be.trayCell();
        boolean up = lifted >= 0 && (CrewAutoloaderRules.raised(phase) || phase == CrewAutoloaderRules.LOWER_CASSETTE);

        pose.pushPose();
        pose.translate(c0, 0, c0);
        pose.mulPose(Axis.YP.rotationDegrees(facingDeg));               // the gun's way = -z, the loading position = +z
        // ---- base plate + drum
        if (!model(pose, buf, "base", light, overlay)) box(pose, buf, PLATE_S, -edge, 0, -edge, edge, PLATE, edge, light, overlay);
        float rIn = edge - CASSETTE_LEN;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-carousel));
        float hw = Math.max(0.2f, rIn - 0.03f) * 0.72f;                   // a box inside the inner ends' circle
        if (!model(pose, buf, "drum", light, overlay)) box(pose, buf, GREEN, -hw, PLATE, -hw, hw, FRAME_H, hw, light, overlay);
        pose.popPose();
        // ---- the carousel's cassettes (one per round start unit; an empty unit: an empty one-unit cassette)
        int n = CrewAutoloaderRules.SLOTS;
        for (int u = 0; u < n; u++) {
            if (u > 0 && be.unitsAt(u - 1) >= CrewAutoloaderRules.BIG_UNITS) continue;      // the second unit of a big round
            int units = Math.max(1, be.unitsAt(u));
            if (up && u == lifted) continue;                                 // on the elevator
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) CrewAutoloaderRules.unitDeg(u, units, carousel)));   // outward = +z
            cassette(be, u, units, pose, buf, light, overlay, edge);
            pose.popPose();
        }
        // ---- the elevator at the loading position (+z): rails, crossbar, carriage + the lifted cassette
        float line = lineY(be);                                             // the breech line above the base
        float liftTo = line - (Y0 + 0.3125f);                               // puts the lower tier's centre on the line
        float h = up ? (float) CrewAutoloaderRules.carriage(phase, t, liftTo, TIER, be.chargeOnly()) : 0f;
        float railX = 0.46f, railZ = edge + 0.07f, railTop = line + TIER + 0.45f;
        if (!model(pose, buf, "lift_frame", light, overlay)) {
            box(pose, buf, DARK, -railX - 0.04f, 0, railZ - 0.04f, -railX + 0.04f, railTop, railZ + 0.04f, light, overlay);
            box(pose, buf, DARK, railX - 0.04f, 0, railZ - 0.04f, railX + 0.04f, railTop, railZ + 0.04f, light, overlay);
            box(pose, buf, DARK, -railX - 0.04f, railTop - 0.08f, railZ - 0.04f, railX + 0.04f, railTop, railZ + 0.04f, light, overlay);
        }
        pose.pushPose();
        pose.translate(0, h, 0);
        if (!model(pose, buf, "lift_carriage", light, overlay)) {
            box(pose, buf, METAL, -railX, 0.02f, railZ - 0.06f, railX, 0.16f, railZ + 0.06f, light, overlay);          // crosshead on the rails
            box(pose, buf, METAL, -0.40f, 0.0f, rIn, -0.36f, 0.06f, railZ, light, overlay);                            // two arms under the cassette
            box(pose, buf, METAL, 0.36f, 0.0f, rIn, 0.40f, 0.06f, railZ, light, overlay);
            box(pose, buf, METAL, -0.40f, 0.06f, edge - 0.06f, -0.36f, 0.5f, edge, light, overlay);                    // grips on its end plate
            box(pose, buf, METAL, 0.36f, 0.06f, edge - 0.06f, 0.40f, 0.5f, edge, light, overlay);
        }
        if (up) cassette(be, lifted, Math.max(1, be.unitsAt(lifted)), pose, buf, light, overlay, edge);
        pose.popPose();
        // ---- the chain rammer: housing behind the lift, chain out along the line into the breech
        float[] b = breechLocal(be, c0, facingDeg, line);                   // the breech's centre in this frame
        float baseZ = edge;                                                 // a lifted round's base (outer end)
        float dx = b[0], dz = b[2] - baseZ, len = (float) Math.hypot(dx, dz);
        if (len < 0.3f) { dx = 0; dz = -1; len = 1; }
        float ux = dx / len, uz = dz / len;                                 // the ram direction (toward the breech)
        float housingZ = railZ + 0.42f;
        if (!model(pose, buf, "rammer_housing", light, overlay)) {
            box(pose, buf, DARK, -0.2f, line - 0.18f, housingZ - 0.28f, 0.2f, line + 0.18f, housingZ + 0.28f, light, overlay);
            box(pose, buf, METAL, -0.08f, line - 0.08f, housingZ - 0.34f, 0.08f, line + 0.08f, housingZ - 0.28f, light, overlay);
        }
        boolean ramming = phase == CrewAutoloaderRules.RAM_PROJECTILE || phase == CrewAutoloaderRules.RAM_CHARGE;
        int takenAt = be.ramTakenAt();
        float age = takenAt < 0 ? -1f : t - takenAt;
        float reach = ramming ? (float) CrewAutoloaderRules.chain(age) : 0f;
        float stroke = len;                                                  // the round's base from the cassette's edge to the breech centre
        float tipX = ux * stroke * reach, tipZ = baseZ + 0.02f + uz * stroke * reach;
        chain(pose, buf, light, overlay, 0, line, housingZ - 0.34f, tipX, tipZ);
        // the round being rammed rides in front of the chain until it is in (half the stroke), then it is the breech's
        ItemStack fly = be.flying();
        if (ramming && !fly.isEmpty() && age >= 0 && age < CrewAutoloaderRules.RAM_TICKS / 2f) {
            float[] z = CrewRoundDraw.size(fly);
            pose.pushPose();
            pose.translate(tipX + ux * z[0] / 2, line - z[2] / 2, tipZ + uz * z[0] / 2);
            pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(-ux, -uz))));
            CrewRoundDraw.drawReal(fly, pose, buf, light, overlay);
            pose.popPose();
        }
        // ---- the spent-cartridge catcher beside the breech (one side of the ram line), and a cartridge dropping into it
        float sx = uz, sz = -ux;                                             // the side (the gunner's right as built)
        float cx = b[0] + sx * 0.85f, cz = b[2] + sz * 0.85f, cy = line - 0.85f;
        if (!model(pose, buf, "catcher", light, overlay)) {
            box(pose, buf, DARK, cx - 0.3f, cy, cz - 0.35f, cx + 0.3f, cy + 0.04f, cz + 0.35f, light, overlay);
            box(pose, buf, DARK, cx - 0.3f, cy, cz - 0.35f, cx - 0.27f, cy + 0.32f, cz + 0.35f, light, overlay);
            box(pose, buf, DARK, cx + 0.27f, cy, cz - 0.35f, cx + 0.3f, cy + 0.32f, cz + 0.35f, light, overlay);
            box(pose, buf, DARK, cx - 0.3f, cy, cz - 0.35f, cx + 0.3f, cy + 0.32f, cz - 0.32f, light, overlay);
            box(pose, buf, DARK, cx - 0.3f, cy, cz + 0.32f, cx + 0.3f, cy + 0.32f, cz + 0.35f, light, overlay);
        }
        ItemStack ej = be.ejected();
        long now = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        float ea = (now - be.ejectedAt()) + pt;
        if (!ej.isEmpty() && ea >= 0 && ea < EJECT_TICKS) {
            float f = ea / EJECT_TICKS;
            float ex0 = b[0] - ux * 0.55f, ez0 = b[2] - uz * 0.55f;          // out of the breech's rear
            float ex = ex0 + (cx - ex0) * f, ez = ez0 + (cz - ez0) * f;
            float ey = line + 0.15f * (1 - f) + (cy + 0.06f - line) * f * f;
            pose.pushPose();
            pose.translate(ex, ey, ez);
            pose.mulPose(Axis.XP.rotationDegrees(90f * f));
            pose.scale(0.8f, 0.8f, 0.8f);
            CrewRoundDraw.drawReal(ej, pose, buf, light, overlay);
            pose.popPose();
        }
        pose.popPose();
        pose.popPose();
    }

    /** The breech line's height above the base: the cell above the trunnion (TK-022: the gun sits on it), its middle. */
    static float lineY(CrewAutoloaderBlockEntity be) {
        int[] g = be.gunOffset();
        return g == null ? 1.5f : g[1] + 1.5f;
    }

    /** The breech's centre in the renderer's frame (ring centre, gun = -z); straight above the ring centre until known. */
    static float[] breechLocal(CrewAutoloaderBlockEntity be, float c0, float facingDeg, float line) {
        int[] g = be.gunOffset();
        if (g == null) return new float[]{0, line, 0};
        double wx = g[0] + 0.5 - c0, wz = g[2] + 0.5 - c0, a = Math.toRadians(facingDeg);
        return new float[]{(float) (wx * Math.cos(a) - wz * Math.sin(a)), line, (float) (wx * Math.sin(a) + wz * Math.cos(a))};
    }

    /**
     * One two-tier cassette in a frame whose +z is outward ({@code edge} its outer end): end plate, floor per tier with side
     * lips, the projectile lying in the lower tier and the charge in the upper, nose inward, outer ends on the end plate.
     */
    private static void cassette(CrewAutoloaderBlockEntity be, int u, int units, PoseStack pose, MultiBufferSource buf, int light, int overlay, float edge) {
        float w = units >= CrewAutoloaderRules.BIG_UNITS ? 0.36f : 0.19f, in = edge - CASSETTE_LEN;
        if (!model(pose, buf, units >= CrewAutoloaderRules.BIG_UNITS ? "cassette_large" : "cassette", light, overlay)) {
            box(pose, buf, DARK, -w, PLATE, edge - 0.03f, w, FRAME_H, edge, light, overlay);                         // end plate
            for (float fy : new float[]{PLATE, PLATE + TIER}) {
                box(pose, buf, METAL, -w, fy, in, w, fy + FLOOR, edge - 0.03f, light, overlay);                       // tier floor
                box(pose, buf, DARK, -w, fy, in, -w + 0.025f, fy + 0.12f, edge - 0.03f, light, overlay);              // side lips
                box(pose, buf, DARK, w - 0.025f, fy, in, w, fy + 0.12f, edge - 0.03f, light, overlay);
            }
        }
        round(be.stack(u), pose, buf, light, overlay, Y0, edge);
        round(be.stack(CrewAutoloaderRules.SLOTS + u), pose, buf, light, overlay, Y0 + TIER, edge);
    }

    /** A round at real size lying radially, nose inward (-z), outer end at the end plate, bottom at {@code y}. */
    private static void round(ItemStack s, PoseStack pose, MultiBufferSource buf, int light, int overlay, float y, float edge) {
        if (s.isEmpty()) return;
        float[] z = CrewRoundDraw.size(s);
        pose.pushPose();
        pose.translate(0, y, edge - 0.035f - z[0] / 2);
        CrewRoundDraw.drawReal(s, pose, buf, light, overlay);
        pose.popPose();
    }

    /** The chain: linked segments from the housing's mouth to its tip, then a ram head at the tip. */
    private static void chain(PoseStack pose, MultiBufferSource buf, int light, int overlay, float x0, float y, float z0, float x1, float z1) {
        float dx = x1 - x0, dz = z1 - z0, len = (float) Math.hypot(dx, dz);
        if (len < 1e-3f) return;
        float step = 0.16f;
        int segs = Math.max(1, (int) Math.ceil(len / step));
        pose.pushPose();
        pose.translate(x0, y, z0);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(-dx, -dz))));   // -z along the chain
        for (int i = 0; i < segs; i++) {
            float a = i * step, bb = Math.min(len, a + step - 0.02f);
            boolean even = (i & 1) == 0;
            if (!model(pose, buf, "chain", light, overlay, -a)) {
                box(pose, buf, even ? LINK_A : LINK_B, even ? -0.05f : -0.03f, even ? -0.03f : -0.05f, -bb, even ? 0.05f : 0.03f, even ? 0.03f : 0.05f, -a, light, overlay);
            }
        }
        box(pose, buf, METAL, -0.11f, -0.11f, -len - 0.04f, 0.11f, 0.11f, -len, light, overlay);   // ram head
        pose.popPose();
    }

    /**
     * The carousel's turn (deg): a SELECT turns one way from where it stood to the selected cassette (centred on its units, so it
     * stops square on the loading position); afterwards it stays there. Client-side memory on the block entity, no jump.
     */
    static float carouselDeg(CrewAutoloaderBlockEntity be, int phase, float t) {
        float step = 360f / CrewAutoloaderRules.SLOTS;
        if (Float.isNaN(be.clientDeg)) be.clientDeg = be.cellUnder() * step;
        int target = be.targetCell();
        if (phase == CrewAutoloaderRules.SELECT && be.clientPhaseSeen != CrewAutoloaderRules.SELECT && target >= 0) {
            be.clientFrom = be.clientDeg;
            be.clientTo = (target + (be.unitsAt(target) >= CrewAutoloaderRules.BIG_UNITS ? 0.5f : 0f)) * step;
        }
        be.clientPhaseSeen = phase;
        if (phase == CrewAutoloaderRules.SELECT && !Float.isNaN(be.clientTo)) {
            float d = ((be.clientTo - be.clientFrom) % 360f + 360f) % 360f;
            return be.clientFrom + d * Math.min(1f, t / Math.max(1, be.selectTicks()));
        }
        if (phase != CrewAutoloaderRules.IDLE && !Float.isNaN(be.clientTo)) be.clientDeg = be.clientTo;
        return be.clientDeg;
    }

    private static boolean model(PoseStack pose, MultiBufferSource buf, String name, int light, int overlay) {
        return model(pose, buf, name, light, overlay, 0f);
    }

    /**
     * ART-AL1's part model when its file exists (registered by CrewClient); false: draw the placeholder. The model's 0..16 is
     * one block about this frame's origin (x / z centred: -8..8 px), {@code dz} shifts it along z (chain segments).
     */
    private static boolean model(PoseStack pose, MultiBufferSource buf, String name, int light, int overlay, float dz) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel m = mc.getModelManager().getModel(part(name));
        if (m == null || m == mc.getModelManager().getMissingModel()) return false;
        pose.pushPose();
        pose.translate(-0.5f, 0, -0.5f + dz);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(RenderType.cutout()), null, m, 1f, 1f, 1f,
                light, overlay, ModelData.EMPTY, RenderType.cutout());
        pose.popPose();
        return true;
    }

    private static void box(PoseStack pose, MultiBufferSource buf, BlockState s, float x0, float y0, float z0, float x1, float y1, float z1,
                            int light, int overlay) {
        pose.pushPose();
        pose.translate(Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1));
        pose.scale(Math.max(1e-3f, Math.abs(x1 - x0)), Math.max(1e-3f, Math.abs(y1 - y0)), Math.max(1e-3f, Math.abs(z1 - z0)));
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buf, light, overlay, ModelData.EMPTY, RenderType.solid());
        pose.popPose();
    }
}
