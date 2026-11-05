package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RackReleaseVisual;
import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.network.RackReleasePacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RLV-5: draws a cold-ejected rack AAM in its aircraft's DRAWN frame (VS render transform) until the motor lights, then
 * hands over to the real entity. Pure drawing: no entity state, no server effect. Any missing piece (ship not loaded,
 * transform null) draws the entity as before.
 */
public final class RackReleaseVisualClient {
    private static final Map<Integer, RackReleaseState> STATES = new ConcurrentHashMap<>();
    /** Drop a state this long after it arrived (ignite max 40 + margin). */
    private static final long KEEP_TICKS = AamRackSettings.IGNITE_MAX + 40L;
    private static final int MAX_STATES = 128;

    private RackReleaseVisualClient() {}

    public static void handle(RackReleasePacket p) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || p == null) return;
        if (!RackReleaseVisual.valid(p.seatX, p.seatY, p.seatZ, p.axisX, p.axisY, p.axisZ, p.igniteTicks,
                AamRackSettings.IGNITE_MAX) || !RackReleaseVisual.validSlide(p.slide)) {
            return;
        }
        prune(level.getGameTime());
        if (STATES.size() >= MAX_STATES) return;
        STATES.put(p.entity, new RackReleaseState(p.shipId, p.seatX, p.seatY, p.seatZ, p.axisX, p.axisY, p.axisZ,
                p.igniteTicks, p.slide, level.getGameTime()));
        puff(level, p);
    }

    /** Cold-eject puff at the DRAWN pylon (the server no longer sends one for ejected rounds). */
    private static void puff(Level level, RackReleasePacket p) {
        try {
            Object ship = VS2ReflectionHelper.getShipById(level, p.shipId);
            if (ship == null) return;
            Vec3 at = VS2ReflectionHelper.shipyardPosToWorld(ship, p.seatX, p.seatY, p.seatZ);
            if (at == null) return;
            var r = level.getRandom();
            for (int i = 0; i < 6; i++) {
                level.addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD,
                        at.x + (r.nextDouble() - 0.5) * 0.7, at.y + (r.nextDouble() - 0.5) * 0.3,
                        at.z + (r.nextDouble() - 0.5) * 0.7, 0.0, -0.02, 0.0);
            }
        } catch (RuntimeException e) {
            // Cosmetic only: a VS reflection failure here must not drop the packet's draw state.
        }
    }

    private static void prune(long now) {
        Iterator<Map.Entry<Integer, RackReleaseState>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            RackReleaseState s = it.next().getValue();
            if (now - s.gameTime() > KEEP_TICKS || now < s.gameTime()) it.remove();
        }
    }

    /** Level change / logout. */
    public static void clear() {
        STATES.clear();
    }

    /** Pose result for the renderer: world offset to add, and the drawn yaw/pitch (deg). */
    public record Pose(double dx, double dy, double dz, float yRot, float xRot, boolean done) {}

    /**
     * @return null when this entity is not (or no longer) drawn glued; otherwise the offset from the entity's render
     *         position and the attitude to draw. {@code launchYaw/Pitch} is the attitude the renderer would use itself.
     */
    public static Pose pose(Entity entity, float partialTicks, float entityYaw, float entityPitch) {
        if (entity == null || STATES.isEmpty()) return null;
        RackReleaseState s = STATES.get(entity.getId());
        if (s == null) return null;
        Level level = entity.level();
        double t = entity.tickCount + partialTicks;
        double w = RackReleaseVisual.realWeight(t, s.igniteTicks());
        if (w >= 1.0 || entity.isRemoved()) {
            STATES.remove(entity.getId());
            return null;
        }
        Object ship = VS2ReflectionHelper.getShipById(level, s.shipId());
        if (ship == null) return null;
        double drop = RackReleaseVisual.drop(t);
        double run = RackReleaseVisual.slide(t, s.slide()); // RLV-6: slow platform: slides off along the rack
        double gx0 = s.seatX() + s.axisX() * run, gy0 = s.seatY() - drop + s.axisY() * run, gz0 = s.seatZ() + s.axisZ() * run;
        Vec3 glued = VS2ReflectionHelper.shipyardPosToWorld(ship, gx0, gy0, gz0);
        Vec3 nose = VS2ReflectionHelper.shipyardPosToWorld(ship, gx0 + s.axisX(), gy0 + s.axisY(), gz0 + s.axisZ());
        if (glued == null || nose == null) return null;
        double rx = Mth.lerp(partialTicks, entity.xOld, entity.getX());
        double ry = Mth.lerp(partialTicks, entity.yOld, entity.getY());
        double rz = Mth.lerp(partialTicks, entity.zOld, entity.getZ());
        double[] at = RackReleaseVisual.mix(new double[] { glued.x, glued.y, glued.z }, new double[] { rx, ry, rz }, w);
        Vec3 axis = nose.subtract(glued);
        if (axis.lengthSqr() < 1.0e-8) return null;
        axis = axis.normalize();
        double horiz = Math.sqrt(axis.x * axis.x + axis.z * axis.z);
        float gy = (float) Math.toDegrees(Math.atan2(axis.x, axis.z));
        float gx = (float) (Math.toDegrees(Math.atan2(axis.y, horiz)) - RackReleaseVisual.sinkDeg(t));
        float yRot = gy + Mth.wrapDegrees(entityYaw - gy) * (float) w;
        float xRot = gx + (entityPitch - gx) * (float) w;
        return new Pose(at[0] - rx, at[1] - ry, at[2] - rz, yRot, xRot, false);
    }

    /** Applies {@link #pose}'s offset; returns the pose (null = draw as before). */
    public static Pose apply(PoseStack poseStack, Entity entity, float partialTicks, float entityYaw, float entityPitch) {
        Pose p;
        try {
            p = pose(entity, partialTicks, entityYaw, entityPitch);
        } catch (RuntimeException e) {
            // Drawing aid only: a VS reflection failure must not break the entity render; draw it as before.
            STATES.remove(entity.getId());
            return null;
        }
        if (p != null) poseStack.translate(p.dx(), p.dy(), p.dz());
        return p;
    }
}
