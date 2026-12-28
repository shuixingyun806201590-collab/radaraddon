package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** Render-thread, one reusable integer texture for DH and compiled vanilla world ownership. */
final class DhGroundDhCoverageTexture {
    static final int UNIT = 6;
    private static final DhGroundDhCoverageAtlas atlas = new DhGroundDhCoverageAtlas();
    private static int[] rectangles = new int[0];
    private static IntBuffer upload;
    private static double anchorX = Double.NaN, anchorZ;
    private static final double HOLD = 40.0;
    private static int texture, maxSize;
    private static int storageWidth, storageHeight;
    private static boolean allocated;
    private static ClientLevel world;
    private static Vec3 pairedCamera;
    private static long pairedFrame, nearRevision, dhRevision;
    private static boolean pairedRequired, pairedReady;
    private static int pairedDistance;
    private static final boolean REUSE = !Boolean.getBoolean("radaraddon.disablePairedCoverage");

    static void invalidatePair() { pairedCamera = null; }
    private static String state = "not sampled", lastFailure;

    private DhGroundDhCoverageTexture() {}

    static void saveBinding(int[] saved) {
        saved[0] = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        saved[1] = org.lwjgl.opengl.GL.getCapabilities().OpenGL33 ? 1 : 0;
        for (int n = 0; n < 3; n++) {
            int unit = UNIT + n;
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
            saved[2 + n * 2] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            saved[3 + n * 2] = saved[1] != 0 ? GL30.glGetIntegeri(org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING, unit) : 0;
            if (saved[1] != 0) org.lwjgl.opengl.GL33.glBindSampler(unit, 0);
        }
    }

