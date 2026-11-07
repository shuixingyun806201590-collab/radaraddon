package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Label choices affect annotations only. Distances use observed positions at the displayed time. */
final class ReplayShipLabels {
    private static final int[] RADII = {500, 1000, 2000, 4000, 6000, 8000};
    private int mode;
    void next() { mode = (mode + 1) % (RADII.length + 1); }
    boolean hoverOnly() { return mode == RADII.length; }
    String label() { return hoverOnly() ? "L 仅悬停" : "L 标签 " + RADII[mode] + " m"; }

    List<Long> visible(Map<Long, int[]> projected, Map<Long, ReplayScreenPose> poses, long selected, Long hover) {
        if (hoverOnly()) return hover != null && projected.containsKey(hover) ? List.of(hover) : List.of();
        ReplayScreenPose own = poses.get(selected);
        if (own == null) return List.of();
        double limit = (double) RADII[mode] * RADII[mode];
        List<Long> visible = new ArrayList<>();
        for (long id : projected.keySet()) {
            ReplayScreenPose other = poses.get(id);
            if (other != null && own.position().distanceSquared(other.position()) <= limit) visible.add(id);
        }
        visible.sort(Comparator.comparingDouble((Long id) -> own.position().distanceSquared(poses.get(id).position()))
                .thenComparing(id -> id != selected).thenComparingLong(Long::longValue));
        return visible;
    }

    /** Hit the closest oriented hull under the cursor. Tiny tactical glyphs also have an 8px point target. */
    static Long hovered(Map<Long, int[]> projected, Map<Long, ReplayScreenPose> poses, Map<Long, ReplayBody> bodies,
                        Matrix4f combined, Vector3d origin, int mouseX, int mouseY, float ndcX, float ndcY, double drawLimit) {
        Matrix4f inverse = new Matrix4f(combined).invert();
        Vector3f start = inverse.transformProject(ndcX, ndcY, -1, new Vector3f());
        Vector3f ray = inverse.transformProject(ndcX, ndcY, 0, new Vector3f()).sub(start).normalize();
        if (!start.isFinite() || !ray.isFinite()) return null;
        Long hit = null, point = null;
        double best = Double.POSITIVE_INFINITY, bestPixel = Double.POSITIVE_INFINITY, bestPointDepth = Double.POSITIVE_INFINITY;
        for (ReplayScreenPose pose : poses.values()) {
            long id = pose.id();
            ReplayBody body = bodies.get(id);
            if (body == null) continue;
            Vector3d centre = new Vector3d(pose.position()).sub(origin);
            if (centre.lengthSquared()>drawLimit*drawLimit) continue;
            double depth = hitDepth(centre, pose.axes(), body, start, ray);
            if (Double.isFinite(depth) && (depth < best || depth == best && (hit == null || id < hit))) {
                best = depth;
                hit = id;
            }
            int[] xy = projected.get(id);
            if(xy==null)continue;
            double pixels = Math.pow(mouseX - xy[0], 2) + Math.pow(mouseY - xy[1], 2);
            double pointDepth = centre.distanceSquared(start.x, start.y, start.z);
            if (pixels <= 64 && (pixels < bestPixel || pixels == bestPixel && (pointDepth < bestPointDepth
                    || pointDepth == bestPointDepth && (point == null || id < point)))) {
                bestPixel = pixels;
                bestPointDepth = pointDepth;
                point = id;
            }
        }
        return hit != null ? hit : point;
    }
    private static double hitDepth(Vector3d centre, Matrix3f axes, ReplayBody body, Vector3f start, Vector3f ray) {
        if (Math.abs(axes.determinant()) < 1e-12) return Double.POSITIVE_INFINITY;
        Matrix3f inverse = new Matrix3f(axes).invert();
        Vector3f local = inverse.transform(new Vector3f((float)(start.x-centre.x), (float)(start.y-centre.y), (float)(start.z-centre.z)));
        Vector3f direction = inverse.transform(new Vector3f(ray));
        double near = 0, far = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            double extent = (axis == 0 ? body.sizeX() : axis == 1 ? body.sizeY() : body.sizeZ()) * .5;
            double at = local.get(axis), d = direction.get(axis);
            if (Math.abs(d) < 1e-10) {
                if (Math.abs(at) > extent) return Double.POSITIVE_INFINITY;
                continue;
            }
            double a = (-extent-at)/d, b = (extent-at)/d;
            near = Math.max(near, Math.min(a,b));
            far = Math.min(far, Math.max(a,b));
            if (far < near) return Double.POSITIVE_INFINITY;
        }
        return near;
    }
}
