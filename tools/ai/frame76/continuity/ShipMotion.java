package haihou.frame.continuity;

import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Render-thread prototype for opaque VS draw IDs. No entity scan, no Minecraft
 * or VS linkage. The caller owns a separate instance per main view and starts
 * it before the first ship draw. Supply the same ship-to-world transform and
 * shipyard pivot used by the draw, not the simulation pose.
 *
 * Label 0 means unknown. The GPU may apply a candidate only where the current
 * visible surface wrote its label AND the projected previous pixel has the
 * corresponding previous label and compatible depth. Occluders must replace
 * the label. Never rasterize the bounding box as a substitute. Without such
 * attachments, leave this path disconnected and keep camera-only motion.
 */
final class ShipMotion {
    static final int LIMIT = 8;
    private static final double RANGE_SQ = 512.0 * 512.0;
    private static final double CUT_SQ = 64.0 * 64.0;

    private static final class Draw {
        long id;
        int history;
        final Matrix4d transform = new Matrix4d();
        final Matrix4f clip = new Matrix4f();
    }

    private Draw[] current = slots(), previous = slots();
    private int count, previousCount, frame;
    private boolean active;
    private final Matrix4d view = new Matrix4d(), lastView = new Matrix4d();
    private final Matrix4d inverseView = new Matrix4d(), inverseModel = new Matrix4d();
    private final Matrix4d relative = new Matrix4d(), oldRelative = new Matrix4d();
    private final Matrix4d motion = new Matrix4d();
    private final Vector3d eye = new Vector3d(), lastEye = new Vector3d();

    private static Draw[] slots() {
        Draw[] out = new Draw[LIMIT];
        for (int i = 0; i < out.length; ++i) out[i] = new Draw();
        return out;
    }

    void clear() {
        active = false;
        previousCount = count = 0;
    }

    /** vp transforms camera-relative world positions to clip coordinates. */
    void begin(int id, Matrix4dc vp, double x, double y, double z, boolean cut) {
        if (vp == null || !vp.isFinite() || !Double.isFinite(x) ||
                !Double.isFinite(y) || !Double.isFinite(z)) {
            clear();
            return;
        }
        previousCount = active && !cut && id == frame + 1 && eye.distanceSquared(x, y, z) < CUT_SQ ? count : 0;
        Draw[] swap = previous;
        previous = current;
        current = swap;
        count = 0;
        lastView.set(view);
        lastEye.set(eye);
        view.set(vp).invert(inverseView);
        eye.set(x, y, z);
        frame = id;
        active = inverseView.isFinite();
    }

    /** Return the per-frame R8UI label to write on depth-passing fragments. */
    int draw(long id, Matrix4dc shipToWorld, Vector3dc pivot) {
        if (!active || id == 0 || shipToWorld == null || pivot == null ||
                !shipToWorld.isFinite() || !pivot.isFinite() ||
                shipToWorld.m03() != 0 || shipToWorld.m13() != 0 ||
                shipToWorld.m23() != 0 || shipToWorld.m33() != 1) return 0;
        for (int i = 0; i < count; ++i) {
            if (current[i].id != id) continue;
            // A different transform for the same ID may indicate a secondary view.
            if (current[i].transform.equals(shipToWorld, 0.0)) return i + 1;
            current[i].history = 0;
            return 0;
        }
        if (count == LIMIT) return 0;
        relative.translation(-eye.x, -eye.y, -eye.z).mul(shipToWorld).translate(pivot);
        double x = relative.m30(), y = relative.m31(), z = relative.m32();
        if (!(x*x + y*y + z*z < RANGE_SQ) || Math.abs(relative.determinant3x3()) < 1e-9) return 0;

        Draw slot = current[count++];
        slot.id = id;
        slot.transform.set(shipToWorld);
        slot.history = 0;
        for (int i = 0; i < previousCount; ++i) {
            Draw old = previous[i];
            if (old.id != id) continue;
            // Use the SAME pivot for both snapshots, even if the COM moved.
            // This keeps the camera-relative products small in distant shipyards.
            oldRelative.translation(-lastEye.x, -lastEye.y, -lastEye.z).mul(old.transform).translate(pivot);
            x = oldRelative.m30() + lastEye.x - (x + eye.x);
            y = oldRelative.m31() + lastEye.y - (y + eye.y);
            z = oldRelative.m32() + lastEye.z - (z + eye.z);
            if (!(x*x + y*y + z*z < CUT_SQ)) break;
            relative.invertAffine(inverseModel);
            motion.set(lastView).mul(oldRelative).mul(inverseModel).mul(inverseView);
            if (motion.isFinite() && slot.clip.set(motion).isFinite()) slot.history = i + 1;
            break;
        }
        return count;
    }

    /**
     * Export current-clip to previous-clip in GLSL column-major order. Returns
     * the expected previous label, or zero if the shader must ignore this slot.
     */
    int export(int id, int label, float[] out, int offset) {
        if (!active || id != frame || label <= 0 || label > count) return 0;
        Draw slot = current[label - 1];
        if (slot.history != 0) slot.clip.get(out, offset);
        return slot.history;
    }
}
