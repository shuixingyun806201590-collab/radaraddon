package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-L1 (PL-027): the carousel autoloader, a 3 x 3 x 1 footprint (user 11-18: "这种起码都有3x3x1那么大"; the 4 x 4 x 1 is
 * {@link CrewAutoloaderLargeBlock}, same code). v4 (user 11-18: "车体层不行 因为炮塔结构的问题 必须加在上面 … 得加到组成炮塔结构的方块的
 * 上面一层"): it stands ON the turret structure and turns with the turret - a turret_live block (TK-022: it stays a real block
 * where it was built, its parts are drawn turned with the turret, its shape is empty while live; the turret part holds
 * stand-ins). The footprint is a RING round a hollow centre ({@link CrewAutoloaderRules#hollow}: the 3 x 3's centre cell, the
 * 4 x 4's inner 2 x 2) that the turret's column (the trunnion's stand) passes through; hollow cells are never placed and may
 * hold any block. One block with a {@code part} state; the controller ({@link CrewAutoloaderRules#controller}: the ring cell at
 * (0, -1) from the hollow's first cell) carries the block entity (storage, cycle, drawing), the other ring cells only point at
 * it. The item ({@link CrewAutoloaderItem}) centres it on the turret column near the spot pointed at. Breaking (or blowing up)
 * any cell removes every ring cell and drops ONE item (loot: controller only) plus the rounds inside (its block entity).
 * <p>
 * No block model (drawn by the controller's block entity renderer). It lets light through (its cells are mostly open
 * machinery; a dark cell would draw the parts black). Blown up with rounds aboard while not live it cooks off (TURRET's
 * charge rule: TurretAmmo units -> TurretCookoff.power); on an active turret TURRET counts it as a live store. Right click any
 * cell with a round: into a free carousel cell. Top-level.
 */
public class CrewAutoloaderBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, CrewAutoloaderRules.PARTS - 1);

    public CrewAutoloaderBlock() {
        super(Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().dynamicShape());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(partProp(), ctrl()));
    }

    /** User 11-18: the 3 x 3 (this class) and the 4 x 4 ({@link CrewAutoloaderLargeBlock}) share everything but the size. */
    public int size() {
        return CrewAutoloaderRules.SMALL;
    }

    /** The part state (0..size²-1); a property of its own per size (called from Block's constructor: a static field only). */
    public IntegerProperty partProp() {
        return PART;
    }

    /** The controller's part index (a ring cell). */
    public final int ctrl() {
        return CrewAutoloaderRules.controller(size());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, partProp());
    }

    /** The controller cell of the autoloader {@code state} at {@code pos} belongs to. */
    public static BlockPos center(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof CrewAutoloaderBlock)) return pos;
        return hollowStart(pos, state).offset(CrewAutoloaderRules.CTRL_DX, 0, CrewAutoloaderRules.CTRL_DZ);
    }

    /** The hollow's first cell C of the autoloader {@code state} at {@code pos} belongs to (every part offset is from C). */
    public static BlockPos hollowStart(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof CrewAutoloaderBlock b)) return pos;
        int[] o = CrewAutoloaderRules.partOffset(b.size(), state.getValue(b.partProp()));
        return pos.offset(-o[0], 0, -o[1]);
    }

    /** The size of the autoloader this state belongs to (3 for anything else). */
    public static int sizeOf(BlockState state) {
        return state.getBlock() instanceof CrewAutoloaderBlock b ? b.size() : CrewAutoloaderRules.SMALL;
    }

    /**
     * The placement context's spot is the CONTROLLER cell ({@link CrewAutoloaderItem} moves it there from the spot pointed at):
     * every other ring cell must be free / replaceable (the hollow ones are not looked at), else refused with a hint.
     */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos c = ctx.getClickedPos().offset(-CrewAutoloaderRules.CTRL_DX, 0, -CrewAutoloaderRules.CTRL_DZ);
        boolean[] free = new boolean[CrewAutoloaderRules.parts(size())];
        for (int p = 0; p < free.length; p++) {
            if (CrewAutoloaderRules.hollowPart(size(), p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size(), p);
            BlockPos at = c.offset(o[0], 0, o[1]);
            free[p] = p == ctrl() || level.isInWorldBounds(at) && level.getBlockState(at).canBeReplaced(ctx);
        }
        if (!CrewAutoloaderRules.footprintFree(size(), free)) {
            Player pl = ctx.getPlayer();
            if (pl != null && !level.isClientSide()) pl.displayClientMessage(Component.translatable(
                    size() == CrewAutoloaderRules.LARGE ? "crew.radaraddon.autoloader_no_room_large" : "crew.radaraddon.autoloader_no_room"), true);
            return null;
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()).setValue(partProp(), ctrl());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || state.getValue(partProp()) != ctrl()) return;
        BlockPos c = hollowStart(pos, state);
        for (int p = 0; p < CrewAutoloaderRules.parts(size()); p++) {
            if (p == ctrl() || CrewAutoloaderRules.hollowPart(size(), p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size(), p);
            level.setBlock(c.offset(o[0], 0, o[1]), state.setValue(partProp(), p), Block.UPDATE_ALL);
        }
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    /** v4 (TK-022 turret_live): no shape at its built cell while its turret is active - the turret part's stand-in has it. */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return com.yourname.radaraddon.turret.TurretFrames.live(level, pos) ? Shapes.empty() : Shapes.block();
    }

    /** v3 (user 11-18 "一大块黑的"): light passes the carousel's cells, so the parts drawn in them are lit. */
    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 0;
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(partProp()) == ctrl() ? new CrewAutoloaderBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == CrewContent.AUTOLOADER_BE ? (l, p, s, be) -> ((CrewAutoloaderBlockEntity) be).tick() : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(center(pos, state)) instanceof CrewAutoloaderBlockEntity be)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (be.insertByHand(held)) {
            if (!player.getAbilities().instabuild) held.shrink(1);
            return InteractionResult.CONSUME;
        }
        String wrong = be.wrongKind(held);                                  // LOADER-OPEN-1 3.5: one kind per carousel
        if (wrong == null) wrong = com.yourname.radaraddon.crew.CrewAmmoStore.notRoundHint(held);   // user 12-02: not "full" for a non-round
        player.displayClientMessage(Component.translatable(wrong != null ? wrong : "crew.radaraddon.autoloader_full"), true);
        return InteractionResult.CONSUME;
    }

    /**
     * A player breaks any cell: the whole autoloader goes. Only here and on explosions - NOT in {@code onRemove}: a VS ship
     * assembly / Create move removes the cells one by one through onRemove too (bench run 11-18: a part's onRemove took the
     * centre with it during {@code createNewShipWithBlocks}, the autoloader never reached the ship). The centre is destroyed with
     * its drops (its loot is the one item; its own onRemove drops the rounds), the other parts are cleared without loot.
     */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) removeAll(level, pos, state, !player.getAbilities().instabuild);
        super.playerWillDestroy(level, pos, state, player);
    }

    /** Guards the cook-off's own explosion from cooking off again. */
    private static boolean cooking;

    /**
     * Blown up: with rounds aboard the carousel cooks off (user 11-18 "会殉爆"; TURRET's rule: TurretAmmo units ->
     * TurretCookoff.power), the rounds are gone; else the whole carousel goes as when broken.
     */
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        if (!level.isClientSide() && !cooking && level.getBlockEntity(center(pos, state)) instanceof CrewAutoloaderBlockEntity be) {
            net.minecraftforge.items.IItemHandler h = be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, null).orElse(null);
            double units = h == null ? 0 : com.yourname.radaraddon.turret.TurretAmmo.units(h);
            if (units > 0) {
                com.yourname.radaraddon.turret.TurretAmmo.consume(h);
                double power = com.yourname.radaraddon.turret.TurretCookoff.power(units);
                com.yourname.radaraddon.crew.CrewSeats.log("autoloader %s: COOK-OFF %.1f units -> power %.1f", be.getBlockPos().toShortString(), units, power);
                BlockPos c = be.getBlockPos();
                cooking = true;
                try {
                    removeAll(level, pos, state, false);
                    level.explode(null, c.getX() + 0.5, c.getY() + 0.7, c.getZ() + 0.5, (float) power, Level.ExplosionInteraction.BLOCK);
                } finally {
                    cooking = false;
                }
                super.onBlockExploded(state, level, pos, explosion);
                return;
            }
        }
        if (!level.isClientSide()) removeAll(level, pos, state, true);
        super.onBlockExploded(state, level, pos, explosion);
    }

    /** Every other ring cell of the autoloader {@code pos} belongs to: the controller destroyed (drops: the item + the rounds), the rest cleared. */
    private void removeAll(Level level, BlockPos pos, BlockState state, boolean drops) {
        BlockPos c = hollowStart(pos, state);
        for (int p = 0; p < CrewAutoloaderRules.parts(size()); p++) {
            if (CrewAutoloaderRules.hollowPart(size(), p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size(), p);
            BlockPos at = c.offset(o[0], 0, o[1]);
            if (at.equals(pos)) continue;
            BlockState s = level.getBlockState(at);
            if (!s.is(this) || s.getValue(partProp()) != p) continue;
            if (p == ctrl()) level.destroyBlock(at, drops);
            else level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /** The controller removed with its block entity still there (broken, blown): the rounds come out. */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof CrewAutoloaderBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, next, moving);
    }
}
