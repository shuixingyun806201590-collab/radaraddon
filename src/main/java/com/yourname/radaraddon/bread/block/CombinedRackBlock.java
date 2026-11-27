package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.bread.cannon.RackLoadMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public class CombinedRackBlock extends RackBlock {
    private static final List<EnumProperty<RackRound>> RAILS = List.of(
            EnumProperty.create("rail1", RackRound.class), EnumProperty.create("rail2", RackRound.class),
            EnumProperty.create("rail3", RackRound.class), EnumProperty.create("rail4", RackRound.class));

    public static CombinedRackBlock triple() { return new TripleRackBlock(); }
    public static CombinedRackBlock quad() { return new QuadRackBlock(); }
    public int capacity() { return 2; }

    public CombinedRackBlock() {
        BlockState state = defaultBlockState();
        for (int i = 0; i < capacity(); i++) state = state.setValue(RAILS.get(i), RackRound.EMPTY);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        for (int i = 0; i < capacity(); i++) builder.add(RAILS.get(i));
    }

    public RackRound round(BlockState state, int rail) {
        return rail < 1 || rail > capacity() ? RackRound.EMPTY : state.getValue(RAILS.get(rail - 1));
    }

    public BlockState remove(BlockState state, int rail) {
        return state.setValue(RAILS.get(rail - 1), RackRound.EMPTY);
    }

    public BlockState insert(BlockState state, ItemStack stack) {
        RackRound round = RackRound.of(stack);
        if (round == RackRound.EMPTY) return null;
        for (int i = 0; i < capacity(); i++)
            if (state.getValue(RAILS.get(i)) == RackRound.EMPTY) return state.setValue(RAILS.get(i), round);
        return null;
    }

    public LaserPodRackScan.Slot snapshot(BlockState state, BlockPos pos) {
        int rails = 0, count = 0;
        byte kind = RackRound.EMPTY.kind;
        for (int i = 1; i <= capacity(); i++) {
            RackRound round = round(state, i);
            rails |= round.kind << (8 * (i - 1));
            if (round == RackRound.EMPTY) continue;
            if (count == 0) kind = round.kind;
            if (round.kind == kind) count++;
        }
        return new LaserPodRackScan.Slot(pos, count > 0, count, kind, rails);
    }

    // Pixel-space centers of the payloads in the north-facing V2.1 model.
    private static final double[][] RAIL_X = {
        {2.0, 14.0},
        {-3.613961, 19.613961, 8.0},
        {-3.613961, 19.613961, -1.100048, 17.100048}
    };
    private static final double[][] RAIL_Y = {
        {2.5, 2.5},
        {5.4466991, 5.4466991, -4.0},
        {5.4466991, 5.4466991, -4.0849936, -4.0849936}
    };

    public float railRoll(int rail) {
        if (capacity() == 2 || capacity() == 3 && rail == 3) return 0;
        float angle = rail <= 2 ? 45 : 22.5f;
        return rail % 2 == 1 ? -angle : angle;
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new com.yourname.radaraddon.bread.block.entity.CombinedRackBlockEntity(pos, state);
    }

    public Vec3 railCenter(BlockState state, BlockPos pos, int rail, int shift) {
        double x = RAIL_X[capacity() - 2][rail - 1];
        double y = RAIL_Y[capacity() - 2][rail - 1];
        Direction right = state.getValue(FACING).getClockWise();
        return Vec3.atBottomCenterOf(pos).add((right.getStepX() * (x - 8) + RackVisualShift.unpackX(shift)) / 16,
                (y + RackVisualShift.unpackY(shift)) / 16, (right.getStepZ() * (x - 8) + RackVisualShift.unpackZ(shift)) / 16);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.BlockGetter level,
            List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        lines.add(net.minecraft.network.chat.Component.translatable("block.radaraddon.combined_rack.loading"));
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return RackLoadMap.tryPlayerReload(level, pos, player, hand) ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block other, BlockPos from, boolean moving) {
        if (!(level instanceof ServerLevel server) || level.getBlockEntity(pos) == null) return;
        var be = level.getBlockEntity(pos);
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == be.getPersistentData().getBoolean("CombinedRackPowered")) return;
        be.getPersistentData().putBoolean("CombinedRackPowered", powered);
        be.setChanged();
        if (powered) LaserPodRackScan.fire(server, pos);
    }
}

final class TripleRackBlock extends CombinedRackBlock {
    @Override public int capacity() { return 3; }
}

final class QuadRackBlock extends CombinedRackBlock {
    @Override public int capacity() { return 4; }
}
