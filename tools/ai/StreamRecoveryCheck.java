package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;

public final class StreamRecoveryCheck {
    static void park(StreamPages pages, int n, long now) {
        for (int i = 0; i < n; i++)
            for (int pass = 0; pass < 3; pass++)
                pages.record(i, 65536, now - 1_000_000, now);
    }

    public static void main(String[] args) throws Exception {
        StreamPages pages = new StreamPages();
        long t = -400_000_000L;
        park(pages, 2, t);
        assert pages.probe(2, t + 1_000_000_000L) == -1;
        park(pages, 4, t);
        assert pages.mask() == 15;
        assert pages.probe(0, t + 249_999_999L) == -1;
        for (int i = 1; i <= 3; i++) {
            long now = t + i * 250_000_000L;
            assert pages.probe(0, now) == i;
            assert pages.probe(0, now) == -1;
        }
        pages.record(1, 65536, 0, 5000);
        pages.record(2, 65536, 0, 5000);
        assert pages.mask() == 9 && pages.probe(2, t + 2_000_000_000L) == -1;
        assert !pages.parked(0, t + 30_000_000_000L);
        if (!glfwInit()) throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(32, 32, "stream recovery", 0, 0);
        glfwMakeContextCurrent(window);
        org.lwjgl.opengl.GL.createCapabilities();
        System.out.println(glGetString(GL_RENDERER));
        // Simulate four slow bulk pages on the real mapped GL buffer.
        for (int pageSize : new int[]{2 << 20, 4 << 20, 8 << 20}) try (var stream = new QuadStream(pageSize)) {
            var field = QuadStream.class.getDeclaredField("large");
            field.setAccessible(true);
            var large = (QuadStreamRange)field.get(stream);
            ByteBuffer data = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
            ByteBuffer copy = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
            assert stream.append(data, 16) == 0;
            park(large.pages, 4, System.nanoTime());
            assert stream.append(data, 16) < 0 && !stream.failed();
            for (int i = 0; i < 320; i++) {
                int stride = 16 + (i % 6) * 4;
                int size = (32767 / (4 * stride)) * (4 * stride);
                data.clear().limit(size).putInt(0, i).putInt(size - 4, ~i);
                int base = stream.append(data, stride);
                // The hidden window has no swap to flush pending GPU commands.
                if (base < 0) {
                    assert !stream.failed() && !stream.avoided();
                    glFinish();
                    base = stream.append(data, stride);
                }
                assert base % 4 == 0 && base * stride >= pageSize * 4 : base;
                assert base * stride + size <= pageSize * 4 + pageSize / 4;
                copy.clear().limit(size);
                glGetNamedBufferSubData(stream.buffer(), (long)base * stride, copy);
                assert copy.equals(data) && glGetError() == GL_NO_ERROR;
            }
            data.clear();
            // Advance the test deadlines without sleeping or changing any production clocks.
            large.cooling = false;
            var deadline = StreamPages.class.getDeclaredField("probeAfter");
            deadline.setAccessible(true);
            deadline.setLong(large.pages, System.nanoTime() - 1);
            int base = stream.append(data, 16);
            assert base > 0 && base * 16 + data.remaining() <= pageSize * 4 && stream.probed();
            copy.clear();
            glGetNamedBufferSubData(stream.buffer(), (long)base * 16, copy);
            assert copy.equals(data) && glGetError() == GL_NO_ERROR;
        }
        glfwDestroyWindow(window);
        glfwTerminate();
        System.out.println("PASS pressure, bounded retries, 960 isolated readbacks and bulk recovery");
    }
}
