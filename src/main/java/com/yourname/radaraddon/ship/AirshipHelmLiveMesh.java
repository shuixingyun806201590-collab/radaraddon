package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 驾驶台 3D 预览：从 VS 船坞 AABB 抽样船体网格，按体量自动加大步长以适配任意尺寸。
 */
public final class AirshipHelmLiveMesh {

    public static final int MAX_BLOCKS = 10_000;

    private AirshipHelmLiveMesh() {}

    @Nullable
    public static AiSchematicMesh capture(ServerLevel worldLevel, Object ship) {
        if (ship == null || worldLevel == null) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return null;
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, worldLevel);
        if (yardLevel == null) yardLevel = worldLevel;

        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);
        int sx = Math.max(1, maxX - minX);
        int sy = Math.max(1, maxY - minY);
        int sz = Math.max(1, maxZ - minZ);
        long volume = (long) sx * sy * sz;
        int stride = 1;
        while (volume / ((long) stride * stride * stride) > MAX_BLOCKS && stride < 32) {
            stride++;
        }

        for (int cx = minX >> 4; cx <= (maxX - 1) >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= (maxZ - 1) >> 4; cz++) {
                yardLevel.getChunk(cx, cz);
            }
        }

        long shipId = VS2ReflectionHelper.getShipId(ship);
        AircraftBlueprint bp = new AircraftBlueprint(
                UUID.nameUUIDFromBytes(("helm:" + shipId).getBytes()), "helm_preview");
        bp.sizeX = sx;
        bp.sizeY = sy;
        bp.sizeZ = sz;

        for (int x = minX; x < maxX; x += stride) {
            for (int y = minY; y < maxY; y += stride) {
                for (int z = minZ; z < maxZ; z += stride) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = yardLevel.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (bp.blocks.size() >= MAX_BLOCKS) break;
                    bp.blocks.add(new AircraftBlueprint.BlockEntry(
                            (x - minX) / stride,
                            (y - minY) / stride,
                            (z - minZ) / stride,
                            state, null));
                }
                if (bp.blocks.size() >= MAX_BLOCKS) break;
            }
            if (bp.blocks.size() >= MAX_BLOCKS) break;
        }
        if (bp.blocks.isEmpty()) return null;
        // 步长抽样后尺寸按格子数
        int maxRelX = 0, maxRelY = 0, maxRelZ = 0;
        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            maxRelX = Math.max(maxRelX, e.x());
            maxRelY = Math.max(maxRelY, e.y());
            maxRelZ = Math.max(maxRelZ, e.z());
        }
        bp.sizeX = Math.max(1, maxRelX + 1);
        bp.sizeY = Math.max(1, maxRelY + 1);
        bp.sizeZ = Math.max(1, maxRelZ + 1);
        bp.blockCount = bp.blocks.size();
        bp.rebuildPreview();
        return AiSchematicMesh.fromBlueprint(bp);
    }
}
