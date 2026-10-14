package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 本 tick 船体世界盒的均匀网格。射线只收集穿过的格子。
 * 插入时把盒子外扩一格，避免同一 tick 里船已经挪过缓存位置就被漏掉。
 * 顶层类，不挂在事件或 tick 类里面。
 */
public final class ShipRayGrid {

    public static final int CELL = 64;
    /** 一 tick 内船体可能移动的余量，格子和粗筛都用它。 */
    private static final double MOTION_PAD = 64.0;
    private static final int MAX_CELLS_PER_SHIP = 512;

    private final Map<Long, int[]> cells = new HashMap<>();
    private int[] always = new int[8];
    private int alwaysCount;
    private int[] stamp = new int[16];
    private int generation = 1;
    private int[] pick = new int[16];
    private int shipCount;

    public void build(List<AABB> boxes) {
        cells.clear();
        alwaysCount = 0;
        shipCount = boxes == null ? 0 : boxes.size();
        generation++;
        if (generation == Integer.MAX_VALUE) {
            generation = 1;
            Arrays.fill(stamp, 0);
        }
        if (stamp.length < shipCount) {
            stamp = new int[Math.max(16, shipCount)];
        }
        if (boxes == null) return;
        for (int i = 0; i < boxes.size(); i++) {
            AABB box = boxes.get(i);
            if (box == null) continue;
            AABB fat = box.inflate(MOTION_PAD);
            int x0 = cell(fat.minX);
            int y0 = cell(fat.minY);
            int z0 = cell(fat.minZ);
            int x1 = cell(fat.maxX);
            int y1 = cell(fat.maxY);
            int z1 = cell(fat.maxZ);
            long span = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
            if (span <= 0 || span > MAX_CELLS_PER_SHIP) {
                addAlways(i);
                continue;
            }
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        addCell(key(x, y, z), i);
                    }
                }
            }
        }
    }

    /** 穿过的格子里的船下标，已去重。返回数量。 */
    public int collect(Vec3 from, Vec3 to) {
        if (from == null || to == null || shipCount <= 0) return 0;
        generation++;
        if (generation == Integer.MAX_VALUE) {
            generation = 1;
            Arrays.fill(stamp, 0);
        }
        if (pick.length < shipCount) {
            pick = new int[shipCount];
        }
        int n = 0;
        n = take(always, alwaysCount, n);
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        int cx = cell(from.x);
        int cy = cell(from.y);
        int cz = cell(from.z);
        double tMaxX = boundaryT(from.x, dx, cx, stepX);
        double tMaxY = boundaryT(from.y, dy, cy, stepY);
        double tMaxZ = boundaryT(from.z, dz, cz, stepZ);
        double tDeltaX = deltaT(dx, stepX);
        double tDeltaY = deltaT(dy, stepY);
        double tDeltaZ = deltaT(dz, stepZ);
        double tEnter = 0;
        for (int guard = 0; guard < 1024 && tEnter < 1.0 - 1.0e-9; guard++) {
            n = take(cells.get(key(cx, cy, cz)), -1, n);
            double tExit = Math.min(1.0, Math.min(tMaxX, Math.min(tMaxY, tMaxZ)));
            if (tExit >= 1.0 - 1.0e-12) break;
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                cx += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY <= tMaxZ) {
                cy += stepY;
                tMaxY += tDeltaY;
            } else {
                cz += stepZ;
                tMaxZ += tDeltaZ;
            }
            tEnter = tExit;
        }
        return n;
    }

    public int shipIndex(int pickSlot) {
        return pick[pickSlot];
    }

    /** A volume query for shared explosion broadphase. Large queries fall back to all indices. */
    public int collect(AABB box) {
        if(box==null||shipCount==0)return 0;
        if(++generation==Integer.MAX_VALUE){generation=1;Arrays.fill(stamp,0);}
        if(pick.length<shipCount)pick=new int[shipCount];
        int x0=cell(box.minX),x1=cell(box.maxX),y0=cell(box.minY),y1=cell(box.maxY),z0=cell(box.minZ),z1=cell(box.maxZ);
        long count=(long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
        if(count<=0||count>4096){for(int i=0;i<shipCount;i++)pick[i]=i;return shipCount;}
        int n=take(always,alwaysCount,0);
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)n=take(cells.get(key(x,y,z)),-1,n);
        return n;
    }

    private int take(int[] list, int count, int n) {
        if (list == null) return n;
        int limit = count < 0 ? list.length : count;
        for (int i = 0; i < limit; i++) {
            int ship = list[i];
            if (ship < 0 || ship >= shipCount) continue;
            if (stamp[ship] == generation) continue;
            stamp[ship] = generation;
            pick[n++] = ship;
        }
        return n;
    }

    private void addAlways(int ship) {
        if (alwaysCount == always.length) {
            always = Arrays.copyOf(always, always.length * 2);
        }
        always[alwaysCount++] = ship;
    }

    private void addCell(long key, int ship) {
        int[] cur = cells.get(key);
        if (cur == null) {
            cells.put(key, new int[]{ship});
            return;
        }
        int[] grown = Arrays.copyOf(cur, cur.length + 1);
        grown[cur.length] = ship;
        cells.put(key, grown);
    }

    private static int cell(double v) {
        return (int) Math.floor(v / CELL);
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x1FFFFFL) | (((long) y & 0x1FFFFFL) << 21) | (((long) z & 0x1FFFFFL) << 42);
    }

    private static double boundaryT(double origin, double dir, int cellIndex, int step) {
        if (step == 0 || dir == 0.0) return Double.POSITIVE_INFINITY;
        double boundary = (step > 0 ? cellIndex + 1 : cellIndex) * (double) CELL;
        double t = (boundary - origin) / dir;
        return t < 0 ? 0 : t;
    }

    private static double deltaT(double dir, int step) {
        if (step == 0 || dir == 0.0) return Double.POSITIVE_INFINITY;
        return (CELL * (double) step) / dir;
    }
}