    static void restoreBinding(int[] saved) {
        for (int n = 2; n >= 0; n--) {
            int unit = UNIT + n, binding = saved[2 + n * 2];
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding);
            com.mojang.blaze3d.platform.GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(binding);
            if (saved[1] != 0) org.lwjgl.opengl.GL33.glBindSampler(unit, saved[3 + n * 2]);
        }
        GL13.glActiveTexture(saved[0]);
        com.mojang.blaze3d.platform.GlStateManager._activeTexture(saved[0]);
    }

    /** The fog disk shares far_mesh, but is background rather than owned terrain. */
    static boolean bindBackground(ShaderInstance shader) {
        shader.safeGetUniform("FarObject").set(0f);
        shader.safeGetUniform("FarDhCoverageLevels").set(0);
        shader.safeGetUniform("FarNearOrigin").set(0f, 0f, 0f);
        try {
            if (!allocated) {
                maxSize = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
                atlas.update(new int[0], 0, maxSize);
                upload();
            }
            // Even an unexecuted integer texture fetch needs a distinct sampler unit;
            // leaving this uniform at its initial zero conflicts with floating Sampler0.
            shader.setSampler("FarDhCoverage", texture);
            DhGroundObjectShadows.bind(shader);
            return true;
        } catch (RuntimeException ex) {
            unavailable(ex);
            return false;
        }
    }

    /** Only proven columns suppress terrain; unknown DH ownership is not a global blanking switch. */
    static boolean bind(ShaderInstance shader, Vec3 camera) {
        return bindPass(shader, camera, 0, false, false);
    }

    // Only the matching ground->water pair may share the prepared atlas and
    // draw list. Always bind the shader state, even when the atlas is unchanged.
    static boolean bindPass(ShaderInstance shader, Vec3 camera, long frame, boolean paired, boolean water) {
        shader.safeGetUniform("FarDhCoverageLevels").set(-1);
        ClientLevel current = Minecraft.getInstance().level;
        if (world != current) { invalidatePair(); atlas.invalidate(); anchorX = Double.NaN; world = current; }
        boolean same = REUSE && paired && water && camera != null && pairedCamera == camera && frame == pairedFrame;
        invalidatePair();
        long near = DhGroundNearCoverage.coverageRevision(), dh = DhGroundDhCoverage.observationRevision();
        int distance = Minecraft.getInstance().options.getEffectiveRenderDistance();
        boolean nearReady = DhGroundNearCoverage.sample(camera);
        // Success retires the small bitmap; unknown vanilla coverage holds only its finite near square.
        DhGroundNearCoverage.bind(shader, camera);
        boolean required = DhGroundMeshDh.ownershipRequired();
        // An unavailable observation is not coverage. In particular it must not
        // suppress all terrain outside the configured DH range on a server join.
        boolean dhReady = required && DhGroundDhCoverage.ready();
        try {
            if (same && allocated && near == nearRevision && dh == dhRevision && distance == pairedDistance
                    && pairedRequired == required && pairedReady == dhReady && nearReady) {
                bindAtlas(shader, camera, required);
                return true;
            }
            int dhCount = dhReady ? DhGroundDhCoverage.count() : 0;
            int nearCount = DhGroundNearCoverage.count();
            int objectCount = DhGroundObjectClient.prepareCoverage(camera, DhGroundDhCoverageAtlas.MAX_RECTANGLES - dhCount - nearCount);
            int count = dhCount + nearCount + objectCount;
            if (count > DhGroundDhCoverageAtlas.MAX_RECTANGLES) throw new IllegalStateException("DH ownership rectangle capacity: " + count);
            if (rectangles.length < count * 3)
                rectangles = new int[DhGroundDhCoverageAtlas.capacity(count, DhGroundDhCoverageAtlas.MAX_RECTANGLES) * 3];
            for (int i = 0; i < dhCount; i++) {
                rectangles[i * 3] = DhGroundDhCoverage.minX(i);
                rectangles[i * 3 + 1] = DhGroundDhCoverage.minZ(i);
                rectangles[i * 3 + 2] = DhGroundDhCoverage.width(i);
            }
            DhGroundNearCoverage.copyRectangles(rectangles, dhCount * 3);
            DhGroundObjectClient.copyCoverage(rectangles, (dhCount + nearCount) * 3);
            if (maxSize == 0) maxSize = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
            boolean changed = atlas.update(rectangles, count, maxSize, dhCount, nearCount, DhGroundObjectClient.fineCoverageCount(), DhGroundObjectCoarse.surfaceCoverage());
            if (!allocated || changed) upload();
            bindAtlas(shader, camera, required);
            DhGroundObjectClient.priorityCoverage(atlas, camera, required ? DhGroundDhRange.blocks() : 0f,
                    Minecraft.getInstance().options.getEffectiveRenderDistance());
            state = (dhReady ? dhCount + " DH rectangles" : required ? "DH ownership pending; no claimed coverage" : "DH rendering inactive") + "; "
                    + nearCount + " vanilla rectangles / " + objectCount + " uploaded object chunks / " + atlas.levels() + " shared atlas levels"
                    + (nearReady ? "" : "; local near hold: " + DhGroundNearCoverage.status());
            if (REUSE && paired && !water && nearReady && current != null) {
                pairedCamera = camera;
                pairedFrame = frame;
                nearRevision = near;
                dhRevision = dh;
                pairedDistance = distance;
                pairedRequired = required;
                pairedReady = dhReady;
            }
            lastFailure = null;
            return true;
        } catch (RuntimeException ex) {
            unavailable(ex);
            return false;
        }
    }

    private static void bindAtlas(ShaderInstance shader, Vec3 camera, boolean required) {
        int cx = (int) Math.floor(camera.x / 16.0), cz = (int) Math.floor(camera.z / 16.0);
        shader.setSampler("FarDhCoverage", texture);
        DhGroundObjectShadows.bind(shader);
        shader.safeGetUniform("FarDhCoverageCameraCell").set(cx, cz);
        shader.safeGetUniform("FarDhCoverageCameraFraction").set((float) (camera.x - cx * 16.0), (float) (camera.z - cz * 16.0));
        shader.safeGetUniform("FarDhCoverageLevels").set(atlas.levels());
        // Drag the outer ownership circle with a 40-block deadband. Never move
        // the lookup itself: chunk rectangles and depth remain frame-exact.
        double dx = camera.x - anchorX, dz = camera.z - anchorZ;
        double distance = Math.hypot(dx, dz);
        if (!required || !Double.isFinite(distance) || distance > 256) {
            anchorX = camera.x;
            anchorZ = camera.z;
        } else if (distance > HOLD) {
            anchorX = camera.x - dx * HOLD / distance;
            anchorZ = camera.z - dz * HOLD / distance;
        }
        shader.safeGetUniform("FarDhLag").set((float)(camera.x - anchorX), (float)(camera.z - anchorZ));
        shader.safeGetUniform("FarDhOwnershipRadius").set(required ? DhGroundDhRange.blocks() : 0f);
    }

    private static void unavailable(RuntimeException ex) {
        invalidatePair();
        DhGroundObjectClient.priorityCoverage(null, null, 0f, -1);
        atlas.invalidate();
        state = "DH ownership atlas unavailable; far terrain held: " + ex.getMessage();
        if (!state.equals(lastFailure)) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", state, ex);
        lastFailure = state;
    }

    private static void upload() {
        boolean reuse = allocated && storageWidth == atlas.width() && storageHeight == atlas.height();
        allocated = false;
        int count = atlas.width() * atlas.height() * 4;
        if (upload == null || upload.capacity() < count)
            upload = BufferUtils.createIntBuffer(DhGroundDhCoverageAtlas.capacity(count, DhGroundDhCoverageAtlas.MAX_TEXELS * 4));
        int stride = atlas.width() * 4, first = 0, end = count;
        upload.clear();
        if (reuse) {
            int[] pixels = atlas.pixels();
            while (first < end && upload.get(first) == pixels[first]) first++;
            if (first == end) { allocated = true; return; }
            while (end > first && upload.get(end - 1) == pixels[end - 1]) end--;
            first -= first % stride;
            end = ((end - 1) / stride + 1) * stride;
        }
        upload.position(first).put(atlas.pixels(), first, end - first);
        upload.limit(end).position(first);
        int oldTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int oldPbo = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int rowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH), skipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS), swap = GL11.glGetInteger(GL11.GL_UNPACK_SWAP_BYTES);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0); GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0); GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, 0);
            if (texture == 0) texture = GL11.glGenTextures();
            if (texture == 0) throw new IllegalStateException("DH ownership texture allocation failed");
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (reuse) {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, first / stride, atlas.width(), (end - first) / stride,
                        GL30.GL_RGBA_INTEGER, GL11.GL_INT, upload);
            } else {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32I, atlas.width(), atlas.height(), 0,
                        GL30.GL_RGBA_INTEGER, GL11.GL_INT, upload);
            }
            int error = GL11.glGetError();
            if (error != GL11.GL_NO_ERROR) throw new IllegalStateException("GL error during DH ownership upload: " + error);
            storageWidth = atlas.width();
            storageHeight = atlas.height();
            allocated = true;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, rowLength); GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, skipPixels); GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, swap);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, oldPbo);
        }
    }

    static void reset() { invalidatePair(); world = null; atlas.invalidate(); state = "reset"; }
    static String status() { return state; }
}

