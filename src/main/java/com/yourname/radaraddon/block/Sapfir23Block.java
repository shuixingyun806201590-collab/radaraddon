package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.Sapfir23BlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Sapfir-23 nose radar. Reuses the existing forward-facing antenna mounting and
 * binding contract; its RF capability comes from its own radar profile.
 */
public final class Sapfir23Block extends AesaArrayBlock {

    /** V1.2 mesh base, in blocks. Rendering translates this onto the mounting surface. */
    public static final double MODEL_BASE_Y = 0.4648910411622277 / 16.0;
    private static final double HALF_WIDTH = 7.38126392251816;
    private static final double HEIGHT = 15.516857142857145 - 0.4648910411622277;
    private static final double FRONT = -11.157384987893463;
    private static final double BACK = 12.84261501210654;
    private static final VoxelShape NORTH = Block.box(8 - HALF_WIDTH, 0, 8 + FRONT, 8 + HALF_WIDTH, HEIGHT, 8 + BACK);
    private static final VoxelShape SOUTH = Block.box(8 - HALF_WIDTH, 0, 8 - BACK, 8 + HALF_WIDTH, HEIGHT, 8 - FRONT);
    private static final VoxelShape EAST = Block.box(8 - BACK, 0, 8 - HALF_WIDTH, 8 - FRONT, HEIGHT, 8 + HALF_WIDTH);
    private static final VoxelShape WEST = Block.box(8 + FRONT, 0, 8 - HALF_WIDTH, 8 + BACK, HEIGHT, 8 + HALF_WIDTH);

    public Sapfir23Block(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Sapfir23BlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                BlockEntityType<T> type) {
        return createTickerHelper(type, RadarAddonMod.SAPFIR_23_ENTITY.get(), AesaArrayBlockEntity::tick);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon.sapfir_23.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.radaraddon.sapfir_23.tooltip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
