package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 面包 antitankmine / gasmine / firemine。无 BE、无内部类。
 * 触发与爆炸在 {@link BreadMineBoom}。
 */
public final class BreadMineBlock extends Block {
    public static final BooleanProperty DETONATE = BooleanProperty.create("detonate");
    public static final BooleanProperty ARMED = BooleanProperty.create("armed");
    private static final VoxelShape SHAPE = box(3, 0, 3.00544, 13, 3.5, 12.99456);

    public final GhostMineKind kind;

    public BreadMineBlock(GhostMineKind kind) {
        super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(0.5f, 5f)
                .noOcclusion().isRedstoneConductor((bs, br, bp) -> false));
        this.kind = kind == null ? GhostMineKind.HE : kind;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(DETONATE, false)
                .setValue(ARMED, false));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> list, TooltipFlag flag) {
        super.appendHoverText(stack, level, list, flag);
        String key = switch (kind) {
            case GAS -> "block.radaraddon.gasmine.description_0";
            case FIRE -> "block.radaraddon.firemine.description_0";
            default -> "block.radaraddon.antitankmine.description_0";
        };
        list.add(Component.translatable(key));
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) {
        return true;
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter worldIn, BlockPos pos) {
        return 0;
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DETONATE, ARMED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(DETONATE, false).setValue(ARMED, false);
    }

    @Override
    public void onPlace(BlockState blockstate, Level world, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(blockstate, world, pos, oldState, moving);
        if (!world.isClientSide()) {
            world.scheduleTick(pos, this, 40);
        }
    }

    @Override
    public void tick(BlockState blockstate, ServerLevel world, BlockPos pos, RandomSource random) {
        super.tick(blockstate, world, pos, random);
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
            return;
        }
        BreadMineBoom.pulse(world, pos, blockstate, kind);
        if (world.getBlockState(pos).is(this)) {
            world.scheduleTick(pos, this, 20);
        }
    }

    @Override
    public void wasExploded(Level world, BlockPos pos, Explosion e) {
        super.wasExploded(world, pos, e);
        if (world instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            BreadMineBoom.detonate(sl, pos, kind);
        }
    }

    @Override
    public void entityInside(BlockState blockstate, Level world, BlockPos pos, Entity entity) {
        super.entityInside(blockstate, world, pos, entity);
        if (world instanceof ServerLevel sl) {
            BreadMineBoom.onTouch(sl, pos, blockstate, kind, entity);
        }
    }

    @Override
    public void stepOn(Level world, BlockPos pos, BlockState blockstate, Entity entity) {
        super.stepOn(world, pos, blockstate, entity);
        if (world instanceof ServerLevel sl) {
            BreadMineBoom.onTouch(sl, pos, blockstate, kind, entity);
        }
    }

    @Override
    public void onProjectileHit(Level world, BlockState blockstate, BlockHitResult hit, Projectile entity) {
        if (world instanceof ServerLevel sl) {
            BreadMineBoom.onTouch(sl, hit.getBlockPos(), blockstate, kind, entity);
        }
    }

    @Override
    public InteractionResult use(BlockState blockstate, Level world, BlockPos pos, Player entity,
                                 InteractionHand hand, BlockHitResult hit) {
        if (entity.getItemInHand(hand).isEmpty() && world instanceof ServerLevel sl) {
            BreadMineBoom.forceDetonate(sl, pos, blockstate, kind);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
        return false;
    }
}
