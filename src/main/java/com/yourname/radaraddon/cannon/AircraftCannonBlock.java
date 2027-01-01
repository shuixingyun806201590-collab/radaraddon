package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

public class AircraftCannonBlock extends BaseEntityBlock implements IWrenchTunableMount {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final int SHIFT_LIMIT = 72;
    private final VoxelShape[] barrels = new VoxelShape[6];

    public final AircraftCannonProfile profile;

    public AircraftCannonBlock(Properties properties, AircraftCannonProfile profile) {
        super(properties);
        this.profile = profile;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        for (Direction d : Direction.values()) {
            BlockState state = defaultBlockState().setValue(FACING, d);
            barrels[d.ordinal()] = switch (profile) {
                case BELLY_30 -> BellyTurretCannonBlock.BASE;
                case ROTARY_20 -> segment(state, -18, 18, 2.25);
                case HEAVY -> segment(state, -22, 22, 3.75);
                case TWIN -> {
                    var shift = Vec3.atLowerCornerOf(IWrenchTunableMount.right(d).getNormal()).scale(1.7/16);
                    var tube = segment(state, -20, 20, 1.2);
                    yield Shapes.or(tube.move(shift.x, shift.y, shift.z), tube.move(-shift.x, -shift.y, -shift.z));
                }
                case SINGLE_57 -> Shapes.or(segment(state, -40, -34, 4.2), segment(state, -34, -28, 3.6),
                        segment(state, -28, -22, 2.8), segment(state, -22, 4, 1.8),
                        segment(state, 4, 32, 1.55), segment(state, 32, 40, 1.8));
                case SINGLE_75 -> {
                    Vec3 up = Vec3.atLowerCornerOf(IWrenchTunableMount.right(d).getNormal())
                            .cross(Vec3.atLowerCornerOf(d.getNormal()));
                    var lug = IWrenchTunableMount.axial(state, 33.44, 35.92, .48, .385)
                            .move(.5, .5, .5).move(up.scale(1.725/16));
                    yield Shapes.or(segment(state, -37, -29, 4.2), segment(state, -29, -21, 3.8),
                            segment(state, -21, -13, 3.4), segment(state, -13, -5.69, 3),
                            segment(state, -5.69, 12, 2.24), segment(state, 12, 32, 1.9),
                            segment(state, 32, 37, 1.7), Shapes.create(lug));
                }
                case SINGLE_40 -> {
                    Vec3 up = Vec3.atLowerCornerOf(IWrenchTunableMount.right(d).getNormal())
                            .cross(Vec3.atLowerCornerOf(d.getNormal()));
                    var cylinder = segment(state, -23, -5, 1.2);
                    yield Shapes.or(segment(state, -23, -5, 1.6), segment(state, -5, 4, 1.49),
                            segment(state, 4, 17, 1.34), segment(state, 17, 23, 1.6),
                            cylinder.move(-2.8*up.x/16, -2.8*up.y/16, -2.8*up.z/16));
                }
                case SINGLE_30 -> Shapes.or(segment(state, -20, -13, 2), segment(state, -13, 0, 1.7),
                        segment(state, 0, 14, 1.5), segment(state, 14, 20, 1.65));
                case HMG_127 -> Shapes.or(segment(state, -12.5, 10.75, 1.15), segment(state, 10.75, 12.5, .68));
                case SINGLE_20 -> Shapes.or(segment(state, -18, -12, 1.5), segment(state, -12, 0, 1.2),
                        segment(state, 0, 13, 1.05), segment(state, 13, 18, 1.15));
            };
        }
    }

    private VoxelShape segment(BlockState state, double back, double front, double radius) {
        return Shapes.create(IWrenchTunableMount.axial(state, back, front, radius, radius).move(.5, .5, .5));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return AircraftCannonBlockEntity.create(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, AircraftCannonRegistry.GUN_BE.get(), AircraftCannonBlockEntity::tick);
    }

