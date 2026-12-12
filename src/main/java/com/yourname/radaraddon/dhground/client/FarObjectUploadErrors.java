package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import org.lwjgl.opengl.GL11;

/** GL errors are sticky across unrelated draws on the render context. */
final class FarObjectUploadErrors {
    private static long inherited;

    static void before(String lane) {
        int code = drain();
        if (code == GL11.GL_NO_ERROR) return;
        if (++inherited == 1 || (inherited & 255) == 0)
            RadarAddonMod.LOGGER.warn("[FarMesh] GL error {} already pending before {} upload ({} batches)", code, lane, inherited);
    }

    static int drain() {
        int code = GL11.glGetError();
        if (code == GL11.GL_NO_ERROR) return code;
        for (int i = 0; i < 15; i++) {
            if (GL11.glGetError() == GL11.GL_NO_ERROR) return code;
        }
        throw new IllegalStateException("GL error queue did not drain before FarMesh upload");
    }
}
