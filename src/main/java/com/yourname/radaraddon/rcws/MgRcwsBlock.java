package com.yourname.radaraddon.rcws;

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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 机枪遥控武器站。射击由炮镜界面驱动，方块本身不自动开火。 */
public class MgRcwsBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public MgRcwsBlock() {
        super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(10.0F, 10.0F)
                .sound(SoundType.METAL).noOcclusion()
                // PL-023 P1b: the shape depends on whether a turret carries the station (getShape below); a block state
                // caches its shapes unless told they are dynamic
                .dynamicShape());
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

    /** PL-023 P1b: on an active turret the station is carried away from this cell; the turret part has its stand-in. */
    @Override
    @SuppressWarnings("deprecation")
    public @NotNull net.minecraft.world.phys.shapes.VoxelShape getShape(@NotNull BlockState state, @NotNull net.minecraft.world.level.BlockGetter level,
            @NotNull BlockPos pos, @NotNull net.minecraft.world.phys.shapes.CollisionContext context) {
        if (com.yourname.radaraddon.turret.TurretFrames.live(level, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();
        return super.getShape(state, level, pos, context);
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(@NotNull BlockState state,
            @NotNull net.minecraft.world.level.BlockGetter level, @NotNull BlockPos pos, @NotNull net.minecraft.world.phys.shapes.CollisionContext context) {
        if (com.yourname.radaraddon.turret.TurretFrames.live(level, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new RcwsStationBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return InteractionResult.PASS;
        String ns = id.getNamespace();
        if (!"radaraddon".equals(ns) && !"mianbaos_modernwarfare".equals(ns)) return InteractionResult.PASS;
        if (!"ammobox_1".equals(id.getPath())) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (!(ExistingBlockEntities.sensorAt(sl, pos) instanceof RcwsStationBlockEntity station) || station.heavy()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        int max = stack.getMaxDamage();
        int left = max > 0 ? max - stack.getDamageValue() : 100;
        if (left < 1) left = max > 0 ? max : 100;
        int rounds = left * RcwsStationBlockEntity.MG_BOX / Math.max(1, max > 0 ? max : 100);
        if (!station.loadGun(rounds)) {
            sp.displayClientMessage(Component.literal("§e弹箱还没打完"), true);
            return InteractionResult.CONSUME;
        }
        if (!sp.getAbilities().instabuild) stack.shrink(1);
        sp.displayClientMessage(Component.literal("§a机枪已装填 " + station.gunAmmo() + " 发"), true);
        return InteractionResult.CONSUME;
    }
}
