package com.yourname.radaraddon.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.cannon.ModernCannonScopeOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 现代炮镜方块：碰撞贴模型；空手右键进镜。
 * 扳手编辑时模型、选框与碰撞共享半像素偏移。
 */
public class CannonScope1Block extends BaseEntityBlock implements IWrenchable, com.yourname.radaraddon.aam.IWrenchTunableMount {
    @Override public boolean syncCollision() { return true; }

    @Override public net.minecraft.world.phys.AABB mountBounds(BlockState state) {
        return CannonScopeShapes.base(kind, state.getValue(FACING)).bounds().move(-.5, -.5, -.5);
    }


    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** 1 = pao_jing_1 宽面板；2 = xin_pao_jing_ 窄罩。 */
    private final int kind;

    public CannonScope1Block(BlockBehaviour.Properties properties) {
        this(properties, 1);
    }

    public CannonScope1Block(BlockBehaviour.Properties properties, int kind) {
        super(properties.dynamicShape());
        this.kind = kind == 2 ? 2 : 1;
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        // CARRIED (added 11-18, default false): on an active turret the scope stays a real block (turret_live, TK-022) so its
        // block entity and binding live on; the turret's stand-in draws it then
        builder.add(FACING, com.yourname.radaraddon.turret.TurretRegistry.CARRIED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirrorIn) {
        return state.rotate(mirrorIn.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ModernCannonScopeBlockEntity(pos, state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (com.yourname.radaraddon.turret.TurretFrames.live(world, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();   // the stand-in has it
        var shifted = CannonScopeShapes.at(this.kind, state.getValue(FACING), world, pos);
        if (context instanceof net.minecraft.world.phys.shapes.EntityCollisionContext ec
                && ec.getEntity() instanceof Player p && SensorDisplayWrench.held(p))
            return Shapes.or(shifted, CannonScopeShapes.base(kind, state.getValue(FACING)));
        return shifted;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (com.yourname.radaraddon.turret.TurretFrames.live(world, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();
        return CannonScopeShapes.at(this.kind, state.getValue(FACING), world, pos);
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) {
        return true;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        if (!(level.getBlockEntity(pos) instanceof ModernCannonScopeBlockEntity be)) return;
        if (ModernCannonScopeBind.isRcws(stack)) {
            be.setRcws(true);
            be.setMount(ModernCannonScopeBind.mountOf(stack));
            return;
        }
        be.setRcws(false);
        if (ModernCannonScopeBind.isBound(stack)) {
            be.setMount(ModernCannonScopeBind.mountOf(stack));
            be.setCam(ModernCannonScopeBind.camFwd(stack), ModernCannonScopeBind.camSide(stack));
        } else {
            boolean bound = be.tryAutoBind();
            // user 11-19 ("自动识别炮镜位置"): say what the scope found - the nearest CBC mount / turret trunnion in reach, or none yet
            // (a gun built later is still found: the crew sight binds an unbound scope to the gun it would bind to)
            if (placer instanceof Player p) {
                BlockPos m = be.mountPos();
                p.displayClientMessage(bound && m != null
                        ? Component.translatable("message.radaraddon.modern_scope.autobound", m.getX(), m.getY(), m.getZ())
                        : Component.translatable("message.radaraddon.modern_scope.unbound"), true);
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (SensorDisplayWrench.held(player)) {
            return InteractionResult.PASS;
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) {
            return InteractionResult.CONSUME;
        }
        if (!(level.getBlockEntity(pos) instanceof ModernCannonScopeBlockEntity be)) {
            return InteractionResult.CONSUME;
        }
        ItemStack held = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && ModernCannonScopeBind.isScopeItem(held)
                && ModernCannonScopeBind.isBound(held)) {
            be.setRcws(ModernCannonScopeBind.isRcws(held));
            be.setMount(ModernCannonScopeBind.mountOf(held));
            be.setCam(ModernCannonScopeBind.camFwd(held), ModernCannonScopeBind.camSide(held));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("§a已把绑定写入炮镜方块"), true);
            return InteractionResult.CONSUME;
        }
        if (be.rcws()) {
            com.yourname.radaraddon.rcws.RcwsStationOpener.openFromBlock(sp, sl, pos, be.mountPos());
            return InteractionResult.CONSUME;
        }
        ModernCannonScopeOps.enterFromBlock(sp, sl, pos, be);
        return InteractionResult.CONSUME;
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (SensorDisplayWrench.held(player)) return 0.0F;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
        return originalState;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext ctx) {
        if (ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }
}
