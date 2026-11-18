package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-L1 (PL-027): the carousel autoloader block. No block model of its own (everything is drawn by its block entity
 * renderer, which turns with the turret - TK-022 "renderTurn"), so no {@code carried} state is needed: nothing un-turned is
 * drawn in place and the turret's stand-in cell has no model either. Live in an active turret (turret_live): empty shape, the
 * stand-in takes the hits / clicks (dynamicShape). Right click with a round puts it into a free cell. Top-level.
 */
public final class CrewAutoloaderBlock extends BaseEntityBlock {
    public CrewAutoloaderBlock() {
        super(Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().dynamicShape());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return TurretFrames.live(level, pos) ? Shapes.empty() : Shapes.block();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CrewAutoloaderBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == CrewContent.AUTOLOADER_BE ? (l, p, s, be) -> ((CrewAutoloaderBlockEntity) be).tick() : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CrewAutoloaderBlockEntity be)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (be.insertByHand(held)) {
            if (!player.getAbilities().instabuild) held.shrink(1);
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(Component.translatable("crew.radaraddon.autoloader_full"), true);
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof CrewAutoloaderBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, next, moving);
    }
}
