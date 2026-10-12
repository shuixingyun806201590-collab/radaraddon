package com.yourname.radaraddon.magazine;

import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.List;

/**
 * M3：弹药库 SIDE 损伤投影（相对结构外接盒：水平长边 × 高度）。
 */
public final class MagazineSideMap {

    private MagazineSideMap() {}

    public record MapData(byte[] bits, byte[] heat, int w, int h, int volume) {
        public static MapData empty() {
            return new MapData(new byte[(MagazineConfig.SIDE_W * MagazineConfig.SIDE_H + 7) / 8],
                    new byte[MagazineConfig.SIDE_W * MagazineConfig.SIDE_H],
                    MagazineConfig.SIDE_W, MagazineConfig.SIDE_H, 0);
        }
    }

    /**
     * @param members 成员方块
     * @param hpRatio 0..1 整体血量（整库同色热力）
     */
    public static MapData build(Collection<BlockPos> members, float hpRatio) {
        if (members == null || members.isEmpty()) return MapData.empty();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : members) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        int dx = maxX - minX + 1;
        int dy = maxY - minY + 1;
        int dz = maxZ - minZ + 1;
        // SIDE：取较长水平边为长，Y 为高
        boolean useX = dx >= dz;

        int w = MagazineConfig.SIDE_W;
        int h = MagazineConfig.SIDE_H;
        byte[] bits = new byte[(w * h + 7) / 8];
        byte[] heat = new byte[w * h];
        int heatVal = (int) Math.max(0, Math.min(255, Math.round(hpRatio * 255)));

        for (BlockPos p : members) {
            int col = useX
                    ? (dx <= 1 ? w / 2 : (p.getX() - minX) * (w - 1) / Math.max(1, dx - 1))
                    : (dz <= 1 ? w / 2 : (p.getZ() - minZ) * (w - 1) / Math.max(1, dz - 1));
            int row = dy <= 1 ? h / 2 : (maxY - p.getY()) * (h - 1) / Math.max(1, dy - 1); // 上为船顶
            col = Math.max(0, Math.min(w - 1, col));
            row = Math.max(0, Math.min(h - 1, row));
            setBit(bits, col, row, w);
            heat[row * w + col] = (byte) heatVal;
        }
        return new MapData(bits, heat, w, h, members.size());
    }

    public static MapData buildShipMagazines(List<BlockPos> allBlocks, List<Float> hpPerBlock) {
        if (allBlocks == null || allBlocks.isEmpty()) return MapData.empty();
        // 复用 build：先算外接盒，再按每格 heat
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : allBlocks) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        int dx = maxX - minX + 1;
        int dy = maxY - minY + 1;
        int dz = maxZ - minZ + 1;
        boolean useX = dx >= dz;
        int w = MagazineConfig.SIDE_W;
        int h = MagazineConfig.SIDE_H;
        byte[] bits = new byte[(w * h + 7) / 8];
        byte[] heat = new byte[w * h];
        for (int i = 0; i < allBlocks.size(); i++) {
            BlockPos p = allBlocks.get(i);
            float ratio = i < hpPerBlock.size() ? hpPerBlock.get(i) : 1f;
            int col = useX
                    ? (dx <= 1 ? w / 2 : (p.getX() - minX) * (w - 1) / Math.max(1, dx - 1))
                    : (dz <= 1 ? w / 2 : (p.getZ() - minZ) * (w - 1) / Math.max(1, dz - 1));
            int row = dy <= 1 ? h / 2 : (maxY - p.getY()) * (h - 1) / Math.max(1, dy - 1);
            col = Math.max(0, Math.min(w - 1, col));
            row = Math.max(0, Math.min(h - 1, row));
            setBit(bits, col, row, w);
            int idx = row * w + col;
            int hv = (int) Math.max(0, Math.min(255, Math.round(ratio * 255)));
            // 取更伤的
            int old = heat[idx] & 0xFF;
            if (old == 0 || hv < old) heat[idx] = (byte) hv;
        }
        return new MapData(bits, heat, w, h, allBlocks.size());
    }

    public static boolean getBit(byte[] bits, int col, int row, int gw) {
        int i = row * gw + col;
        if (i < 0 || bits == null) return false;
        int bi = i >> 3;
        if (bi >= bits.length) return false;
        return (bits[bi] & (1 << (i & 7))) != 0;
    }

    private static void setBit(byte[] bits, int col, int row, int gw) {
        int i = row * gw + col;
        int bi = i >> 3;
        if (bi < 0 || bi >= bits.length) return;
        bits[bi] |= (byte) (1 << (i & 7));
    }

    /** 热力 → ARGB：绿完好 → 黄 → 红危急 */
    public static int heatColor(int heat0to255) {
        float t = heat0to255 / 255f;
        if (t > 0.66f) {
            float u = (t - 0.66f) / 0.34f;
            return argb(255, (int) (80 + 40 * (1 - u)), (int) (180 + 40 * u), 60);
        }
        if (t > 0.33f) {
            float u = (t - 0.33f) / 0.33f;
            return argb(255, (int) (200 + 55 * u), (int) (180 - 60 * u), 40);
        }
        float u = t / 0.33f;
        return argb(255, 220, (int) (40 + 80 * u), 40);
    }

    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
