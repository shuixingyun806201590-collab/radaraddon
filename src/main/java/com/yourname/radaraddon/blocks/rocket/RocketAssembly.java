package com.yourname.radaraddon.blocks.rocket;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 火箭弹地面组装逻辑。
 * 检测推进段 + 燃料段 + 弹头段是否沿同一直线排列，用 Create 扳手触发组装。
 */
public class RocketAssembly {

    public static final int REQUIRED_SEGMENTS = 3;

    @Nullable
    public static RocketAssemblyResult tryAssemble(Level level, BlockPos startPos) {
        BlockState startState = level.getBlockState(startPos);
        if (!isRocketSegment(startState)) return null;

        Direction facing = startState.getValue(RocketThrusterBlock.FACING);
        List<BlockPos> positions = new ArrayList<>();
        positions.add(startPos);

        // 沿 FACING 正向搜索（推进器 → 燃料 → 弹头，或反向）
        BlockPos current = startPos.relative(facing);
        while (positions.size() < REQUIRED_SEGMENTS && isRocketSegment(level.getBlockState(current))) {
            if (level.getBlockState(current).getValue(RocketThrusterBlock.FACING) != facing) break;
            positions.add(current);
            current = current.relative(facing);
        }

        // 沿 FACING 反向搜索
        current = startPos.relative(facing.getOpposite());
        while (positions.size() < REQUIRED_SEGMENTS && isRocketSegment(level.getBlockState(current))) {
            if (level.getBlockState(current).getValue(RocketThrusterBlock.FACING) != facing) break;
            positions.add(0, current); // 插入到开头
            current = current.relative(facing.getOpposite());
        }

        if (positions.size() != REQUIRED_SEGMENTS) return null;

        // 验证结构：必须恰好包含 1 个推进段、1 个燃料段、1 个弹头段
        boolean hasThruster = false;
        boolean hasFuel = false;
        boolean hasWarhead = false;

        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof RocketThrusterBlock) {
                if (hasThruster) return null; // 重复
                hasThruster = true;
            } else if (state.getBlock() instanceof RocketFuelTankBlock) {
                if (hasFuel) return null;
                hasFuel = true;
            } else if (state.getBlock() instanceof RocketWarheadBlock) {
                if (hasWarhead) return null;
                hasWarhead = true;
            }
        }

        if (!hasThruster || !hasFuel || !hasWarhead) return null;

        // 中心位置（用于掉落 Item）
        BlockPos centerPos = positions.get(1); // 中间那个方块

        return new RocketAssemblyResult(positions, centerPos, facing);
    }

    private static boolean isRocketSegment(BlockState state) {
        return state.getBlock() instanceof RocketThrusterBlock
                || state.getBlock() instanceof RocketFuelTankBlock
                || state.getBlock() instanceof RocketWarheadBlock;
    }
}
