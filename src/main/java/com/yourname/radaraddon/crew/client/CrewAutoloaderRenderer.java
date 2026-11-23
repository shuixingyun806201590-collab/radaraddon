package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderGeom;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderRules;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Quaternionf;

/**
 * CREW-L1 v3 (user 11-18: "材质一眼有问题；没有认真参照；动画有逻辑错误、不够丝滑；穿模很多；抛壳动画不行"; coordinator: "一大块黑的"):
 * the T-72 / T-90 style autoloader, every part where {@link CrewAutoloaderGeom} puts it, every part our own textured model
 * ({@code radaraddon:block/crew_autoloader/*}, tools/ai/crew/art/build_autoloader_art.py), every round CBC's own model:
 * v4 (user 11-18 "必须加在上面"): the whole autoloader stands on the turret structure and turns with it (TK-022 turret_live:
 * drawn turned about the ring's pivot by the turret's yaw now; at rest when the turret is not active):
 * <ul>
 *   <li>the base plates of the ring cells (none in the hollow centre the turret's column passes through);</li>
 *   <li>the hub, the turntable (spokes, rim) and its cassettes - two trays,
 *   projectile below, charge above, tips toward the centre - the carousel turning (eased) to bring the selected one to the
 *   loading position behind the gun; the hoist: two rails from the carousel to above the breech line and the carriage
 *   gripping the cassette's end, lifting it, stepping it a tray, lowering it; the chain rammer: housing behind the hoist,
 *   articulated links running out of its mouth along the bore with the head pushing the round's base until the round is in
 *   (it is no longer drawn once its base passes the breech face); the stub catcher beside the breech (no chute: user 11-19) and - only
 *   where the turret has a roof over it - the roof hatch: after a shot the stub drops out of the breech into the catcher,
 *   is pushed up out of it, (the hatch opens and) the stub is thrown out end over end and lies where it lands until the real
 *   spent cartridge is put there.</li>
 * </ul>
 * Smooth: every motion is timed from the synced phase start ({@code gameTime - phaseAt + partialTick}) and eased. Light: each
 * part samples the light where it is (its cell turned with the turret, or the cell above when that one is solid) - never the
 * block's own cell for everything (that drew the earlier carousel black). Model sheet: the entity cutout sheet (faces shaded
 * by normal, as TurretTrunnionRenderer). Top-level.
 */
public final class CrewAutoloaderRenderer implements BlockEntityRenderer<CrewAutoloaderBlockEntity> {
    /** Our part models (registered by CrewClient). */
    static final String[] PARTS = {"base_tile", "hub", "arm_s", "arm_l", "rim_s", "rim_l", "cassette_big", "cassette_std", "rail",
            "carriage", "housing", "link", "head", "catcher", "hatch_frame", "hatch_lid"};
    /** Chain link pitch (blocks). */
    static final double LINK = 0.17;
    /** How long a landed stub is drawn lying (ticks) when no real cartridge comes (no next load). */
    static final int LIE_MAX = 600;
    /** Ticks the landed stub takes to shrink away once the real spent cartridge lies there (no pop to the small dropped item). */
    static final double STUB_SHRINK = 6;
    private static ItemStack stub = ItemStack.EMPTY;

    public CrewAutoloaderRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static ResourceLocation part(String name) {
        return new ResourceLocation("radaraddon", "block/crew_autoloader/" + name);
    }