    @Override public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return !(this instanceof BellyTurretCannonBlock);
    }

    @Override public boolean syncCollision() { return true; }
    @Override public boolean syncMuzzle() { return true; }
    @Override public int range(BlockState state, Direction.Axis axis) {
        return SHIFT_LIMIT;
    }
    @Override public AABB mountBounds(BlockState state) {
        return barrels[state.getValue(FACING).ordinal()].bounds().move(-.5, -.5, -.5);
    }
    @Override public AABB embeddedBounds(BlockState state) {
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(state.getValue(FACING)).getNormal());
        Vec3 up = right.cross(Vec3.atLowerCornerOf(state.getValue(FACING).getNormal()));
        // Visual extents only. Include the feed elbow in the guide without adding rear collision.
        return switch (profile) {
            case SINGLE_75 -> IWrenchTunableMount.axial(state, -65, -37, 6.62, 8.92)
                    .move(right.scale(1.64/16)).move(up.scale(-3.64/16));
            case SINGLE_57 -> IWrenchTunableMount.axial(state, -62, -40, 6.075, 7.86)
                    .move(right.scale(2.285/16)).move(up.scale(3.755/16));
            case SINGLE_40 -> IWrenchTunableMount.axial(state, -55, -23, 5.605, 7.645)
                    .move(right.scale(2.105/16)).move(up.scale(3.645/16));
            case HMG_127 -> IWrenchTunableMount.axial(state, -27.5, -12.5, 2.58, 3.535)
                    .move(right.scale(.71/16)).move(up.scale(1.715/16));
            case SINGLE_30 -> IWrenchTunableMount.axial(state, -42, -20, 6.375, 4.25).move(right.scale(2.625/16));
            case HEAVY -> IWrenchTunableMount.axial(state, -74, -22, 8.94, 10.115)
                    .move(right.scale(.94/16)).move(up.scale(2.115/16));
            case TWIN -> IWrenchTunableMount.axial(state, -54, -20, 5.25, 2.57).move(right.scale(1.75/16));
            case ROTARY_20 -> IWrenchTunableMount.axial(state, -36, -18, 3.985, 4.78)
                    .move(right.scale(1.235/16)).move(up.scale(.78/16));
            default -> IWrenchTunableMount.axial(state, -36, -18, 4.125, 3.25).move(right.scale(1.375/16));
        };
    }
    @Override public Vec3 muzzleOffset(BlockState state) {
        return Vec3.atLowerCornerOf(state.getValue(FACING).getNormal()).scale(profile.halfLength/16d);
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Vec3 v = RackVisualShift.offset(level, pos);
        VoxelShape barrel = barrels[state.getValue(FACING).ordinal()];
        return v == Vec3.ZERO ? barrel : barrel.move(v.x, v.y, v.z);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape barrel = getCollisionShape(state, level, pos, context);
        // Always retain a small selectable mounting point when the entire barrel has been moved out of this cell.
        return Shapes.or(barrel, box(5, 5, 5, 11, 11, 11));
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        var drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof AircraftCannonBlockEntity gun
                && gun.feedReserveRounds() > 0) {
            // The gun loot table carries the belt. Return its loose box only if the gun drops.
            for (ItemStack dropped : drops) if (dropped.is(asItem())) {
                var tag = BlockItem.getBlockEntityData(dropped);
                if (tag != null && tag.contains("feedReserveRounds")) break;
                var result = new java.util.ArrayList<>(drops);
                result.add(CannonSupplyItem.partial(gun.feedReserveType(), gun.feedReserveRounds()));
                return result;
            }
        }
        return drops;
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.isEmpty() && !(stack.getItem() instanceof CannonSupplyItem)) return InteractionResult.PASS;
        if (stack.getItem() instanceof CannonSupplyItem supply && !profile.accepts(supply.type)) {
            if (!level.isClientSide)
                player.displayClientMessage(Component.translatable("tooltip.radaraddon.cannon_vt_unsupported"), true);
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide && VsPhysics.isLiveLevel(level)
                && ExistingBlockEntities.get(level, pos) instanceof AircraftCannonBlockEntity gun) {
            if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                    && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                CannonSettingsNetwork.open(sp, gun);
                return InteractionResult.CONSUME;
            }
            if (!stack.isEmpty() && gun.rounds() >= profile.capacity) {
                player.displayClientMessage(Component.translatable("tooltip.radaraddon.cannon_full"), true);
                return InteractionResult.CONSUME;
            }
            if (player.mayBuild()) {
                if (!stack.isEmpty()) gun.refill(player, stack);
                else if (player.isShiftKeyDown() && hand == InteractionHand.MAIN_HAND) gun.unload(player);
            }
            var message = status(gun.rounds(), gun.nextAmmo());
            if (profile.thermal()) {
                var temp = Component.translatable("tooltip.radaraddon.cannon_heat", gun.heat(), profile.threshold);
                temp.withStyle(gun.heat() >= profile.warning ? net.minecraft.ChatFormatting.YELLOW : net.minecraft.ChatFormatting.GRAY);
                if (gun.cooling() > 0)
                    temp = Component.translatable("tooltip.radaraddon.cannon_cooling", (gun.cooling()+19)/20)
                            .withStyle(net.minecraft.ChatFormatting.RED);
                message.append(temp);
            }
            player.displayClientMessage(message, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private net.minecraft.network.chat.MutableComponent status(int left, CannonAmmo type) {
        return Component.translatable("tooltip.radaraddon.cannon_ammo", left, profile.capacity,
                type == null ? "—" : type.label);
    }

    @Override public void appendHoverText(ItemStack stack, BlockGetter world, List<Component> lines, TooltipFlag flag) {
        var data = BlockItem.getBlockEntityData(stack);
        int left = data == null || !data.contains("ammo") ? profile.capacity :
                Math.max(0, Math.min(profile.capacity, data.getInt("ammo")));
        byte[] belt = data == null ? null : data.getByteArray("belt");
        lines.add(status(left, left == 0 ? null : belt != null && belt.length >= left
                ? CannonAmmo.decode(belt[0]) : left % 2 == 0 ? CannonAmmo.HEI : CannonAmmo.API));
        lines.add(Component.translatable("tooltip.radaraddon.cannon_fire", profile.rpm()));
        lines.add(Component.translatable("tooltip.radaraddon.cannon_belt"));
        lines.add(Component.translatable("tooltip.radaraddon.cannon_mount"));
    }
}
