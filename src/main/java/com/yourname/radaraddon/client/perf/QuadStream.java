package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL45.*;

/** Context-local, render-thread-only vertex stream. Fence only at page boundaries. */
public final class QuadStream implements AutoCloseable {
    private static final int PAGES = StreamPages.COUNT;
    private final StreamPages pages = new StreamPages();
    private long copyNs;
    private boolean avoided;

    int page() { return page; }
    int parkedMask() { return pages.mask(); }
    long copyNs() { return copyNs; }
    boolean avoided() { return avoided; }
    private final long[] fences = new long[PAGES];
    private final int pageSize;
    private final int buffer;
    private final ByteBuffer mapped;
    private int page, cursor;
    private boolean blocked;

    public QuadStream(int pageSize) {
        this.pageSize = pageSize;
        int flags = GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;
        buffer = glCreateBuffers();
        glNamedBufferStorage(buffer, (long) pageSize * PAGES, flags);
        mapped = glGetNamedBufferParameteri(buffer, GL_BUFFER_SIZE) == pageSize * PAGES
                ? glMapNamedBufferRange(buffer, 0, (long) pageSize * PAGES, flags) : null;
        blocked = mapped == null;
    }

    boolean mapped() { return mapped != null; }

    public int buffer() { return buffer; }

    /** Caller must issue a draw before reserving the next range. Never wait on a busy GPU. */
    public int append(ByteBuffer data, int stride) {
        avoided = false;
        int size = data.remaining();
        if (blocked || !data.isDirect() || stride <= 0 || size <= 0 || size > pageSize || size % (4*stride) != 0) return -1;
        int align = 4*stride;
        int offset = ((cursor + align-1)/align)*align;
        long now = System.nanoTime();
        avoided = pages.parked(page, now);
        if (avoided || offset + size > (page+1)*pageSize) {
            if (size > pageSize - align + 1) return -1;
            int next = -1;
            for (int step = 1; step < PAGES; step++) {
                int candidate = (page + step) % PAGES;
                if (pages.parked(candidate, now)) {
                    avoided = true;
                    continue;
                }
                long fence = fences[candidate];
                if (fence != 0) {
                    int status = glClientWaitSync(fence, 0, 0L);
                    if (status == GL_WAIT_FAILED) { blocked = true; return -1; }
                    if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) continue;
                    glDeleteSync(fence);
                    fences[candidate] = 0;
                }
                next = candidate;
                break;
            }
            if (next < 0) return -1;
            fences[page] = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (fences[page] == 0) { blocked = true; return -1; }
            page = next;
            offset = ((page*pageSize + align-1)/align)*align;
        }
        long begin = System.nanoTime();
        MemoryUtil.memCopy(MemoryUtil.memAddress(data), MemoryUtil.memAddress(mapped)+offset, size);
        long end = System.nanoTime();
        copyNs = end - begin;
        pages.record(page, size, begin, end);
        cursor = offset + size;
        return offset/stride;
    }

    /** Rebase only between complete quads. Leave 0xffff unused for primitive restart. */
    public static void draw(int base, int vertices) {
        while (vertices > 0) {
            int n = Math.min(vertices, 65532);
            glDrawElementsBaseVertex(GL_TRIANGLES, n/4*6, GL_UNSIGNED_SHORT, 0L, base);
            base += n;
            vertices -= n;
        }
    }

    @Override public void close() {
        for (long f : fences) if (f != 0) glDeleteSync(f);
        if (mapped != null) glUnmapNamedBuffer(buffer);
        glDeleteBuffers(buffer);
    }
}
