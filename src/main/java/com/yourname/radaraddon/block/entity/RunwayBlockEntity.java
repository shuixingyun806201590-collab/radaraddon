package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 跑道BlockEntity——40×9跑道检测与粒子效果
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/block/entity/RunwayBlockEntity.java
 */
public class RunwayBlockEntity extends BlockEntity {

    // 跑道尺寸：40(长)×9(宽)，facing方向为长度方向
    private static final int RUNWAY_LENGTH = 40;
    private static final int RUNWAY_WIDTH = 9;

    // 检测状态
    private boolean runwayValid = false;

    public RunwayBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.RUNWAY_BE.get(), pos, state);
    }

    /**
     * 检测跑道是否有效
     * 条件：
     * 1. 40×9范围内Y层（跑道方块Y坐标）有完整方块（作为跑道面）
    这里检测逻辑应该是Y层有方块（甲板层）且Y+1无方块（起飞空间）
     */
    public boolean checkRunway() {
        if (level == null || level.isClientSide) {
            runwayValid = false;
            return false;
        }

        Direction facing = getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos start = this.getBlockPos();

        // 跑道坐标系：facing为前方（长度40），垂直于facing为宽度（9）
        Direction lengthDir = facing;
        Direction widthDir = facing.getClockWise();

        int halfWidth = RUNWAY_WIDTH / 2;

        for (int l = 0; l < RUNWAY_LENGTH; l++) {
            for (int w = -halfWidth; w <= halfWidth; w++) {
                // 当前检查位置：沿长度方向l格，宽度方向w格
                BlockPos checkPos = start.relative(lengthDir, l).relative(widthDir, w);

                // Y层（跑道面）：必须有方块
                if (level.isEmptyBlock(checkPos)) {
                    runwayValid = false;
                    return false;
                }

                // Y+1层（上方空间）：必须为空
                BlockPos abovePos = checkPos.above();
                if (!level.isEmptyBlock(abovePos)) {
                    // 允许跑道方块自身（起始点）
                    if (!abovePos.equals(start.above())) {
                        runwayValid = false;
                        return false;
                    }
                }

                // Y+2层（额外安全高度）：也应为空
                if (!level.isEmptyBlock(abovePos.above())) {
                    runwayValid = false;
                    return false;
                }
            }
        }

        runwayValid = true;
        return true;
    }

    /**
     * 检测并显示粒子效果
     * 绿色粒子 = 有效区域
     * 红色粒子 = 阻挡区域
     */
    public void checkAndShowParticles(ServerPlayer player) {
        if (level == null || level.isClientSide) return;

        Direction facing = getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos start = this.getBlockPos();
        Direction lengthDir = facing;
        Direction widthDir = facing.getClockWise();
        int halfWidth = RUNWAY_WIDTH / 2;

        Vector3f greenColor = new Vector3f(0.0f, 1.0f, 0.2f);
        Vector3f redColor = new Vector3f(1.0f, 0.1f, 0.1f);

        boolean overallValid = true;
        int greenCount = 0;
        int redCount = 0;

        for (int l = 0; l < RUNWAY_LENGTH; l++) {
            for (int w = -halfWidth; w <= halfWidth; w++) {
                BlockPos checkPos = start.relative(lengthDir, l).relative(widthDir, w);
                BlockPos abovePos = checkPos.above();
                BlockPos above2Pos = abovePos.above();

                boolean posValid = !level.isEmptyBlock(checkPos) // Y层有方块
                        && level.isEmptyBlock(abovePos)         // Y+1为空
                        && level.isEmptyBlock(above2Pos);       // Y+2为空

                if (!posValid) overallValid = false;

                // 每隔5格显示一个粒子，减少粒子数量
                if ((l % 5 == 0 && w % 2 == 0) || !posValid) {
                    Vec3 particlePos = Vec3.atCenterOf(checkPos.above());
                    Vector3f color = posValid ? greenColor : redColor;
                    ((ServerLevel) level).sendParticles(
                            new DustParticleOptions(color, 1.0f),
                            particlePos.x, particlePos.y, particlePos.z,
                            1, 0.2, 0.2, 0.2, 0
                    );

                    if (posValid) greenCount++;
                    else redCount++;
                }
            }
        }

        runwayValid = overallValid;

        // 发送状态消息
        if (overallValid) {
            player.displayClientMessage(Component.literal(
                    String.format("§a跑道检测通过：%d格有效", RUNWAY_LENGTH * RUNWAY_WIDTH)
            ), false);
        } else {
            player.displayClientMessage(Component.literal(
                    String.format("§c跑道检测失败：存在%d格阻挡", redCount > 0 ? redCount : 1)
            ), false);
        }
    }

    /**
     * 获取跑道起点世界坐标（用于飞机起飞初始化）
     */
    public Vec3 getRunwayWorldPos() {
        return Vec3.atCenterOf(this.getBlockPos().above());
    }

    /**
     * 获取跑道朝向角度（度）
     */
    public float getRunwayFacing() {
        Direction facing = getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        return switch (facing) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> 0f;
        };
    }

    public boolean isRunwayValid() {
        return runwayValid;
    }

    // ── NBT ───────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("runway_valid", runwayValid);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        runwayValid = tag.getBoolean("runway_valid");
    }
}
