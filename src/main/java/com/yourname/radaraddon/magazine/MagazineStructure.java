package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 连通扫描：六向连通的弹药库方块组成一座结构。
 */
public final class MagazineStructure {

    private MagazineStructure() {}

    public record FormResult(boolean ok, BlockPos controller, List<BlockPos> members,
                             int sizeX, int sizeY, int sizeZ, String error) {
        public int volume() {
            return members == null ? 0 : members.size();
        }
    }

    public static boolean isMagazine(BlockState state) {
        return state.is(RadarAddonMod.AMMO_MAGAZINE.get());
    }

    /** 从任意成员 BFS，校验外接盒，选最小坐标为控制器 */
    public static FormResult scan(Level level, BlockPos origin) {
        if (!isMagazine(level.getBlockState(origin))) {
            return new FormResult(false, null, List.of(), 0, 0, 0, "not_magazine");
        }
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(origin.immutable());
        visited.add(origin.immutable());
        int minX = origin.getX(), minY = origin.getY(), minZ = origin.getZ();
        int maxX = minX, maxY = minY, maxZ = minZ;

        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (visited.contains(n)) continue;
                if (!isMagazine(level.getBlockState(n))) continue;
                visited.add(n.immutable());
                q.add(n.immutable());
            }
        }

        int dx = maxX - minX + 1;
        int dy = maxY - minY + 1;
        int dz = maxZ - minZ + 1;
        if (visited.size() > MagazineConfig.maxVolume()) {
            return new FormResult(false, null, List.copyOf(visited), dx, dy, dz, "too_many");
        }

        BlockPos controller = null;
        for (BlockPos p : visited) {
            if (controller == null || comparePos(p, controller) < 0) {
                controller = p;
            }
        }
        List<BlockPos> members = new ArrayList<>(visited);
        members.sort(MagazineStructure::comparePos);
        return new FormResult(true, controller, members, dx, dy, dz, null);
    }

    private static int comparePos(BlockPos a, BlockPos b) {
        int c = Integer.compare(a.getY(), b.getY());
        if (c != 0) return c;
        c = Integer.compare(a.getZ(), b.getZ());
        if (c != 0) return c;
        return Integer.compare(a.getX(), b.getX());
    }
}
