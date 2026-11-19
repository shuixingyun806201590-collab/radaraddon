package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b magazine = the ammo box block {@code rotary_ammo_box} (ROT-1's look and joins: frame only on exposed edges; PORT is
 * ROT-1's belt outlet, never set here). Holds {@link GiantAmmoBoxBlockEntity#CAPACITY} CBCMS standard shells (2x2 lying along
 * the gun axis). Right-click with shells: load; empty hand: count; sneak + empty hand: take one out. Hoppers / funnels work.
 */
public class GiantAmmoBoxBlock extends Block implements EntityBlock {
    public static final BooleanProperty PORT = BooleanProperty.create("port");

    public GiantAmmoBoxBlock(Properties p) {
        super(p);
        BlockState s = stateDefinition.any().setValue(PORT, false);
        for (BooleanProperty b : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(b, false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(PORT);
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(b::add);
    }

    static BlockState joined(BlockState s, BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.values())
            s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), level.getBlockState(pos.relative(d)).getBlock() instanceof GiantAmmoBoxBlock);
        return s;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return joined(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor level, BlockPos pos, BlockPos np) {
        return s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), n.getBlock() instanceof GiantAmmoBoxBlock);
    }

    @Override
    public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof GiantAmmoBoxBlockEntity box)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!held.isEmpty()) {
            if (!GiantShells.isShell(held)) {
                player.displayClientMessage(Component.literal("弹药库只装 CBCMS 标准炮弹"), true);
                return InteractionResult.CONSUME;
            }
            int put = box.insert(held, player.isCreative());
            player.displayClientMessage(Component.literal(put > 0 ? "装入 " + put + " 发（这块 " + box.count() + "/" + GiantAmmoBoxBlockEntity.CAPACITY + "）"
                    : "这块弹药库满了（" + GiantAmmoBoxBlockEntity.CAPACITY + " 发）"), true);
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown()) {
            ItemStack out = box.takeOne();
            if (!out.isEmpty() && !player.getInventory().add(out)) player.drop(out, false);
        }
        player.displayClientMessage(Component.literal("弹药库：这块 " + box.count() + "/" + GiantAmmoBoxBlockEntity.CAPACITY + " 发"), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        // moving = a contraption / piston carries it (the shells go with it): dropping them here would duplicate them
        if (!s.is(ns.getBlock()) && !moving && level.getBlockEntity(pos) instanceof GiantAmmoBoxBlockEntity box) box.dropAll();
        super.onRemove(s, level, pos, ns, moving);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new GiantAmmoBoxBlockEntity(pos, s);
    }
}
