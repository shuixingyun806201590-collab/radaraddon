package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 重型机炮遥控武器站。 */
public class HeavyRcwsBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public HeavyRcwsBlock() {
        super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(10.0F, 10.0F)
                .sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new RcwsStationBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                            BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return heavyTicker(type);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> BlockEntityTicker<T> heavyTicker(BlockEntityType<T> type) {
        if (type != RadarAddonMod.RCWS_BE.get()) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<RcwsStationBlockEntity>) RcwsStationBlockEntity::tickHeavy;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return InteractionResult.PASS;
        String ns = id.getNamespace();
        if (!"radaraddon".equals(ns) && !"mianbaos_modernwarfare".equals(ns)) return InteractionResult.PASS;
        boolean gun = "ammobox_1".equals(id.getPath());
        boolean heat = "antitankmissile_2".equals(id.getPath());
        if (!gun && !heat) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (!(ExistingBlockEntities.sensorAt(sl, pos) instanceof RcwsStationBlockEntity station) || !station.heavy()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (gun) {
            int rounds = stack.getMaxDamage() > 0 ? stack.getMaxDamage() - stack.getDamageValue() : RcwsStationBlockEntity.CANNON_BOX;
            if (rounds < 1) rounds = RcwsStationBlockEntity.CANNON_BOX;
            if (!station.loadGun(rounds)) {
                sp.displayClientMessage(Component.literal("§e弹箱还没打完"), true);
                return InteractionResult.CONSUME;
            }
            if (!sp.getAbilities().instabuild) stack.shrink(1);
            sp.displayClientMessage(Component.literal("§a机炮已装填 " + station.gunAmmo() + " 发"), true);
            return InteractionResult.CONSUME;
        }
        if (!station.loadHeat()) {
            sp.displayClientMessage(Component.literal("§e导弹架已满"), true);
            return InteractionResult.CONSUME;
        }
        if (!sp.getAbilities().instabuild) stack.shrink(1);
        sp.displayClientMessage(Component.literal("§a导弹 " + station.heatAmmo() + "/" + RcwsStationBlockEntity.HEAT_CAP), true);
        return InteractionResult.CONSUME;
    }
    @Override public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(
            net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.BlockGetter world,
            net.minecraft.core.BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        return com.yourname.radaraddon.turret.TurretFrames.live(world,pos)
                ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getCollisionShape(state,world,pos,context);
    }
}
