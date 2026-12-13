package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 战术电台：外观与 company_hall 同款 radio 模型。公司大厅不改。 */
public class TacticalRadioBlock extends BaseEntityBlock {

    public static final net.minecraft.world.level.block.state.properties.BooleanProperty PACK =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("squad_pack");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public TacticalRadioBlock() {
        super(BlockBehaviour.Properties.of()
                .sound(SoundType.METAL)
                .strength(1f, 10f)
                .noOcclusion()
                .isRedstoneConductor((bs, br, bp) -> false));
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PACK,false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING,PACK);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable BlockGetter level,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon.tactical_radio.tooltip"));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public @NotNull BlockState rotate(@NotNull BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(@NotNull BlockState state, Mirror mirror) {
        return this.rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public boolean propagatesSkylightDown(@NotNull BlockState state, @NotNull BlockGetter reader, @NotNull BlockPos pos) {
        return true;
    }

    @Override
    public int getLightBlock(@NotNull BlockState state, @NotNull BlockGetter world, @NotNull BlockPos pos) {
        return 0;
    }

    @Override
    public @NotNull VoxelShape getVisualShape(@NotNull BlockState state, @NotNull BlockGetter world,
                                              @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter world,
                                        @NotNull BlockPos pos, @NotNull CollisionContext context) {
        if(state.getValue(PACK))return state.getValue(FACING).getAxis()==Direction.Axis.Z
                ? box(-5,0,-10,21,22,26) : box(-10,0,-5,26,22,21);
        return switch (state.getValue(FACING)) {
            case EAST, WEST -> box(2.5, 0, 1, 13.5, 15, 15);
            default -> box(1, 0, 2.5, 15, 15, 13.5);
        };
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new TacticalRadioBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.TACTICAL_RADIO_BE.get(),
                (lvl, p, st, be) -> be.serverTick());
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
                                          @NotNull BlockPos pos, @NotNull Player player,
                                          @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!NetworkGuards.requireNearBlock(sp, pos, RadioNetOps.RANGE)) {
            sp.displayClientMessage(Component.literal("§c靠近战术电台（10格）再操作"), true);
            return InteractionResult.CONSUME;
        }
        if(state.getValue(PACK)){
            com.yourname.radaraddon.campaign.soldier.SquadCamp.bind(sp,pos);
            return InteractionResult.CONSUME;
        }
        playRadioSfx(level, pos);
        RadioNetOps.openGui(sp, pos);
        return InteractionResult.CONSUME;
    }

    @Override public void onRemove(BlockState old,Level l,BlockPos pos,BlockState next,boolean moving){
        if(old.getBlock()!=next.getBlock() && old.getValue(PACK) && l instanceof net.minecraft.server.level.ServerLevel sl
                && l.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be)
            com.yourname.radaraddon.campaign.soldier.SquadCamp.removed(sl,be);
        super.onRemove(old,l,pos,next,moving);
    }

    public static void playRadioSfx(Level level, BlockPos pos) {
        SoundEvent sfx = MianbaosModernwarfareModSounds.RADIO.get();
        if (sfx == null) return;
        if (level instanceof ServerLevel sl) {
            Vec3 o = VsShipCache.getBlockWorldPos(sl, pos);
            sl.playSound(null, o.x, o.y, o.z, sfx, SoundSource.NEUTRAL, 0.35f, 1f);
        }
    }
}
