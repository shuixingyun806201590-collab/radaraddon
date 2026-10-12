package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/**
 * 控制学 PlantGetter mixin 用反射进这里，禁止 mixin 硬引用本包游戏类。
 */
public final class HeliRotorCcBridge {

    private HeliRotorCcBridge() {}

    @Nullable
    public static Object tryPlant(Object level, Object pos) {
        if (!(level instanceof ServerLevel sl) || !(pos instanceof BlockPos bp)) return null;
        if (!sl.hasChunk(bp.getX() >> 4, bp.getZ() >> 4)) return null;
        LevelChunk chunk = sl.getChunk(bp.getX() >> 4, bp.getZ() >> 4);
        BlockEntity be = chunk.getBlockEntities().get(bp);
        if (!(be instanceof HeliRotorBlockEntity rotor)) return null;
        return new HeliRotorCcPlant(rotor);
    }
}
