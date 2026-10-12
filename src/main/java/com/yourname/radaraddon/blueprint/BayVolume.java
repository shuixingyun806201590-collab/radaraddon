package com.yourname.radaraddon.blueprint;

import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 库坞 15×8×4 空间（世界坐标；船上方块用 VS 世界位置）。
 * 长轴沿朝向，宽轴垂直朝向，高从库坞顶面往上。
 */
public final class BayVolume {

    public static final int LENGTH = 15;
    public static final int WIDTH = 8;
    public static final int HEIGHT = 4;

    private BayVolume() {}

    /** 体积中心（世界） */
    public static Vec3 centerWorld(ServerLevel level, BlockPos bayPos, Direction facing) {
        Vec3 bay = VsShipCache.getBlockWorldPos(level, bayPos);
        // 从库坞方块中心向前偏移半个长度，向上抬半个高度，使体积落在正前方上空
        Vec3 forward = new Vec3(facing.getStepX(), 0, facing.getStepZ());
        return bay.add(forward.scale(LENGTH / 2.0 + 0.5)).add(0, HEIGHT / 2.0 + 0.5, 0);
    }

    public static AABB worldAABB(ServerLevel level, BlockPos bayPos, Direction facing) {
        Vec3 c = centerWorld(level, bayPos, facing);
        Vec3 fwd = new Vec3(facing.getStepX(), 0, facing.getStepZ());
        Vec3 right = new Vec3(-facing.getStepZ(), 0, facing.getStepX());
        // 用轴对齐包围盒包住朝向盒：对南北/东西朝向正好对齐
        double halfL = LENGTH / 2.0;
        double halfW = WIDTH / 2.0;
        double halfH = HEIGHT / 2.0;
        if (facing.getAxis() == Direction.Axis.X) {
            return new AABB(c.x - halfL, c.y - halfH, c.z - halfW,
                    c.x + halfL, c.y + halfH, c.z + halfW);
        } else {
            return new AABB(c.x - halfW, c.y - halfH, c.z - halfL,
                    c.x + halfW, c.y + halfH, c.z + halfL);
        }
    }

    /** 蓝图局部原点（min 角，整数格） */
    public static BlockPos deployOrigin(ServerLevel level, BlockPos bayPos, Direction facing,
                                        int sizeX, int sizeY, int sizeZ) {
        AABB box = worldAABB(level, bayPos, facing);
        // 居中放置
        int ox = (int) Math.floor(box.minX + (box.getXsize() - sizeX) / 2.0);
        int oy = (int) Math.floor(box.minY + Math.max(0, (box.getYsize() - sizeY) / 2.0));
        int oz = (int) Math.floor(box.minZ + (box.getZsize() - sizeZ) / 2.0);
        return new BlockPos(ox, oy, oz);
    }

    public static boolean isSpaceClear(Level level, AABB worldBox) {
        if (!(level instanceof ServerLevel sl)) return false;
        int minX = (int) Math.floor(worldBox.minX);
        int minY = (int) Math.floor(worldBox.minY);
        int minZ = (int) Math.floor(worldBox.minZ);
        int maxX = (int) Math.ceil(worldBox.maxX);
        int maxY = (int) Math.ceil(worldBox.maxY);
        int maxZ = (int) Math.ceil(worldBox.maxZ);
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!sl.isLoaded(p)) return false;
                    var st = sl.getBlockState(p);
                    if (!st.isAir() && !st.canBeReplaced()) return false;
                }
            }
        }
        return true;
    }

    public static boolean fitsInBay(int sizeX, int sizeY, int sizeZ) {
        int a = Math.max(sizeX, sizeZ);
        int b = Math.min(sizeX, sizeZ);
        return a <= LENGTH && b <= WIDTH && sizeY <= HEIGHT;
    }
}
