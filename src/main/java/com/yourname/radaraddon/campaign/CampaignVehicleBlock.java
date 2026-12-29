package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Root block of a campaign node vehicle (Tor / Gepard / T-72). The model is drawn by the block-entity renderer;
 * WRECK = destroyed hulk, no longer a campaign block (unprotected, cleared when the replacement is laid).
 */
public class CampaignVehicleBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty WRECK = BooleanProperty.create("wreck");
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);
    public final CampaignKind kind;

    public CampaignVehicleBlock(CampaignKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(WRECK, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WRECK);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (level instanceof net.minecraft.server.level.ServerLevel server &&
                (!state.is(next.getBlock()) || state.getValue(WRECK) && !next.getValue(WRECK)))
            CampaignGroundView.forget(server, pos);
        super.onRemove(state, level, pos, next, moving);
    }

    /** Mining a wreck (user 10-21): emerald cheques, never the vehicle. A live vehicle is protected by the campaign and never gets here. */
    @Override
    public void playerDestroy(Level level, net.minecraft.world.entity.player.Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity be, net.minecraft.world.item.ItemStack tool) {
        super.playerDestroy(level, player, pos, state, be, tool);
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl) || !state.getValue(WRECK)) return;
        int amount = CampaignVehicles.salvage(kind, CampaignSavedData.get(sl).config.get("wreck_cheques"));
        com.yourname.radaraddon.shipyard.ChequeCurrency.dropChequePoints(sl, pos, amount);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CampaignVehicleBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_VEHICLE_BE.get(), CampaignVehicleBlockEntity::tick);
    }
}
