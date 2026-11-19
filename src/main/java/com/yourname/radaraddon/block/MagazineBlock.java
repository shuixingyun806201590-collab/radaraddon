package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineConfig;
import com.yourname.radaraddon.magazine.MagazineCookoff;
import com.yourname.radaraddon.magazine.MagazineDamageHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 弹药库方块：连通成型，右键打开控制器库存（完整保留 ItemStack NBT）。
 * 外观对齐面包 {@code h_eshellrack}（贴地/墙/顶 + 体积≥8 用大型架）。
 */
public class MagazineBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<AttachFace> FACE = FaceAttachedHorizontalDirectionalBlock.FACE;
    public static final BooleanProperty LARGE = BooleanProperty.create("large");

    public MagazineBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(3.5f, 3.0f)
                .requiresCorrectToolForDrops()
                .dynamicShape()   // TURRET: no shape while an active turret carries the rack (TK-022 live blocks)
                .noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(FACE, AttachFace.FLOOR)
                .setValue(LARGE, false)
                .setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED, false));
    }

    // TURRET (user 11-18: the rack feeds a turret's guns): on an active turret the rack stays this real block where it was
    // built - its store, its screen and its own cook-off go on as they are - while the turret's part shows and collides
    // its stand-in. So here: nothing drawn (state carried, set by the turret) and no shape.
    @Override
    @SuppressWarnings("deprecation")
    public @NotNull net.minecraft.world.phys.shapes.VoxelShape getShape(@NotNull BlockState state, @NotNull net.minecraft.world.level.BlockGetter level,
            @NotNull BlockPos pos, @NotNull net.minecraft.world.phys.shapes.CollisionContext context) {
        if (level instanceof Level l && com.yourname.radaraddon.turret.TurretFrames.live(l, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();
        return super.getShape(state, level, pos, context);
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(@NotNull BlockState state, @NotNull net.minecraft.world.level.BlockGetter level,
            @NotNull BlockPos pos, @NotNull net.minecraft.world.phys.shapes.CollisionContext context) {
        if (level instanceof Level l && com.yourname.radaraddon.turret.TurretFrames.live(l, pos)) return net.minecraft.world.phys.shapes.Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FACE, LARGE, com.yourname.radaraddon.turret.TurretRegistry.CARRIED);
    }

    @Override
    public BlockState getStateForPlacement(@NotNull BlockPlaceContext ctx) {
        for (Direction direction : ctx.getNearestLookingDirections()) {
            if (direction.getAxis() == Direction.Axis.Y) {
                return defaultBlockState()
                        .setValue(FACE, direction == Direction.UP ? AttachFace.CEILING : AttachFace.FLOOR)
                        .setValue(FACING, ctx.getHorizontalDirection())
                        .setValue(LARGE, false);
            }
            return defaultBlockState()
                    .setValue(FACE, AttachFace.WALL)
                    .setValue(FACING, direction.getOpposite())
                    .setValue(LARGE, false);
        }
        return defaultBlockState();
    }

    @Override
    public @NotNull BlockState rotate(@NotNull BlockState state, @NotNull Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(@NotNull BlockState state, @NotNull Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** 成型后按体积切换小型/大型药架模型，不改朝向。 */
    public static void syncLargeProperty(Level level, BlockPos pos, int volume) {
        BlockState st = level.getBlockState(pos);
        if (!st.hasProperty(LARGE)) return;
        boolean large = volume >= MagazineConfig.COOKOFF_MEDIUM_VOLUME;
        if (st.getValue(LARGE) == large) return;
        level.setBlock(pos, st.setValue(LARGE, large), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new MagazineBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (lvl, pos, st, be) -> {
            if (be instanceof MagazineBlockEntity mag) mag.serverTick();
        };
    }

    @Override
    public void onPlace(@NotNull BlockState state, @NotNull Level level,
                        @NotNull BlockPos pos, @NotNull BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!level.isClientSide && !oldState.is(this)) {
            reformAround(level, pos);
        }
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable net.minecraft.world.entity.LivingEntity placer, @NotNull net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || !stack.hasTag() || !(level.getBlockEntity(pos) instanceof MagazineBlockEntity mag)) return;
        var zone = mag.zone();
        if (zone == null && level instanceof net.minecraft.server.level.ServerLevel sl) {
            com.yourname.radaraddon.magazine.MagazineZones.onPlaced(sl, pos);
            zone = mag.zone();
        }
        if (zone == null) return;
        net.minecraft.nbt.ListTag list = stack.getTag().getList("MagBinds", 10);
        for (int i = 0; i < list.size(); i++) {
            com.yourname.radaraddon.magazine.MagazineMountBind b =
                    com.yourname.radaraddon.magazine.MagazineMountBind.load(list.getCompound(i));
            com.yourname.radaraddon.magazine.MagazineZones.claimMount(zone, b);
        }
        zone.dirty = true;
    }

    @Override
    public void onProjectileHit(@NotNull Level level, @NotNull BlockState state,
                                @NotNull BlockHitResult hit, @NotNull Projectile projectile) {
        if (level.isClientSide || projectile == null || hit == null) return;
        if (projectile instanceof rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile) {
            com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(hit.getBlockPos());
        }
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
                                          @NotNull BlockPos pos, @NotNull Player player,
                                          @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof MagazineBlockEntity mag)) return InteractionResult.PASS;
        var held = player.getItemInHand(hand);
        if (held.getItem().getDescriptionId().contains("wrench") && mag.zone() != null) {
            mag.zone().startRepair();
            return InteractionResult.SUCCESS;
        }

        MagazineBlockEntity controller = mag.getController();
        if (controller == null) return InteractionResult.PASS;
        BlockPos openPos = controller.getBlockPos();

        NetworkHooks.openScreen(sp, new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("container.radaraddon.ammo_magazine");
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return controller.createMenu(id, inv, p);
            }
        }, buf -> buf.writeBlockPos(openPos));

        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level,
                         @NotNull BlockPos pos, @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            int cause = com.yourname.radaraddon.magazine.MagazineBreakCause.take(pos);
            boolean violent = cause != 0 && !isMoving && !MagazineDamageHandler.isPlayerBreaking();
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof MagazineBlockEntity mag && level instanceof net.minecraft.server.level.ServerLevel sl) {
                var zone = mag.zone();
                if (violent && zone != null && !zone.detonated && zone.hasExplosiveStock()
                        && sl.getRandom().nextFloat() < zone.efficiency / 100f) {
                    MagazineCookoff.detonateZone(sl, zone, pos);
                }
                com.yourname.radaraddon.magazine.MagazineZones.onRemoved(sl, pos, mag.zoneId());
            }
            try {
                super.onRemove(state, level, pos, newState, isMoving);
                for (Direction d : Direction.values()) {
                    BlockPos n = pos.relative(d);
                    if (level.getBlockEntity(n) instanceof MagazineBlockEntity neighbor) {
                        neighbor.reform(level);
                    }
                }
            } finally {
                // BreakEvent 在真正移除前就结束，flag 须在 onRemove 里清
                if (MagazineDamageHandler.isPlayerBreaking()) {
                    MagazineDamageHandler.clearPlayerBreaking();
                }
            }
            return;
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    /** 从落点 BFS 整座结构并 applyForm；无需再扫邻居。 */
    private static void reformAround(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof MagazineBlockEntity self) {
            self.reform(level);
        }
    }
}
