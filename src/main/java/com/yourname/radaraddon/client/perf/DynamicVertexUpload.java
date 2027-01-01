package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import static org.lwjgl.opengl.GL45.*;

/** Render thread only. Same mutable storage, byte range, usage hint and binding as glBufferData. */
public final class DynamicVertexUpload {
    private static final boolean DISABLED = Boolean.getBoolean("radaraddon.disableDynamicUpload");
    private static GLCapabilities checked;
    private static boolean supported;
    private static UploadTuner dynamic = new UploadTuner(), fixed = new UploadTuner();

    static int dynamicMask() { return dynamic.selectedMask(); }
    static int staticMask() { return fixed.selectedMask(); }

    private static boolean available() {
        GLCapabilities caps = GL.getCapabilities();
        if (caps != checked) {
            checked = caps;
            UploadBackoff.resetContext();
            supported = caps.OpenGL45 && caps.glNamedBufferData != 0;
            dynamic = new UploadTuner();
            fixed = new UploadTuner();
        }
        return supported;
    }

    public static UploadTuner.Lane lane(int target, ByteBuffer data, int usage) {
        if (DISABLED || target != GL_ARRAY_BUFFER || data == null || data.remaining() < 64
                || !data.isDirect() || (usage != GL_DYNAMIC_DRAW && usage != GL_STATIC_DRAW)
                || !available()) return null;
        return (usage == GL_DYNAMIC_DRAW ? dynamic : fixed).lane(data.remaining());
    }

    private DynamicVertexUpload() {}

    // Only the owning upload call knows the target buffer, even after a VAO switch.
    public static boolean tryUpload(int buffer, int target, ByteBuffer data, int usage) {
        if (DISABLED || target != GL_ARRAY_BUFFER || (usage != GL_DYNAMIC_DRAW && usage != GL_STATIC_DRAW)
                || data == null || data.remaining() < 64 || !data.isDirect()) return false;
        if (buffer == 0 || buffer == -1 || !available()) return false;
        glNamedBufferData(buffer, data, usage);
        return true;
    }
}
