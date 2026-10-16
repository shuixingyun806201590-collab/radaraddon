package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintShipClassify;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * AI 示意图 3D 网格。copycat 保留形状 BlockState，材质 Map（含多状态部件键）供客户端注入。
 */
public final class AiSchematicMesh {

    /** 网络/解码安全上限（不再做外表面裁剪或抽稀）。 */
    public static final int MAX_BLOCKS = 500_000;
    /** 解码上限：每块 3×short + VarInt 调色板号（≤3 字节）+ 弱点位图 + 调色板/材质余量 */
    private static final int MAX_PLAIN_BYTES = MAX_BLOCKS * 9 + ((MAX_BLOCKS + 7) >> 3) + 8 * 1024 * 1024;
    /** zlib 理论最大压缩比约 1032:1，声明的明文长度超过它必为伪造 */
    private static final long MAX_DEFLATE_RATIO = 1032L;

    private record Cell(int x, int y, int z, BlockState shape, Map<String, BlockState> materials, boolean weak) {}

    private record PalKey(BlockState shape, Map<String, BlockState> materials) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PalKey k)) return false;
            return Objects.equals(shape, k.shape) && Objects.equals(materials, k.materials);
        }

        @Override
        public int hashCode() {
            return Objects.hash(shape, materials);
        }
    }

    /** 形状（含 copycat 半砖/斜角） */
    public final BlockState[] palette;
    /** 与 palette 平行：部件键 → 伪装材质；非 copycat 为空 Map */
    public final Map<String, BlockState>[] materialMaps;
    public final short[] x;
    public final short[] y;
    public final short[] z;
    public final short[] pid;
    /** 与单元格平行：危重/配重弱点标记（服务端写入，客户端透视用） */
    public final boolean[] weak;
    public final int sizeX, sizeY, sizeZ;
    public final float cx, cy, cz;

    @SuppressWarnings("unchecked")
    public AiSchematicMesh(BlockState[] palette, Map<String, BlockState>[] materialMaps,
                           short[] x, short[] y, short[] z, short[] pid, boolean[] weak,
                           int sizeX, int sizeY, int sizeZ, float cx, float cy, float cz) {
        this.palette = palette;
        int n = palette == null ? 0 : palette.length;
        if (materialMaps == null) {
            this.materialMaps = new Map[n];
            for (int i = 0; i < n; i++) this.materialMaps[i] = Collections.emptyMap();
        } else {
            this.materialMaps = materialMaps;
        }
        this.x = x;
        this.y = y;
        this.z = z;
        this.pid = pid;
        int cn = x == null ? 0 : x.length;
        if (weak == null || weak.length != cn) {
            this.weak = new boolean[cn];
            if (weak != null) {
                System.arraycopy(weak, 0, this.weak, 0, Math.min(weak.length, cn));
            }
        } else {
            this.weak = weak;
        }
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
    }

    public boolean isWeak(int cellIndex) {
        return weak != null && cellIndex >= 0 && cellIndex < weak.length && weak[cellIndex];
    }

    public int count() {
        return x == null ? 0 : x.length;
    }

    public boolean isEmpty() {
        return count() == 0 || palette == null || palette.length == 0;
    }

    public Map<String, BlockState> materialMapAt(int paletteIndex) {
        if (materialMaps == null || paletteIndex < 0 || paletteIndex >= materialMaps.length) {
            return Collections.emptyMap();
        }
        Map<String, BlockState> m = materialMaps[paletteIndex];
        return m == null ? Collections.emptyMap() : m;
    }

    /** 主材质（2D/兼容）。 */
    public BlockState materialAt(int paletteIndex) {
        Map<String, BlockState> m = materialMapAt(paletteIndex);
        if (m.isEmpty()) return null;
        BlockState primary = m.get("material");
        if (primary != null && !primary.isAir()) return primary;
        for (BlockState st : m.values()) {
            if (st != null && !st.isAir()) return st;
        }
        return null;
    }

    public static AiSchematicMesh fromBlueprint(AircraftBlueprint bp) {
        if (bp == null || bp.blocks.isEmpty()) {
            return empty();
        }
        Direction nose = bp.nose == null ? Direction.SOUTH : bp.nose;
        Rotation yawRot = noseToRotation(nose);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        List<Cell> cells = new ArrayList<>(bp.blocks.size());
        Map<Long, Integer> at = new HashMap<>(Math.max(16, bp.blocks.size() * 2));

        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            if (e.state() == null || e.state().isAir()) continue;
            int[] o = orient(e.x(), e.y(), e.z(), nose);
            long key = pack(o[0], o[1], o[2]);
            BlockState shape = safeRotate(e.state(), yawRot);
            Map<String, BlockState> mats = rotateMaterials(resolveMaterials(e), yawRot);
            Integer old = at.get(key);
            boolean weak = isWeakCell(shape, mats);
            if (old != null) {
                Cell prev = cells.get(old);
                cells.set(old, new Cell(o[0], o[1], o[2], shape, mats, prev.weak() || weak));
                continue;
            }
            at.put(key, cells.size());
            cells.add(new Cell(o[0], o[1], o[2], shape, mats, weak));
            minX = Math.min(minX, o[0]);
            minY = Math.min(minY, o[1]);
            minZ = Math.min(minZ, o[2]);
            maxX = Math.max(maxX, o[0]);
            maxY = Math.max(maxY, o[1]);
            maxZ = Math.max(maxZ, o[2]);
        }
        if (cells.isEmpty()) return empty();

        // 完整船体：不再外表面裁剪 / 抽稀（大船宁可卡也不缺块）
        return buildMesh(cells, minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean isWeakCell(BlockState shape, Map<String, BlockState> mats) {
        if (BlueprintShipClassify.isWeaknessBlock(shape)) return true;
        if (mats == null || mats.isEmpty()) return false;
        for (BlockState m : mats.values()) {
            if (BlueprintShipClassify.isWeaknessBlock(m)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static AiSchematicMesh buildMesh(List<Cell> keep, int minX, int minY, int minZ,
                                             int maxX, int maxY, int maxZ) {
        Map<PalKey, Integer> palIndex = new HashMap<>();
        List<BlockState> shapes = new ArrayList<>();
        List<Map<String, BlockState>> mats = new ArrayList<>();
        int n = keep.size();
        short[] xs = new short[n];
        short[] ys = new short[n];
        short[] zs = new short[n];
        short[] pids = new short[n];
        boolean[] weaks = new boolean[n];
        long sumX = 0, sumY = 0, sumZ = 0;
        for (int i = 0; i < n; i++) {
            Cell c = keep.get(i);
            int rx = c.x - minX;
            int ry = c.y - minY;
            int rz = c.z - minZ;
            xs[i] = (short) rx;
            ys[i] = (short) ry;
            zs[i] = (short) rz;
            weaks[i] = c.weak();
            Map<String, BlockState> mm = c.materials == null ? Collections.emptyMap() : c.materials;
            PalKey pk = new PalKey(c.shape, mm);
            Integer pi = palIndex.get(pk);
            if (pi == null) {
                pi = shapes.size();
                palIndex.put(pk, pi);
                shapes.add(c.shape);
                mats.add(mm);
            }
            pids[i] = (short) (pi & 0xFFFF);
            sumX += rx;
            sumY += ry;
            sumZ += rz;
        }
        int sx = Math.max(1, maxX - minX + 1);
        int sy = Math.max(1, maxY - minY + 1);
        int sz = Math.max(1, maxZ - minZ + 1);
        float cx = n == 0 ? 0.5f : sumX / (float) n + 0.5f;
        float cy = n == 0 ? 0.5f : sumY / (float) n + 0.5f;
        float cz = n == 0 ? 0.5f : sumZ / (float) n + 0.5f;
        return new AiSchematicMesh(
                shapes.toArray(new BlockState[0]),
                mats.toArray(new Map[0]),
                xs, ys, zs, pids, weaks, sx, sy, sz, cx, cy, cz);
    }

    @SuppressWarnings("unchecked")
    public static AiSchematicMesh empty() {
        return new AiSchematicMesh(
                new BlockState[0], new Map[0],
                new short[0], new short[0], new short[0], new short[0], new boolean[0],
                1, 1, 1, 0.5f, 0.5f, 0.5f);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(!isEmpty());
        if (isEmpty()) return;
        FriendlyByteBuf raw = new FriendlyByteBuf(Unpooled.buffer());
        raw.writeVarInt(palette.length);
        for (int i = 0; i < palette.length; i++) {
            BlockState st = palette[i];
            raw.writeNbt(NbtUtils.writeBlockState(st == null ? Blocks.STONE.defaultBlockState() : st));
            Map<String, BlockState> mm = materialMapAt(i);
            raw.writeVarInt(mm.size());
            for (Map.Entry<String, BlockState> e : mm.entrySet()) {
                raw.writeUtf(e.getKey() == null ? "" : e.getKey(), 64);
                raw.writeNbt(NbtUtils.writeBlockState(
                        e.getValue() == null ? Blocks.STONE.defaultBlockState() : e.getValue()));
            }
        }
        raw.writeVarInt(x.length);
        for (int i = 0; i < x.length; i++) {
            raw.writeShort(x[i]);
            raw.writeShort(y[i]);
            raw.writeShort(z[i]);
            raw.writeVarInt(pid[i] & 0xFFFF);
        }
        // 弱点 bitset
        int bytes = (x.length + 7) >> 3;
        byte[] bits = new byte[bytes];
        for (int i = 0; i < x.length; i++) {
            if (isWeak(i)) bits[i >> 3] |= (byte) (1 << (i & 7));
        }
        raw.writeVarInt(bytes);
        raw.writeBytes(bits);
        raw.writeVarInt(sizeX);
        raw.writeVarInt(sizeY);
        raw.writeVarInt(sizeZ);
        raw.writeFloat(cx);
        raw.writeFloat(cy);
        raw.writeFloat(cz);
        byte[] plain = new byte[raw.readableBytes()];
        raw.readBytes(plain);
        byte[] packed = deflate(plain);
        buf.writeVarInt(plain.length);
        buf.writeVarInt(packed.length);
        buf.writeBytes(packed);
    }

    @SuppressWarnings("unchecked")
    public static AiSchematicMesh read(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) return empty();
        int plainLen = buf.readVarInt();
        int packedLen = buf.readVarInt();
        if (plainLen < 0 || plainLen > MAX_PLAIN_BYTES || packedLen < 0 || packedLen > buf.readableBytes()
                || (long) plainLen > (long) packedLen * MAX_DEFLATE_RATIO + 1024L) {
            return empty();
        }
        byte[] packed = new byte[packedLen];
        buf.readBytes(packed);
        byte[] plain = inflate(packed, plainLen);
        if (plain == null) return empty();
        FriendlyByteBuf raw = new FriendlyByteBuf(Unpooled.wrappedBuffer(plain));
        try {
            int pn = raw.readVarInt();
            if (pn < 0 || pn > 4096) return empty();
            BlockState[] pal = new BlockState[pn];
            Map<String, BlockState>[] mats = new Map[pn];
            for (int i = 0; i < pn; i++) {
                pal[i] = readState(raw.readNbt());
                int mc = raw.readVarInt();
                if (mc < 0 || mc > 64) return empty();
                if (mc == 0) {
                    mats[i] = Collections.emptyMap();
                } else {
                    Map<String, BlockState> mm = new LinkedHashMap<>(mc * 2);
                    for (int j = 0; j < mc; j++) {
                        String key = raw.readUtf(64);
                        BlockState mat = readState(raw.readNbt());
                        if (key != null && !key.isEmpty() && mat != null && !mat.isAir()) {
                            mm.put(key, mat);
                        }
                    }
                    mats[i] = mm.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(mm);
                }
            }
            int n = raw.readVarInt();
            if (n < 0 || n > MAX_BLOCKS) return empty();
            short[] xs = new short[n];
            short[] ys = new short[n];
            short[] zs = new short[n];
            short[] pids = new short[n];
            for (int i = 0; i < n; i++) {
                xs[i] = raw.readShort();
                ys[i] = raw.readShort();
                zs[i] = raw.readShort();
                int p = raw.readVarInt();
                pids[i] = (short) Math.max(0, Math.min(pn - 1, p));
            }
            boolean[] weaks = new boolean[n];
            int bytes = raw.readVarInt();
            if (bytes < 0 || bytes > ((n + 7) >> 3) + 64) return empty();
            byte[] bits = new byte[Math.max(0, bytes)];
            if (bytes > 0) raw.readBytes(bits);
            for (int i = 0; i < n && (i >> 3) < bits.length; i++) {
                weaks[i] = (bits[i >> 3] & (1 << (i & 7))) != 0;
            }
            // 兜底：bitset 全空时按 palette / 材质再扫一遍
            boolean any = false;
            for (boolean w : weaks) {
                if (w) { any = true; break; }
            }
            if (!any && n > 0) {
                for (int i = 0; i < n; i++) {
                    int p = pids[i] & 0xFFFF;
                    if (p >= pal.length) continue;
                    weaks[i] = BlueprintShipClassify.isWeaknessBlock(pal[p]);
                    if (!weaks[i] && mats != null && p < mats.length && mats[p] != null) {
                        for (BlockState m : mats[p].values()) {
                            if (BlueprintShipClassify.isWeaknessBlock(m)) {
                                weaks[i] = true;
                                break;
                            }
                        }
                    }
                }
            }
            int sx = Math.max(1, raw.readVarInt());
            int sy = Math.max(1, raw.readVarInt());
            int sz = Math.max(1, raw.readVarInt());
            float cx = raw.readFloat();
            float cy = raw.readFloat();
            float cz = raw.readFloat();
            return new AiSchematicMesh(pal, mats, xs, ys, zs, pids, weaks, sx, sy, sz, cx, cy, cz);
        } catch (Exception e) {
            return empty();
        }
    }

    private static BlockState readState(CompoundTag tag) {
        BlockState st = Blocks.STONE.defaultBlockState();
        if (tag == null) return st;
        try {
            st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
            if (st == null || st.isAir()) st = Blocks.STONE.defaultBlockState();
        } catch (Exception ignored) {
            st = Blocks.STONE.defaultBlockState();
        }
        return st;
    }

    private static byte[] deflate(byte[] data) {
        Deflater def = new Deflater(Deflater.BEST_SPEED);
        def.setInput(data);
        def.finish();
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.min(65536, data.length / 2 + 64));
        byte[] chunk = new byte[4096];
        while (!def.finished()) {
            int n = def.deflate(chunk);
            if (n > 0) bos.write(chunk, 0, n);
            else break;
        }
        def.end();
        return bos.toByteArray();
    }

    private static byte[] inflate(byte[] packed, int expectLen) {
        try {
            Inflater inf = new Inflater();
            inf.setInput(packed);
            byte[] out = new byte[expectLen];
            int n = inf.inflate(out);
            inf.end();
            if (n != expectLen) return null;
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static Map<String, BlockState> resolveMaterials(AircraftBlueprint.BlockEntry e) {
        if (e.state() == null || e.state().isAir() || e.beTag() == null) {
            return Collections.emptyMap();
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(e.state().getBlock());
        if (id == null) return Collections.emptyMap();
        String path = id.getPath().toLowerCase(java.util.Locale.ROOT);
        boolean copycat = id.getNamespace().equals("copycats")
                || id.getNamespace().equals("copycatsplus")
                || path.contains("copycat");
        if (!copycat) return Collections.emptyMap();

        Map<String, BlockState> out = new LinkedHashMap<>(
                com.yourname.radaraddon.blueprint.CopycatMaterialNbt.parse(e.beTag()));
        return out.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(out);
    }

    private static Map<String, BlockState> rotateMaterials(Map<String, BlockState> src, Rotation rot) {
        if (src == null || src.isEmpty()) return Collections.emptyMap();
        if (rot == Rotation.NONE) return src;
        Map<String, BlockState> out = new LinkedHashMap<>(src.size() * 2);
        for (Map.Entry<String, BlockState> e : src.entrySet()) {
            out.put(e.getKey(), safeRotate(e.getValue(), rot));
        }
        return Collections.unmodifiableMap(out);
    }

    private static BlockState lookupBlock(String name) {
        if (name == null || name.isEmpty()) return null;
        try {
            ResourceLocation rl = ResourceLocation.tryParse(name);
            if (rl == null) return null;
            BlockState st = BuiltInRegistries.BLOCK.get(rl).defaultBlockState();
            if (st == null || st.isAir()) return null;
            return st;
        } catch (Throwable t) {
            return null;
        }
    }

    private static BlockState safeRotate(BlockState state, Rotation rot) {
        if (state == null || rot == Rotation.NONE) return state;
        try {
            return state.rotate(rot);
        } catch (Throwable t) {
            return state;
        }
    }

    private static Rotation noseToRotation(Direction nose) {
        return switch (nose == null ? Direction.SOUTH : nose) {
            case SOUTH -> Rotation.COUNTERCLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            case NORTH -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (long) (z & 0x3FFFFF);
    }

    private static int[] orient(int x, int y, int z, Direction nose) {
        return switch (nose == null ? Direction.SOUTH : nose) {
            case EAST -> new int[]{x, y, z};
            case WEST -> new int[]{-x, y, -z};
            case SOUTH -> new int[]{z, y, -x};
            case NORTH -> new int[]{-z, y, x};
            default -> new int[]{x, y, z};
        };
    }
}
