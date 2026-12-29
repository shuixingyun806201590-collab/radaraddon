package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.ForgeHooks;

/** North-west bottom is always the real block. Only this block has an item or loot table. */
final class SupplyModuleBlock extends Block {
    private static final IntegerProperty INDEX = IntegerProperty.create("part", 1, 7);
    private static final BooleanProperty FUEL = BooleanProperty.create("fuel");

    private static Properties properties() {
        return Properties.of().strength(3F, 6F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK);
    }

    SupplyModuleBlock() { super(properties().randomTicks()); }

    static BlockPos offset(BlockPos pos, int index, int sign) {
        return pos.offset((index & 1) * sign, ((index >> 1) & 1) * sign, ((index >> 2) & 1) * sign);
    }

    private static BlockState part(BlockState anchor, int index) {
        return FactoryBlocks.PART.get().defaultBlockState().setValue(INDEX, index)
                .setValue(FUEL, anchor.is(FactoryBlocks.FUEL.get()));
    }

    private static boolean loaded(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel && !level.restoringBlockSnapshots) {
            for (int i = 1; i <= 7; i++) {
                BlockPos cell = offset(pos, i, 1);
                if (loaded(level, cell) && level.getBlockState(cell) == part(state, i)) level.removeBlock(cell, false);
            }
        }
        super.onRemove(state, level, pos, next, moving);
    }

    /** A missing fragment may have been broken while the anchor chunk was unloaded. */
    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        tick(state, level, pos, random);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        for (int i = 1; i <= 7; i++) {
            BlockPos cell = offset(pos, i, 1);
            if (loaded(level, cell) && level.getBlockState(cell) != part(state, i)) {
                if (level.getBlockState(pos) == state) level.destroyBlock(pos, true);
                return;
            }
        }
    }

    static final class ModuleItem extends BlockItem {
        ModuleItem(Block block) { super(block, new Properties().stacksTo(1)); }

        @Override protected boolean placeBlock(BlockPlaceContext context, BlockState anchor) {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            Player player = context.getPlayer();
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !loaded(level, pos)) return false;
            CollisionContext collision = player == null ? CollisionContext.empty() : CollisionContext.of(player);
            for (int i = 1; i <= 7; i++) {
                BlockPos cell = offset(pos, i, 1);
                if (!loaded(level, cell) || !level.getWorldBorder().isWithinBounds(cell)
                        || !level.getBlockState(cell).isAir() || !level.isUnobstructed(part(anchor, i), cell, collision)
                        || (player != null && (!level.mayInteract(player, cell)
                        || !player.mayUseItemAt(cell, context.getClickedFace(), context.getItemInHand())))) return false;
            }
            // Forge captures all eight writes for the same multi-place event. Never replace a neighbour.
            int i = 1;
            for (; i <= 7; i++) {
                BlockPos cell = offset(pos, i, 1);
                if (!level.getBlockState(cell).isAir() || !level.setBlock(cell, part(anchor, i), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
                    break;
            }
            if (i == 8 && super.placeBlock(context, anchor)) return true;
            for (int j = 1; j < i; j++) {
                BlockPos cell = offset(pos, j, 1);
                if (level.getBlockState(cell) == part(anchor, j)) level.removeBlock(cell, false);
            }
            return false;
        }
    }

    static final class Part extends Block {
        Part() { super(properties().noLootTable().randomTicks()); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(INDEX, FUEL);
        }

        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

        private static Block primary(BlockState state) {
            return state.getValue(FUEL) ? FactoryBlocks.FUEL.get() : FactoryBlocks.MATERIALS.get();
        }

        @Override public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
            return new ItemStack(primary(state));
        }

        @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(state, level, pos, next, moving);
            if (state == next || !(level instanceof ServerLevel server) || level.restoringBlockSnapshots) return;
            BlockPos master = offset(pos, state.getValue(INDEX), -1);
            // Let explosions and bulk edits finish before deciding whether the remaining structure is incomplete.
            if (loaded(level, master) && level.getBlockState(master).is(primary(state)))
                server.scheduleTick(master, primary(state), 1);
        }

        @Override public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                                     boolean harvest, FluidState fluid) {
            BlockPos master = offset(pos, state.getValue(INDEX), -1);
            if (!loaded(level, master)) return false;
            if (level.getBlockState(master).is(primary(state)) && player instanceof ServerPlayer sp) {
                if (!level.mayInteract(player, master)
                        || player.blockActionRestricted(level, master, sp.gameMode.getGameModeForPlayer())
                        || ForgeHooks.onBlockBreakEvent(level, sp.gameMode.getGameModeForPlayer(), sp, master) < 0)
                    return false;
                // Protection callbacks can change the world. Never destroy whatever replaced our anchor.
                if (level.getBlockState(pos) != state || !level.getBlockState(master).is(primary(state))) return false;
                return level.destroyBlock(master, harvest && !player.isCreative(), player);
            }
            return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
        }

        @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            BlockPos master = offset(pos, state.getValue(INDEX), -1);
            if (loaded(level, master) && !level.getBlockState(master).is(primary(state)) && level.getBlockState(pos) == state)
                level.removeBlock(pos, false);
        }
    }
}