    @Override
    public boolean shouldRenderOffScreen(CrewAutoloaderBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void render(CrewAutoloaderBlockEntity be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        int size = be.size();
        Ctx c = new Ctx(be, level, pos, buf, pt);
        // v4: everything turns with the turret (the carousel is a live block of it)
        pose.pushPose();
        if (c.ring != null) {
            Vec3 pv = c.ring.pivotCentre();
            double yaw = c.ring.yaw(pt);
            pose.translate(pv.x - pos.getX(), pv.y - pos.getY(), pv.z - pos.getZ());
            pose.mulPose(Axis.YP.rotationDegrees((float) -yaw));
            pose.translate(-(pv.x - pos.getX()), -(pv.y - pos.getY()), -(pv.z - pos.getZ()));
        }
        // the base plates of the ring cells (the hollow centre is the turret column's)
        BlockPos hs = be.hollowStart();
        for (int p = 0; p < CrewAutoloaderRules.parts(size); p++) {
            if (CrewAutoloaderRules.hollowPart(size, p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size, p);
            int ox = hs.getX() + o[0] - pos.getX(), oz = hs.getZ() + o[1] - pos.getZ();
            pose.pushPose();
            pose.translate(ox, 0, oz);
            c.model(pose, "base_tile", new double[]{pos.getX() + ox + 0.5, pos.getY() + 1.2, pos.getZ() + oz + 0.5}, false);
            pose.popPose();
        }
        long now = level.getGameTime();
        int phase = be.phase();
        double t = phase == CrewAutoloaderRules.IDLE ? 0 : (now - be.phaseAt()) + pt;
        double deg = be.loadAngle();
        // LOADER-OPEN-1 3.4: in open mode the whole head group (and the turntable under it) turns to the gun's breech -
        // headYaw from the synced ALIGN timing, no packets per tick; the anchor follows the breech round the gun's pivot
        boolean open = be.openMode();
        double[] of = open ? be.openFacing(t) : null;
        double fx = open ? of[0] : be.gunFacing().getStepX(), fz = open ? of[1] : be.gunFacing().getStepZ();
        double[] axis = be.axis();
        double floor = be.floorY(), baseTop = be.baseTopY();
        double[] anchor = open ? be.openAnchor(fx, fz, deg) : be.anchor();
        // card 3.5: the 4 x 4 lifts and rams SLOW_BIG slower (the server's step uses the same factor)
        double slow = size == CrewAutoloaderRules.LARGE ? CrewAutoloaderRules.SLOW_BIG : 1.0;
        // hub
        c.at(pose, new double[]{axis[0], baseTop, axis[1]}, 0, 0, () -> c.model(pose, "hub", new double[]{axis[0], floor + 0.5, axis[1]}, true));
        // turntable + cassettes, turned so the selected cassette is at the loading position (-F)
        double load = Math.toDegrees(Math.atan2(-fx, -fz));
        double car = be.carousel(t);
        int lifted = be.trayCell();
        boolean up = lifted >= 0 && (CrewAutoloaderRules.raised(phase) || phase == CrewAutoloaderRules.LOWER_CASSETTE);
        int liftedUnits = Math.max(1, be.trayUnits());                     // its size when picked (kept after the projectile left)
        double edge = CrewAutoloaderGeom.edge(size), rc = CrewAutoloaderGeom.pickRadius(size);
        String sfx = size == CrewAutoloaderRules.LARGE ? "_l" : "_s";
        for (int k = 0; k < CrewAutoloaderRules.SLOTS; k++) {
            double a = load + k * 22.5 - car;
            double ar = a + 11.25;
            c.radial(pose, axis, baseTop, ar, 0.45, () -> c.modelOff(pose, "arm" + sfx, c.polar(axis, floor + 0.1, ar, edge * 0.7), 0.5, 0, 0));
            c.radial(pose, axis, baseTop, a, edge - 0.05, () -> c.modelOff(pose, "rim" + sfx, c.polar(axis, floor + 0.2, a, edge - 0.1), 0.5, 0, 0.5));
        }
        for (int u = 0; u < CrewAutoloaderRules.SLOTS; u++) {
            if (u > 0 && be.unitsAt(u - 1) >= CrewAutoloaderRules.BIG_UNITS) continue;   // the second unit of a big round
            if (up && u >= lifted && u < lifted + liftedUnits) continue;              // on the hoist (user 11-18: drawn once, there)
            int units = Math.max(1, be.unitsAt(u));
            double a = load + CrewAutoloaderGeom.cassetteDeg(u, units) - car;
            double[] where = c.polar(axis, floor, a, rc);
            final int uu = u, un = units;
            c.at(pose, where, a, 0, () -> c.cassette(pose, uu, un, where, null, 0));   // model +z outward, nose (-z) inward
        }
        if (anchor != null && (c.ring != null || open)) {
            double[] pick = CrewAutoloaderGeom.pick(axis[0], axis[1], floor, fx, fz, size);
            // ---- the hoist: rails + carriage (+ the lifted cassette)
            double[][] rl = CrewAutoloaderGeom.rails(pick, axis, anchor, fx, fz, deg);
            double[] s = CrewAutoloaderGeom.side(fx, fz);
            for (int k : new int[]{-1, 1}) c.rail(pose, CrewAutoloaderGeom.add(rl[0], s, k * CrewAutoloaderGeom.RAIL_HALF), CrewAutoloaderGeom.add(rl[1], s, k * CrewAutoloaderGeom.RAIL_HALF));
            double[] cr = CrewAutoloaderGeom.carriage(up ? phase : CrewAutoloaderRules.IDLE, phase == CrewAutoloaderRules.LIFT_CASSETTE ? t / slow : t, pick, axis, anchor, fx, fz, deg, be.chargeOnly());
            double[] bottom = {cr[0], cr[1], cr[2]};
            double tilt = cr[3];
            double[] grip = CrewAutoloaderGeom.carriageOnRails(bottom, rl);       // rides the rails; its claws hold the cassette's lugs
            double yawF = load;                                                     // model +z toward -F (rear), its nose (-z) along +F
            c.at(pose, grip, yawF, 0, () -> c.model(pose, "carriage", CrewAutoloaderGeom.add(grip, new double[]{0, 1, 0}, 0.7), true));
            boolean ramming = phase == CrewAutoloaderRules.RAM_PROJECTILE || phase == CrewAutoloaderRules.RAM_CHARGE;
            double age = !ramming || be.ramTakenAt() < 0 ? -1 : (t - be.ramTakenAt()) / slow;
            double reach = ramming ? CrewAutoloaderGeom.chainReach(age, CrewAutoloaderGeom.stroke(), CrewAutoloaderGeom.baseStart()) : 0;
            if (up) {
                ItemStack fly = ramming && age >= 0 ? be.flying() : ItemStack.EMPTY;
                int tier = phase == CrewAutoloaderRules.RAM_CHARGE ? CrewAutoloaderGeom.TRAY_CHARGE : CrewAutoloaderGeom.TRAY_SHOT;
                double travel = CrewAutoloaderGeom.roundTravelAt(age);              // in with the chain, stays in
                double[] fl = fly.isEmpty() || !CrewAutoloaderGeom.roundVisible(travel) ? null : new double[]{tier, travel};
                c.at(pose, bottom, yawF, tilt, () -> c.cassette(pose, lifted, liftedUnits, bottom, fl == null ? null : fly, fl == null ? 0 : fl[1]));
            }
            // ---- the chain rammer: housing, chain from its mouth, head at the tip
            double[] hc = CrewAutoloaderGeom.housing(anchor, fx, fz, deg);
            c.at(pose, hc, yawF, deg, () -> c.modelMid(pose, "housing", hc));
            double[] m = CrewAutoloaderGeom.mouth(anchor, fx, fz, deg);
            double[] d = CrewAutoloaderGeom.bore(fx, fz, deg);
            int n = (int) Math.floor(reach / LINK);
            for (int i = 0; i <= n; i++) {
                double[] p = CrewAutoloaderGeom.add(m, d, reach - i * LINK);
                final double roll = (i & 1) == 0 ? 0 : 90;
                if (i == 0) c.at(pose, p, yawF, deg, () -> c.modelMid(pose, "head", p));
                else c.atRoll(pose, p, yawF, deg, roll, () -> c.modelMid(pose, "link", p));
            }
            // ---- stub: catcher, (in a roof) the hatch, and the stub itself after a shot - no chute (user 11-19)
            int side = be.catchSide();
            double[] cat = CrewAutoloaderGeom.catcher(anchor, fx, fz, side);
            c.at(pose, cat, yawF, 0, () -> c.model(pose, "catcher", CrewAutoloaderGeom.add(cat, new double[]{0, 1, 0}, 0.3), true));
            for (double[][] g : CrewAutoloaderGeom.stay(pick, axis, anchor, fx, fz, deg, side)) c.rail(pose, g[0], g[1]);   // held off the hoist
            double[] h = CrewAutoloaderGeom.hatch(anchor, fx, fz, side);
            double[] launch = CrewAutoloaderGeom.launch(anchor, fx, fz, side, be.roof());
            double tf = (now - be.firedAt()) + pt;
            double lid = tf >= 0 && tf < 200 ? CrewAutoloaderGeom.hatchDeg(tf) : 0;
            if (be.roof()) {                                                    // v4: a hatch only in a roof; else the open top
                c.at(pose, h, yawF, 0, () -> c.model(pose, "hatch_frame", CrewAutoloaderGeom.add(h, new double[]{0, 1, 0}, 0.4), true));
                c.atHinge(pose, h, yawF, lid, () -> c.model(pose, "hatch_lid", CrewAutoloaderGeom.add(h, new double[]{0, 1, 0}, 0.4), true));
            }
            boolean real = be.droppedAt() >= be.firedAt();
            if (tf >= 0 && tf < LIE_MAX) {
                double rest = be.landY(c.ring, pt) + c.stubHalf();                 // centre at rest: standing on what is there
                double landed = CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT + CrewAutoloaderGeom.landTime(launch[1], rest);
                double k = real ? (tf - Math.max(be.droppedAt() - be.firedAt(), landed)) / STUB_SHRINK : 0;   // gives way to the real item
                if (k < 1) c.stub(pose, CrewAutoloaderGeom.stub(tf, anchor, fx, fz, side, rest, be.roof()), yawF, k <= 0 ? 1 : 1 - 0.65 * CrewAutoloaderGeom.ease(k));
            }
        }
        pose.popPose();
    }

    /** One frame's drawing state: the block entity, the ring above (null: none), the light sampler. */
    static final class Ctx {
        final CrewAutoloaderBlockEntity be;
        final Level level;
        final BlockPos pos;
        final MultiBufferSource buf;
        final float pt;
        final TurretRingBlockEntity ring;

        Ctx(CrewAutoloaderBlockEntity be, Level level, BlockPos pos, MultiBufferSource buf, float pt) {
            this.be = be;
            this.level = level;
            this.pos = pos;
            this.buf = buf;
            this.pt = pt;
            this.ring = be.ring();
        }

        /** Light where a point of the turret frame (as built) is now (turned with the turret): its cell, or the cell above when that is lighter. */
        int light(double[] built) {
            Vec3 v = ring == null ? new Vec3(built[0], built[1], built[2]) : CrewAutoloaderBlockEntity.turned(ring, built, pt);
            BlockPos p = BlockPos.containing(v);
            int a = LevelRenderer.getLightColor(level, p), b = LevelRenderer.getLightColor(level, p.above());
            int block = Math.max(a & 0xFFFF, b & 0xFFFF), sky = Math.max(a >>> 16, b >>> 16);
            return block | (sky << 16);
        }

        /** Pose at {@code p} (turret frame, built), turned {@code yawDeg} about +Y, pitched {@code pitchDeg} about +X. */
        void at(PoseStack pose, double[] p, double yawDeg, double pitchDeg, Runnable draw) {
            pose.pushPose();
            pose.translate(p[0] - pos.getX(), p[1] - pos.getY(), p[2] - pos.getZ());
            pose.mulPose(Axis.YP.rotationDegrees((float) yawDeg));
            if (pitchDeg != 0) pose.mulPose(Axis.XP.rotationDegrees((float) pitchDeg));
            draw.run();
            pose.popPose();
        }

        void atRoll(PoseStack pose, double[] p, double yawDeg, double pitchDeg, double rollDeg, Runnable draw) {
            at(pose, p, yawDeg, pitchDeg, () -> {
                pose.mulPose(Axis.ZP.rotationDegrees((float) rollDeg));
                draw.run();
            });
        }

        void atScaled(PoseStack pose, double[] p, double yawDeg, double sy, Runnable draw) {
            at(pose, p, yawDeg, 0, () -> {
                pose.scale(1, (float) sy, 1);
                draw.run();
            });
        }

        /** The hatch lid about its hinge (the lid's rear edge, 5/16 behind the hatch centre), opened {@code deg}. */
        void atHinge(PoseStack pose, double[] h, double yawDeg, double deg, Runnable draw) {
            at(pose, h, yawDeg, 0, () -> {
                pose.translate(0, 0, 5 / 16.0);
                pose.mulPose(Axis.XP.rotationDegrees((float) deg));
                pose.translate(0, 0, -5 / 16.0);
                draw.run();
            });
        }

        /** About the carousel's axis, turned {@code deg} (0 = +z), out {@code r} along the turned +z. */
        void radial(PoseStack pose, double[] axis, double floor, double deg, double r, Runnable draw) {
            pose.pushPose();
            pose.translate(axis[0] - pos.getX(), floor - pos.getY(), axis[1] - pos.getZ());
            pose.mulPose(Axis.YP.rotationDegrees((float) deg));
            pose.translate(0, 0, r);
            draw.run();
            pose.popPose();
        }

        /** A point at radius {@code r}, angle {@code deg} round the axis (turret frame, built). */
        double[] polar(double[] axis, double y, double deg, double r) {
            double a = Math.toRadians(deg);
            return new double[]{axis[0] + Math.sin(a) * r, y, axis[1] + Math.cos(a) * r};
        }

        /** A part model with its origin at the pose's origin (models' origin px (8, 0, 8) = bottom centre). */
        void model(PoseStack pose, String name, double[] lightAt, boolean centred) {
            BakedModel m = get(name);
            if (m == null) return;
            pose.pushPose();
            if (centred) pose.translate(-0.5, 0, -0.5);
            render(pose, m, light(lightAt));
            pose.popPose();
        }

        /** A part model whose origin is at ({@code ox}, {@code oy}, {@code oz}) blocks of its own 0..1 box. */
        void modelOff(PoseStack pose, String name, double[] lightAt, double ox, double oy, double oz) {
            BakedModel m = get(name);
            if (m == null) return;
            pose.pushPose();
            pose.translate(-ox, -oy, -oz);
            render(pose, m, light(lightAt));
            pose.popPose();
        }

        /** A part model whose origin px is (8, 8, 8) (housing, links, head). */
        void modelMid(PoseStack pose, String name, double[] lightAt) {
            BakedModel m = get(name);
            if (m == null) return;
            pose.pushPose();
            pose.translate(-0.5, -0.5, -0.5);
            render(pose, m, light(lightAt));
            pose.popPose();
        }

        BakedModel get(String name) {
            Minecraft mc = Minecraft.getInstance();
            BakedModel m = mc.getModelManager().getModel(part(name));
            return m == null || m == mc.getModelManager().getMissingModel() ? null : m;
        }

        void render(PoseStack pose, BakedModel m, int light) {
            Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(Sheets.cutoutBlockSheet()), null, m,
                    1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        }

        /**
         * A cassette in a frame whose -z is its nose (toward the carousel's centre / the breech), origin its bottom centre:
         * our model, the projectile on the upper tray, the charge on the lower (user 11-19); {@code fly} (the round being rammed, tray 0 or
         * 1 by the phase) drawn moved {@code travel} toward the nose instead.
         */
        void cassette(PoseStack pose, int u, int units, double[] where, ItemStack fly, double travel) {
            int li = light(new double[]{where[0], where[1] + 0.5, where[2]});
            BakedModel m = get(units >= CrewAutoloaderRules.BIG_UNITS ? "cassette_big" : "cassette_std");
            if (m != null) {
                pose.pushPose();
                pose.translate(-0.5, 0, -0.5);
                render(pose, m, li);
                pose.popPose();
            }
            // user 11-19: the projectile in the upper tray (rammed first, the cassette low), the charge in the lower
            round(pose, be.stack(u), CrewAutoloaderGeom.FLOOR + CrewAutoloaderGeom.TRAY_SHOT * CrewAutoloaderGeom.TIER, 0, li);
            round(pose, be.stack(CrewAutoloaderRules.SLOTS + u), CrewAutoloaderGeom.FLOOR + CrewAutoloaderGeom.TRAY_CHARGE * CrewAutoloaderGeom.TIER, 0, li);
            if (fly != null && !fly.isEmpty()) {
                int tier = be.phase() == CrewAutoloaderRules.RAM_CHARGE ? CrewAutoloaderGeom.TRAY_CHARGE : CrewAutoloaderGeom.TRAY_SHOT;
                round(pose, fly, CrewAutoloaderGeom.FLOOR + tier * CrewAutoloaderGeom.TIER, travel, li);
            }
        }

        /** A round lying in a tray, nose at the nose stop (-z), moved {@code travel} further toward -z. */
        void round(PoseStack pose, ItemStack s, double y, double travel, int li) {
            if (s == null || s.isEmpty()) return;
            float[] z = CrewRoundDraw.size(s);
            pose.pushPose();
            pose.translate(0, y, -CrewAutoloaderGeom.LEN / 2 + 1 / 16.0 + z[0] / 2 - travel);
            CrewRoundDraw.drawReal(s, pose, buf, li, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        /** A hoist rail from {@code a} to {@code b}: one-block pieces along the line (the last one shortened). */
        void rail(PoseStack pose, double[] a, double[] b) {
            double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            if (len < 1e-3) return;
            Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, (float) (d[0] / len), (float) (d[1] / len), (float) (d[2] / len));
            for (double s = 0; s < len - 1e-3; s += 1.0) {
                double segL = Math.min(1.0, len - s);
                double[] p = CrewAutoloaderGeom.add(a, d, s / len);
                double[] mid = CrewAutoloaderGeom.add(a, d, (s + segL / 2) / len);
                pose.pushPose();
                pose.translate(p[0] - pos.getX(), p[1] - pos.getY(), p[2] - pos.getZ());
                pose.mulPose(q);
                pose.scale(1, (float) segL, 1);
                model(pose, "rail", mid, true);
                pose.popPose();
            }
        }

        /** The stub {x, y, z, spin, phase}: a spent CBC cartridge, lying along F, rising upright out of the catcher, tumbling in the air. */
        /** The stub's half length (it lands standing); the Geom default without CBC's cartridge. */
        double stubHalf() {
            stubStack();
            return stub.isEmpty() ? CrewAutoloaderGeom.STUB_HALF : CrewRoundDraw.size(stub)[0] / 2;
        }

        private void stubStack() {
            if (stub.isEmpty()) {
                var it = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "big_cartridge"));
                if (it != null) stub = new ItemStack(it);
            }
        }

        /** The stub at {@code st} ({@link CrewAutoloaderGeom#stub}); {@code scale} < 1 only once landed: shrunk onto its foot. */
        void stub(PoseStack pose, double[] st, double yawF, double scale) {
            stubStack();
            if (stub.isEmpty()) return;
            float[] z = CrewRoundDraw.size(stub);
            double[] p = {st[0], st[1] - z[0] / 2 * (1 - scale), st[2]};
            int li = light(p);
            at(pose, p, yawF, -st[3], () -> {
                pose.scale((float) scale, (float) scale, (float) scale);
                pose.translate(0, -z[2] / 2, 0);
                CrewRoundDraw.drawReal(stub, pose, buf, li, OverlayTexture.NO_OVERLAY);
            });
        }
    }

}
