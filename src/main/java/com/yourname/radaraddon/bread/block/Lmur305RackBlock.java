package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.bread.cannon.RackLoadMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Loaded forms of rack and mixedrack. Only the quad has a count property. */
public class Lmur305RackBlock extends RackBlock {
    public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 4);

    public static Lmur305RackBlock quad() {
        return new Lmur305QuadRackBlock();
    }

    public static int rounds(BlockState state) {
        return state.hasProperty(COUNT) ? state.getValue(COUNT) : 1;
    }

    /** Match SINGLE and SLOTS in gen_lmur_305.py. Release lower rails before upper rails. */
    public static Vec3 railCenter(BlockState state, BlockPos pos, int shift) {
        Direction forward = state.getValue(FACING);
        Direction right = forward.getClockWise();
        int rail = state.hasProperty(COUNT) ? rounds(state) : 0;
        double lateral = rail == 0 ? 0 : (rail % 2 == 0 ? -6 : 6);
        double height = rail == 0 ? 7.4 : (rail <= 2 ? 7.9 : -2.1);
        return Vec3.atBottomCenterOf(pos).add(
                (right.getStepX() * lateral + forward.getStepX() * .25 + RackVisualShift.unpackX(shift)) / 16,
                (height + RackVisualShift.unpackY(shift)) / 16,
                (right.getStepZ() * lateral + forward.getStepZ() * .25 + RackVisualShift.unpackZ(shift)) / 16);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        // Never run the old empty-rack fallback on an already loaded rail.
        return RackLoadMap.tryPlayerReload(level, pos, player, hand)
                ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        if (defaultBlockState().hasProperty(COUNT)) {
            var tag = stack.getTagElement("BlockStateTag");
            int count = tag == null ? 4 : COUNT.getValue(tag.getString(COUNT.getName())).orElse(4);
            lines.add(Component.translatable("block.radaraddon.lmur_305_quad_rack.rounds", count));
        }
        lines.add(Component.translatable("item.radaraddon.lmur_305.modes"));
    }
}

final class Lmur305QuadRackBlock extends Lmur305RackBlock {
    Lmur305QuadRackBlock() {
        registerDefaultState(defaultBlockState().setValue(COUNT, 4));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(COUNT);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.block(); // Match mixedrack's full selection box, with no collision.
    }
}
