package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartType;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/**
 * 部件网格缓存（PL-008 A3，纯 Java，渲染线程独占）：键 = 类型 + 尺寸 + LOD + 通电 + 同步状态（内容相等），
 * 值 = 部件局部坐标的打包顶点。命中时只回放顶点（无三角函数、无分配），状态变了（拧旋钮）才重建那一个。
 * LRU 上限 {@link #MAX}，按 400 顶点 × 11 float 估最坏约 4.5 MB。读档 / 资源重载无需清（几何与贴图图集无关）。
 */
public final class ConsolePartMeshCache {

    public static final int MAX = 256;
    private static final int STRIDE = 11;

    private record Key(ConsolePartType type, int w, int h, int detail, boolean powered, CompoundTag state) {}

    private static final Map<Key, float[]> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, float[]> e) {
            return size() > MAX;
        }
    };
    private static int hits, misses;

    private ConsolePartMeshCache() {}

    public static void draw(ConsolePart part, int detail, boolean powered, ConsoleMeshSink out) {
        draw(part.type, part.w, part.h, part.state, detail, powered, out);
    }

    public static void draw(ConsolePartType t, int w, int h, CompoundTag state, int detail, boolean powered, ConsoleMeshSink out) {
        Key probe = new Key(t, w, h, detail, powered, state);
        float[] v = CACHE.get(probe);
        if (v == null) {
            misses++;
            Pack pack = new Pack();
            ConsolePartMesh.build(t, w, h, state, detail, powered, new ConsoleMesh(pack));
            v = pack.toArray();
            CACHE.put(new Key(t, w, h, detail, powered, state.copy()), v);
        } else {
            hits++;
        }
        for (int i = 0; i < v.length; i += STRIDE) {
            out.vertex((int) v[i], v[i + 1], v[i + 2], v[i + 3], v[i + 4], v[i + 5], v[i + 6], v[i + 7], v[i + 8],
                    Float.floatToRawIntBits(v[i + 9]), v[i + 10] != 0f);
        }
    }

    public static int size() {
        return CACHE.size();
    }

    public static int hits() {
        return hits;
    }

    public static int misses() {
        return misses;
    }

    public static void clear() {
        CACHE.clear();
        hits = 0;
        misses = 0;
    }

    private static final class Pack implements ConsoleMeshSink {
        private float[] a = new float[STRIDE * 64];
        private int n;

        @Override
        public void vertex(int sprite, float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb, boolean glow) {
            if (n + STRIDE > a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = sprite;
            a[n++] = x;
            a[n++] = y;
            a[n++] = z;
            a[n++] = u;
            a[n++] = v;
            a[n++] = nx;
            a[n++] = ny;
            a[n++] = nz;
            a[n++] = Float.intBitsToFloat(argb);
            a[n++] = glow ? 1f : 0f;
        }

        float[] toArray() {
            return java.util.Arrays.copyOf(a, n);
        }
    }
}
