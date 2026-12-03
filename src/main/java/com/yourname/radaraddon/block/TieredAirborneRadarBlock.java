package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.TieredAirborneRadarBlockEntity;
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
import java.util.function.Supplier;

/** Four independently registered forward antenna blocks share mounting behavior. */
public final class TieredAirborneRadarBlock extends AesaArrayBlock {
    private final AirborneRadarHardware hardware;
    private final Supplier<BlockEntityType<TieredAirborneRadarBlockEntity>> entityType;
    private final VoxelShape north;
    private final VoxelShape east;
    private final VoxelShape south;
    private final VoxelShape west;

    public TieredAirborneRadarBlock(Properties properties, AirborneRadarHardware hardware,
                                    Supplier<BlockEntityType<TieredAirborneRadarBlockEntity>> entityType) {
        super(properties);
        this.hardware = hardware;
        this.entityType = entityType;
        double w = hardware.halfWidth, h = hardware.maxY - hardware.minY;
        double f = hardware.front, b = hardware.back;
        north = Block.box(8 - w, 0, 8 + f, 8 + w, h, 8 + b);
        south = Block.box(8 - w, 0, 8 - b, 8 + w, h, 8 - f);
        east = Block.box(8 - b, 0, 8 - w, 8 - f, h, 8 + w);
        west = Block.box(8 + f, 0, 8 - w, 8 + b, h, 8 + w);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TieredAirborneRadarBlockEntity(entityType.get(), pos, state, hardware);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> east;
            case SOUTH -> south;
            case WEST -> west;
            default -> north;
        };
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, entityType.get(), AesaArrayBlockEntity::tick);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon." + hardware.id + ".tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.radaraddon." + hardware.id + ".tooltip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
