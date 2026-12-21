package haihou.frame.continuity;

import org.joml.Matrix4d;
import org.joml.Matrix4f;

/** The forward clip transform is already rounded. Invert in double precision
 * before rounding its inverse, then validate what the GPU will actually get. */
public final class StableCamera {
    private StableCamera() {}
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final System.Logger LOG = System.getLogger("HaihouFrame");
    private static int cuts;

    private static boolean valid(Matrix4f forward, Matrix4f backward) {
        Matrix4f product = new Matrix4f(forward).mul(backward);
        return product.isFinite() && product.equals(IDENTITY, .001f);
    }

    public static boolean derive(Matrix4f backward, Matrix4f forward, String stage) {
        if (!"clipToPrevClip".equals(stage)) throw new IllegalArgumentException(stage);
        // Keep every previously valid float result bit-for-bit.
        float original = forward.determinant();
        if (Float.isFinite(original) && Math.abs(original) >= 1e-8f) {
            forward.invert(backward);
            if (valid(forward, backward)) return false;
        }
        Matrix4d precise = new Matrix4d(forward);
        double determinant = precise.determinant();
        if (Double.isFinite(determinant) && Math.abs(determinant) >= 1e-8) {
            backward.set(precise.invert());
            if (valid(forward, backward)) return false;
        }
        // Same reset path as a discontinuous frame index. Both clip transforms
        // are identity for this frame only. Projection checks remain upstream.
        forward.identity();
        backward.identity();
        int n=++cuts;
        if ((n & (n-1))==0) LOG.log(System.Logger.Level.INFO, "[HaihouFrame] Invalid clip history reset, count="+n);
        return true;
    }
}
