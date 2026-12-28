package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import static org.lwjgl.opengl.GL44C.*;

/**
 * Client render thread only. Dirty atlas rows are small but using client memory
 * can still drain the GL queue. Keep three disjoint coherent unpack ranges,
 * with one fence per batch, never one per rectangle. Busy/unsupported paths
 * fall back to the existing upload immediately, never wait for a range.
 */
final class DhGroundColourStream {
    private static final int SLOTS = 3, STRIDE = 128 * 1024;
    private static final boolean ENABLED = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
            && !Boolean.getBoolean("radaraddon.dh.directAtlas");
    private static final long[] fences = new long[SLOTS];
    private static GLCapabilities owner;
    private static ByteBuffer mapped;
    private static int buffer, next, slot, offset, end;
    private static int unpack, alignment, rowLength, skipRows, skipPixels;
    private static boolean disabled, streaming, changed;
    private DhGroundColourStream() {}

    private static void forget() {
        mapped = null;
        buffer = next = 0;
        disabled = false;
        java.util.Arrays.fill(fences, 0);
    }

    // Texture creation also uses a null CPU pointer, which is offset zero
    // if a previous pass left a pixel transfer buffer bound.
    static int detachUnpack() {
        int binding = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (binding != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        return binding;
    }

    static void restoreUnpack(int binding) {
        if (binding != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, binding);
    }

    static void begin() {
        streaming = changed = false;
        GLCapabilities context = GL.getCapabilities();
        if (owner != context) {
            // Old GL names do not belong to this context.
            forget();
            owner = context;
        }
        unpack = detachUnpack();
        // Even the client-memory fallback must not interpret a CPU pointer as
        // an offset into somebody else's PBO.
        alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        rowLength = glGetInteger(GL_UNPACK_ROW_LENGTH);
        skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        changed = true;
        if (!ENABLED || disabled || !context.OpenGL44) return;
        slot = next;
        long fence = fences[slot];
        if (fence != 0) {
            int done = glClientWaitSync(fence, 0, 0L);
            if (done != GL_ALREADY_SIGNALED && done != GL_CONDITION_SATISFIED) {
                if (done == GL_WAIT_FAILED) disabled = true;
                return;
            }
            glDeleteSync(fence);
            fences[slot] = 0;
        }
        if (buffer == 0) {
            buffer = glGenBuffers();
            if (buffer == 0) { disabled = true; return; }
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
            int flags = GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;
            glBufferStorage(GL_PIXEL_UNPACK_BUFFER, (long)STRIDE * SLOTS, flags);
            mapped = glMapBufferRange(GL_PIXEL_UNPACK_BUFFER, 0, STRIDE * SLOTS, flags);
            if (mapped == null) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                glDeleteBuffers(buffer);
                buffer = 0;
                disabled = true;
                return;
            }
            mapped.order(ByteOrder.nativeOrder());
        } else {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
        }
        offset = slot * STRIDE;
        end = offset + STRIDE;
        if (rowLength != 0) glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        if (skipRows != 0) glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
        if (skipPixels != 0) glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
        if (alignment != 4) glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        streaming = true;
    }

    static boolean active() { return streaming; }

    static boolean put(NativeImage source, int x, int y, int width, int height) {
        if (!streaming) return false;
        int length = width * height * 4;
        if (length > end - offset) {
            seal();
            return false;
        }
        int first = offset;
        for (int row = y; row < y + height; row++)
            for (int col = x; col < x + width; col++, offset += 4)
                mapped.putInt(offset, source.getPixelRGBA(col, row));
        glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height, GL_RGBA, GL_UNSIGNED_BYTE, (long)first);
        return true;
    }

    private static void seal() {
        streaming = false;
        if (offset > slot * STRIDE) {
            fences[slot] = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (fences[slot] == 0) disabled = true;
            next = (slot + 1) % SLOTS;
        }
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
    }

    static void finish() {
        if (!changed) return;
        try {
            if (streaming) seal();
        } finally {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            changed = false;
        }
    }

    static void clear() {
        if (buffer != 0 && owner == GL.getCapabilities()) {
            for (long f : fences) if (f != 0) glDeleteSync(f);
            // GL defers buffer destruction until previously submitted transfers retire.
            glDeleteBuffers(buffer);
        }
        forget();
        owner = null;
    }
}
