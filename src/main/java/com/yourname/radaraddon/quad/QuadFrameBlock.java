package com.yourname.radaraddon.quad;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import java.util.List;

public final class QuadFrameBlock extends Block implements EntityBlock,
        rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock {
    @Override public MountedQuadContraption getCannonContraption() { return new MountedQuadContraption(); }
    @Override public Direction getFacing(BlockState state) { return state.getValue(FACING); }
    @Override public rbasamoyai.createbigcannons.crafting.casting.CannonCastShape getCannonShape() {
        return rbasamoyai.createbigcannons.crafting.casting.CannonCastShape.MEDIUM;
    }
    @Override public boolean isComplete(BlockState state) { return true; }

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty TIP = net.minecraft.world.level.block.state.properties.BooleanProperty.create("tip");
    private static final VoxelShape[] RAILS = new VoxelShape[3];
    static {
        for (Direction.Axis axis : Direction.Axis.values()) {
            VoxelShape rails = Shapes.empty();
            for (int a : new int[]{0, 15}) for (int b : new int[]{0, 15}) {
                rails = Shapes.or(rails, switch (axis) {
                    case X -> box(0, a, b, 16, a + 1, b + 1);
                    case Y -> box(a, 0, b, a + 1, 16, b + 1);
                    case Z -> box(a, b, 0, a + 1, b + 1, 16);
                });
            }
            RAILS[axis.ordinal()] = rails;
        }
    }

    public QuadFrameBlock() {
        super(Properties.of().strength(3.5F).sound(SoundType.METAL).noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(TIP, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, TIP); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState support = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite()));
        Direction face = support.is(this) ? support.getValue(FACING) : ctx.getNearestLookingDirection();
        return defaultBlockState().setValue(FACING, face);
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return RAILS[state.getValue(FACING).getAxis().ordinal()];
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return Shapes.block(); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new QuadFrameEntity(pos, state); }

    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("quad.radaraddon.assembly"));
        lines.add(Component.translatable("quad.radaraddon.load"));
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        boolean gpsTool = stack.is(MianbaosModernwarfareModItems.COORDINATECHANGER.get());
        if (!stack.isEmpty() && !(stack.getItem() instanceof QuadPartItem) && !gpsTool) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(level)
                || !(level.getBlockEntity(pos) instanceof QuadFrameEntity frame)) return InteractionResult.PASS;
        int slot = QuadSlots.slot(state.getValue(FACING), pos, hit.getLocation());
        return interact(new QuadMount(server,null,pos),slot,player,hand);
    }

    public static InteractionResult interact(QuadMount mount,int slot,Player player,InteractionHand hand) {
        var frame=mount.frame();
        if(frame==null || slot<0 || slot>3 || !player.isAlive() || player.isSpectator()) return InteractionResult.PASS;
        ItemStack stack=player.getItemInHand(hand);
        boolean gpsTool=stack.is(MianbaosModernwarfareModItems.COORDINATECHANGER.get());
        if(!stack.isEmpty() && !(stack.getItem() instanceof QuadPartItem) && !gpsTool) return InteractionResult.PASS;
        QuadPart current = frame.part(slot);
        if (!player.mayBuild()) return InteractionResult.FAIL;
        if (stack.getItem() instanceof QuadPartItem module) {
            if (current != null) tell(player, "occupied", slot + 1);
            else {
                mount.part(slot, module.part);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
        } else if (gpsTool) {
            CompoundTag tag = stack.getTag();
            if (current != QuadPart.GPS) tell(player, "need_gps", slot + 1);
            else if (tag == null || !tag.contains("x坐标", Tag.TAG_ANY_NUMERIC) || !tag.contains("y坐标", Tag.TAG_ANY_NUMERIC)
                    || !tag.contains("z坐标", Tag.TAG_ANY_NUMERIC)) tell(player, "no_point");
            else {
                Vec3 point = new Vec3(tag.getDouble("x坐标"), tag.getDouble("y坐标"), tag.getDouble("z坐标"));
                if (!Double.isFinite(point.lengthSqr())) tell(player, "no_point");
                else {
                    mount.target(slot, point);
                    tell(player, "point", slot + 1, BlockPos.containing(point).toShortString());
                }
            }
        } else if (player.isShiftKeyDown() && current != null) {
            mount.part(slot, null);
            if (!player.getAbilities().instabuild) player.getInventory().placeItemBackInInventory(new ItemStack(QuadRegistry.item(current)));
        } else if (current == QuadPart.ENGINE) {
            if(!com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(mount.level(),mount.original()))
                tell(player, QuadAssembly.fire(mount,slot,player), slot + 1);
        } else if (frame.target(slot) != null) {
            tell(player, "point", slot + 1, BlockPos.containing(frame.target(slot)).toShortString());
        } else {
            tell(player, "slot", slot + 1, current == null ? Component.translatable("quad.radaraddon.empty") : QuadRegistry.item(current).getDescription());
        }
        return InteractionResult.CONSUME;
    }

    private static void tell(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("quad.radaraddon." + key, args), true);
    }

    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(level)
                || !(level.getBlockEntity(pos) instanceof QuadFrameEntity frame) || !frame.powerRose(level.hasNeighborSignal(pos))) return;
        if(com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(server,pos)) return;
        QuadAssembly.fireNext(server, frame);
    }

    @Override public void onRemove(BlockState old, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!old.is(replacement.getBlock()) && level instanceof ServerLevel && VsPhysics.isLiveLevel(level)
                && level.getBlockEntity(pos) instanceof QuadFrameEntity frame) {
            for (int i = 0; i < 4; i++) if (frame.part(i) != null)
                popResource(level, pos, new ItemStack(QuadRegistry.item(frame.part(i))));
        }
        super.onRemove(old, level, pos, replacement, moving);
    }
}
