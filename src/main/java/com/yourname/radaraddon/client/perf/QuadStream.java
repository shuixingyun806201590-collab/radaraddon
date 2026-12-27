package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL45.*;

/** Context-local, render-thread-only vertex stream. Fence only at page boundaries. */
public final class QuadStream implements AutoCloseable {
    private static final int PAGES = StreamPages.COUNT;
    static final int SMALL_LIMIT = 32 << 10;
    private final int buffer;
    private final ByteBuffer mapped;
    private final QuadStreamRange large, small;
    private QuadStreamRange last;

    int drainFences() {
        int count = large.fenceCount + small.fenceCount;
        large.fenceCount = small.fenceCount = 0;
        return count;
    }

    int page() { return last.page; }
    int parkedMask() { return large.pages.mask(); }
    long copyNs() { return last.copyNs; }
    boolean avoided() { return last.avoided; }
    boolean probed() { return last.probed; }
    boolean failed() { return last.blocked; }
    boolean smallBatch() { return last == small; }

    public QuadStream(int pageSize) {
        // Keep the same VAO and absolute base vertices. A separate small range
        // costs 1 to 4 MiB and can rotate even if every bulk page is parked.
        int smallSize = Math.max(SMALL_LIMIT, pageSize / 8);
        int boundary = pageSize * PAGES;
        int capacity = boundary + smallSize * PAGES;
        int flags = GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;
        buffer = glCreateBuffers();
        glNamedBufferStorage(buffer, capacity, flags);
        mapped = glGetNamedBufferParameteri(buffer, GL_BUFFER_SIZE) == capacity
                ? glMapNamedBufferRange(buffer, 0, capacity, flags) : null;
        large = new QuadStreamRange(0, pageSize);
        small = new QuadStreamRange(boundary, smallSize);
        last = large;
    }

    boolean mapped() { return mapped != null; }
    public int buffer() { return buffer; }

    /** Caller must issue a draw before reserving the next range. */
    public int append(ByteBuffer data, int stride) {
        return append(data, stride, null, false);
    }

    // A sorted batch must reserve vertices and indices together. Crossing a
    // page between copies could fence off vertices before their draw is issued.
    int append(ByteBuffer data, int stride, ByteBuffer indices, boolean triangles) {
        if (triangles && indices != null) return -1;
        if (indices != null && (!indices.isDirect() || !indices.hasRemaining())) return -1;
        long total = (long)data.remaining() + (indices == null ? 0 : indices.remaining());
        if (total > large.pageSize) return -1;
        int group = triangles ? 3 : 4;
        last = total < SMALL_LIMIT ? small : large;
        int base = last.append(mapped, data, stride, indices, group, (int)total);
        // A dense UI burst can fill the small ring before the window swaps.
        // Borrow space only while bulk still has a usable pair. No duplicate writes.
        if (base < 0 && last == small && !small.blocked && mapped != null && data.isDirect()
                && data.hasRemaining() && stride > 0 && Integer.bitCount(large.pages.mask()) < 3) {
            last = large;
            base = large.append(mapped, data, stride, indices, group, (int)total);
        }
        return base;
    }

    static void drawSorted(int base, int vertices, int stride, int indexType) {
        long offset = ((long)base + vertices) * stride;
        glDrawElementsBaseVertex(GL_TRIANGLES, vertices/4*6, indexType, offset, base);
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
        large.deleteFences();
        small.deleteFences();
        if (mapped != null) glUnmapNamedBuffer(buffer);
        glDeleteBuffers(buffer);
    }
}

/** Independent cursor and GPU completion tracking for one part of the mapped buffer. */
final class QuadStreamRange {
    final StreamPages pages = new StreamPages();
    final long[] fences = new long[StreamPages.COUNT];
    final int start, pageSize;
    int page, cursor;
    // A retired page cannot be reused until the cohort has its fence and it
    // signals. Four pages normally form two alternating half-rings.
    int pending, fenceCount;
    long copyNs, retryAt;
    boolean avoided, probed, blocked, cooling;

    QuadStreamRange(int start, int pageSize) {
        this.start = cursor = start;
        this.pageSize = pageSize;
    }

    private boolean seal() {
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0) { blocked = true; return false; }
        fenceCount++;
        for (int i = 0; i < fences.length; i++)
            if ((pending & (1 << i)) != 0) fences[i] = fence;
        pending = 0;
        return true;
    }

    private void release(long fence) {
        glDeleteSync(fence);
        for (int i = 0; i < fences.length; i++)
            if (fences[i] == fence) fences[i] = 0;
    }

    private boolean writable(int candidate) {
        if ((pending & (1 << candidate)) != 0) return false;
        long fence = fences[candidate];
        if (fence == 0) return true;
        int status = glClientWaitSync(fence, 0, 0L);
        if (status == GL_TIMEOUT_EXPIRED) FrameStalls.timeout();
        if (status == GL_WAIT_FAILED) blocked = true;
        if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) return false;
        release(fence);
        return true;
    }

    int append(ByteBuffer mapped, ByteBuffer data, int stride, ByteBuffer indices, int group, int size) {
        avoided = probed = false;
        if (blocked || mapped == null || !data.isDirect() || stride <= 0 || stride > pageSize / 4
                || !data.hasRemaining() || size > pageSize || data.remaining() % (group*stride) != 0) return -1;
        int align = 4*stride;
        int offset = ((cursor + align-1)/align)*align;
        long now = System.nanoTime();
        avoided = pages.parked(page, now);
        if (avoided || offset + size > start + (page+1)*pageSize) {
            if (size > pageSize - align + 1 || (cooling && now - retryAt < 0)) return -1;
            int next = -1;
            for (int step = 1; step < fences.length; step++) {
                int candidate = (page + step) % fences.length;
                if (pages.parked(candidate, now)) {
                    avoided = true;
                    continue;
                }
                if (writable(candidate)) {
                    next = candidate;
                    break;
                }
                if (blocked) return -1;
            }
            if (next < 0 && avoided) {
                int probe = pages.probe(page, now);
                if (probe >= 0 && writable(probe)) {
                    next = probe;
                    probed = true;
                }
            }
            if (blocked) return -1;
            if (next < 0) {
                // When parked pages leave fewer than two usable pairs,
                // submit a partial cohort before falling back. Never spin.
                if (pending != 0 && !seal()) return -1;
                // A short stall affects only this range. Do not erase throughput history.
                cooling = avoided && Integer.bitCount(pages.mask()) >= 3;
                retryAt = now + 1_000_000L;
                return -1;
            }
            cooling = false;
            pending |= 1 << page;
            if ((Integer.bitCount(pending) >= fences.length / 2 || pages.mask() != 0) && !seal())
                return -1;
            page = next;
            offset = ((start + page*pageSize + align-1)/align)*align;
        }
        long begin = System.nanoTime();
        long dest = MemoryUtil.memAddress(mapped)+offset;
        MemoryUtil.memCopy(MemoryUtil.memAddress(data), dest, data.remaining());
        if (indices != null)
            MemoryUtil.memCopy(MemoryUtil.memAddress(indices), dest + data.remaining(), indices.remaining());
        long end = System.nanoTime();
        copyNs = end - begin;
        pages.record(page, size, begin, end);
        cursor = offset + size;
        return offset/stride;
    }

    void deleteFences() {
        for (long fence : fences) if (fence != 0) release(fence);
    }
}
