package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

/** Frame-local transform. Picking and drawing use the very same render pose on moving craft. */
final class MountShiftView {
    static final Vec3[] UNIT = {new Vec3(1,0,0), new Vec3(0,1,0), new Vec3(0,0,1)};
    final Matrix4f view, clip, inverse;
    final Vec3 camera;
    final double[] right, up;
    final Vec3[] axes = new Vec3[3], starts = new Vec3[3];
    Vec3 origin = Vec3.ZERO, ray = Vec3.ZERO;
    static final double LENGTH = .52;
    int hover = -1;
    @Nullable Direction face;
    boolean embeddedFace;

    MountShiftView(Matrix4f view, Matrix4f projection) {
        this.view = view;
        clip = new Matrix4f(projection).mul(view);
        inverse = new Matrix4f(clip).invert();
        Matrix4f local = new Matrix4f(view).invert();
        camera = vec(local.transformPosition(new Vector3f()));
        right = basis(local.transformDirection(new Vector3f(1,0,0)));
        up = basis(local.transformDirection(new Vector3f(0,1,0)));
    }

    @Nullable static MountShiftView create(RenderLevelStageEvent event, ClientLevel level, BlockPos pos, int id) {
        Vec3 point = Vec3.atCenterOf(pos), camera = event.getCamera().getPosition();
        Matrix4f view = new Matrix4f(event.getPoseStack().last().pose());
        if (id != 0) {
            if (!(level.getEntity(id) instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity e)) return null;
            Vec3 pivot = new Vec3(.5, .5, .5);
            Vec3 world = e.toGlobalVector(pivot, event.getPartialTick());
            boolean onShip = VsPhysics.isShipyardBlock(level, BlockPos.containing(world));
            var ship = onShip ? VsPhysics.shipAt(level, pos) : null;
            if (onShip && ship == null) return null;
            if (onShip) world = VsPhysics.pointToWorld(ship, world, true);
            if (world == null) return null;
            Matrix4f transform = new Matrix4f();
            for (int i = 0; i < 3; i++) {
                Vec3 end = e.toGlobalVector(pivot.add(UNIT[i]), event.getPartialTick());
                if (onShip) end = VsPhysics.pointToWorld(ship, end, true);
                if (end == null) return null;
                Vec3 v = end.subtract(world);
                transform.setColumn(i, new org.joml.Vector4f((float)v.x, (float)v.y, (float)v.z, 0));
            }
            Vec3 offset = world.subtract(camera);
            transform.setTranslation((float)offset.x, (float)offset.y, (float)offset.z);
            view.mul(transform);
        } else if (VsPhysics.isShipyardBlock(level, pos)) {
            Object ship = VsPhysics.shipAt(level, pos);
            Vec3 world = VsPhysics.pointToWorld(ship, point, true);
            if (world == null) return null;
            Matrix4f transform = new Matrix4f();
            for (int i = 0; i < 3; i++) {
                Vec3 end = VsPhysics.pointToWorld(ship, point.add(UNIT[i]), true);
                if (end == null) return null;
                Vec3 v = end.subtract(world);
                transform.setColumn(i, new org.joml.Vector4f((float)v.x, (float)v.y, (float)v.z, 0));
            }
            Vec3 offset = world.subtract(camera);
            transform.setTranslation((float)offset.x, (float)offset.y, (float)offset.z);
            view.mul(transform);
        } else {
            Vec3 offset = point.subtract(camera);
            view.translate((float)offset.x, (float)offset.y, (float)offset.z);
        }
        return new MountShiftView(view, event.getProjectionMatrix());
    }

    private static double[] basis(Vector3f v) { v.normalize(); return new double[]{v.x, v.y, v.z}; }
    private static Vec3 vec(Vector3f v) { return new Vec3(v.x, v.y, v.z); }

    void pick(AABB bounds, @Nullable AABB embedded, float x, float y) {
        origin = vec(inverse.transformProject(new Vector3f(x,y,-1)));
        ray = vec(inverse.transformProject(new Vector3f(x,y,0))).subtract(origin).normalize();
        Vec3 center = bounds.getCenter();
        double best = .07 * .07;
        for (int i = 0; i < 3; i++) {
            Vec3 axis = axes[i] = camera.subtract(center).dot(UNIT[i]) < 0 ? UNIT[i].scale(-1) : UNIT[i];
            double extent = Direction.Axis.values()[i].choose(bounds.getXsize(), bounds.getYsize(), bounds.getZsize()) * .5;
            Vec3 start = starts[i] = center.add(axis.scale(extent));
            double t = projection(start, axis);
            if (!Double.isFinite(t) || t < -.02 || t > LENGTH + .06) continue;
            Vec3 delta = start.add(axis.scale(Math.max(0, Math.min(LENGTH,t)))).subtract(origin);
            double depth = ray.dot(delta);
            double distance = delta.lengthSqr() - depth * depth;
            if (depth > 0 && distance < best) { best = distance; hover = i; }
        }
        if (hover >= 0) return;
        double hit = face(bounds, Double.POSITIVE_INFINITY);
        if (embedded != null) embeddedFace = face(embedded, hit) < hit;
    }

    double projection(Vec3 start, Vec3 axis) {
        Vec3 delta = origin.subtract(start);
        return MountShiftMath.projection(ray.dot(axis), delta.dot(ray), delta.dot(axis));
    }

    private double face(AABB box, double best) {
        Vec3 hit = box.clip(origin, origin.add(ray.scale(24))).orElse(null);
        if (hit == null || origin.distanceToSqr(hit) >= best) return best;
        Vec3 d = hit.subtract(box.getCenter());
        face = Direction.getNearest(d.x/box.getXsize(), d.y/box.getYsize(), d.z/box.getZsize());
        return origin.distanceToSqr(hit);
    }
}
