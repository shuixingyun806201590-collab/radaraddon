package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class AirborneRadarBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    /** 战斗机座舱模型 AABB：[-1,0,0]→[17,26,16]（像素）。 */
    private static final VoxelShape SHAPE_NORTH = Block.box(-1.0, 0.0, 0.0, 17.0, 26.0, 16.0);
    private static final VoxelShape SHAPE_EAST = rotateY(SHAPE_NORTH, 1);
    private static final VoxelShape SHAPE_SOUTH = rotateY(SHAPE_NORTH, 2);
    private static final VoxelShape SHAPE_WEST = rotateY(SHAPE_NORTH, 3);

    public AirborneRadarBlock(Properties p) {
        super(p);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(POWERED, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(POWERED, true);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeFor(state.getValue(FACING));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeFor(state.getValue(FACING));
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 0;
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 8 : 0;
    }

    @Override
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new AirborneRadarBlockEntity(pos, s);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level lvl, BlockState s, BlockEntityType<T> t) {
        return createTickerHelper(t, RadarAddonMod.AIRBORNE_RADAR_ENTITY.get(), AirborneRadarBlockEntity::tick);
    }

    @Override
    public InteractionResult use(BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        if (!l.isClientSide && pl instanceof ServerPlayer sp) {
            BlockEntity be = l.getBlockEntity(p);
            if (be instanceof AirborneRadarBlockEntity found) {
                AirborneRadarBlockEntity e = found;
                if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel)) {
                    try {
                        BlockEntity live = sp.serverLevel().getBlockEntity(e.getBlockPos());
                        if (!(live instanceof AirborneRadarBlockEntity)) live = sp.serverLevel().getBlockEntity(p);
                        if (live instanceof AirborneRadarBlockEntity liveRadar) e = liveRadar;
                    } catch (Throwable ignored) {
                    }
                }
                if (!e.isPowered() || e.isUserPowerOff()) e.setPowered(true, true);
                e.notePictureViewer(sp);
                e.syncToPlayer(sp, e.getBlockPos());
                if (!p.equals(e.getBlockPos())) e.syncToPlayer(sp, p);
                NetworkHooks.openScreen(sp, e, e.getBlockPos());
            }
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon.airborne_radar.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.radaraddon.airborne_radar.tooltip2").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static VoxelShape shapeFor(Direction facing) {
        return switch (facing) {
            case EAST -> SHAPE_EAST;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_NORTH;
        };
    }

    private static VoxelShape rotateY(VoxelShape shape, int times) {
        VoxelShape out = shape;
        for (int i = 0; i < times; i++) {
            VoxelShape[] buf = {Shapes.empty()};
            out.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) ->
                    buf[0] = Shapes.or(buf[0], Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX)));
            out = buf[0];
        }
        return out;
    }
}
