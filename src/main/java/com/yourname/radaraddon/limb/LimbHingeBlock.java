package com.yourname.radaraddon.limb;

import java.util.BitSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * LIMB-2 hinge blocks (1x1, 2x2, 3x3, 5x5 across): an n x n x n cube of cells, {@link #FACING} = the limb's direction
 * through it (toward its tip; the round side faces back, {@link LimbHingeShape}). Placed whole by one item: along the
 * face clicked (a side face: the hinge grows out of that block, facing away from it; top / bottom: up / down, facing
 * the player's way), centred across the limb on the clicked spot. Broken whole when a player breaks a cell or an
 * explosion takes one: the rest goes with it, one item drops (the loot table of cell 0; a survival player breaking
 * another cell breaks cell 0 for it; creative: nothing). Nothing else takes the cube apart: Create carrying it, a VS ship
 * assembly relocating its cells (LIMB-2 real-game run: an onRemove cascade there deleted 7 of every 8 cells),
 * /setblock, a piston - a cube left incomplete is refused by the limb's assembly. Top-level class.
 */
public abstract class LimbHingeBlock extends Block {
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Outline / collision shapes by (size, facing, cell), from the same geometry as the models (2 px voxels). */
	private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();
	private static final Map<Integer, VoxelShape> OUTLINES = new ConcurrentHashMap<>();
	private static final int SHAPE_RES = 8;
	/** A cube being taken apart (server thread): its cells' own removals do not start another. */
	private static boolean removing;

	/**
	 * Default piston behaviour on purpose: Create will not move a block whose push reaction is BLOCK
	 * (BlockMovementChecks.isMovementAllowed) - LIMB-2 real-game run, every bigger limb then ended at its first hinge. A
	 * piston pushing one cell of a big cube leaves it incomplete; the limb's assembly refuses it (broken_hinge).
	 */
	protected LimbHingeBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
	}

	/** Cells across. */
	public abstract int size();

	/** R3e: a wide-angle joint (pitch to LimbKinematics#PITCH_WIDE instead of ±PITCH_MAX; R3h: one way). */
	public boolean wide() {
		return false;
	}

	/** R3h: this state's hinge[4] - 0 plain, LimbKinematics#WIDE_DOWN / #WIDE_UP for a wide-angle joint ({@link LimbWideJointBlock#BEND}). */
	public int wideCode(BlockState state) {
		return wide() ? LimbKinematics.WIDE_DOWN : 0;
	}

	/** This state's cell index ({@link LimbHingeShape#cell}); 0 for a 1x1. */
	public int cell(BlockState state) {
		return 0;
	}

	public BlockState withCell(BlockState state, int cell) {
		return state;
	}

	public static Direction facing(BlockState state) {
		return state.getValue(FACING);
	}

	/** {size, ik, ia, ib, wide (R3e: 1 / 0; R3h: LimbKinematics#WIDE_DOWN 1 / #WIDE_UP 2 / 0)} of a hinge cell, null for anything else. */
	@Nullable
	/** LIMB-8: a wrench on the hinge of a segment out being edited puts that segment back on (LimbSegmentEdit). */
	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		InteractionResult r = LimbSegmentEdit.fromJoint(level, pos, state, player, hand);
		return r != InteractionResult.PASS ? r : super.use(state, level, pos, player, hand, hit);
	}

	public static int[] hingeOf(BlockState state) {
		if (!(state.getBlock() instanceof LimbHingeBlock h)) {
			return null;
		}
		int n = h.size();
		int[] c = LimbHingeShape.cellCoords(n, h.cell(state));
		return new int[] {n, c[0], c[1], c[2], h.wideCode(state)};
	}

	/** World position of cell (ik, ia, ib) of a hinge whose first cell is {@code origin}. */
	public static BlockPos cellPos(BlockPos origin, Direction facing, int ik, int ia, int ib) {
		return origin.relative(facing, ik).relative(facing.getClockWise(), ia).above(ib);
	}

	/** The first cell of the hinge {@code pos} / {@code state} belongs to. */
	public BlockPos origin(BlockPos pos, BlockState state) {
		int[] c = LimbHingeShape.cellCoords(size(), cell(state));
		Direction f = facing(state);
		return pos.relative(f, -c[0]).relative(f.getClockWise(), -c[1]).below(c[2]);
	}

	/** First cell across (or up) for a hinge of size n centred on a cell, {@code h} = where it was clicked, -0.5..0.5. */
	static int start(int n, double h) {
		return n % 2 == 1 ? -(n - 1) / 2 : h >= 0.0 ? 1 - n / 2 : -n / 2;
	}

	@Override
	protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	@Nullable
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction d = ctx.getClickedFace();
		Direction facing = d.getAxis().isHorizontal() ? d : ctx.getHorizontalDirection();
		int n = size();
		BlockPos c = ctx.getClickedPos();
		Direction right = facing.getClockWise();
		Vec3 hit = ctx.getClickLocation();
		double hs = (hit.x - (c.getX() + 0.5)) * right.getStepX() + (hit.z - (c.getZ() + 0.5)) * right.getStepZ();
		int a0 = start(n, hs);
		int b0 = d == Direction.UP ? 0 : d == Direction.DOWN ? 1 - n : start(n, hit.y - (c.getY() + 0.5));
		BlockPos origin = c.relative(right, a0).above(b0);
		Level level = ctx.getLevel();
		for (int ik = 0; ik < n; ik++) {
			for (int ia = 0; ia < n; ia++) {
				for (int ib = 0; ib < n; ib++) {
					BlockPos p = cellPos(origin, facing, ik, ia, ib);
					if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced(ctx)) {
						return null;
					}
				}
			}
		}
		return withCell(defaultBlockState().setValue(FACING, facing), LimbHingeShape.cell(n, 0, -a0, -b0));
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		int n = size();
		if (level.isClientSide || n == 1) {
			return;
		}
		BlockPos origin = origin(pos, state);
		Direction f = facing(state);
		int own = cell(state);
		for (int i = 0; i < LimbHingeShape.cells(n); i++) {
			if (i != own) {
				int[] c = LimbHingeShape.cellCoords(n, i);
				level.setBlock(cellPos(origin, f, c[0], c[1], c[2]), withCell(state, i), Block.UPDATE_ALL);
			}
		}
	}

	/** Whether {@code at} holds cell {@code i} of the same hinge as {@code state}. */
	private boolean sameHinge(BlockState at, BlockState state, int i) {
		return at.getBlock() == this && facing(at) == facing(state) && cell(at) == i;
	}

	/** Every other cell of the hinge {@code pos} belongs to, removed without drops. */
	private void removeRest(Level level, BlockPos pos, BlockState state) {
		int n = size();
		BlockPos origin = origin(pos, state);
		Direction f = facing(state);
		removing = true;
		try {
			for (int i = 0; i < LimbHingeShape.cells(n); i++) {
				int[] c = LimbHingeShape.cellCoords(n, i);
				BlockPos p = cellPos(origin, f, c[0], c[1], c[2]);
				if (!p.equals(pos) && sameHinge(level.getBlockState(p), state, i)) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
				}
			}
		} finally {
			removing = false;
		}
	}

	/**
	 * A player breaks one cell: the rest goes too. The item is cell 0's loot: a survival player breaking another cell
	 * breaks cell 0 for them (with its drop); creative drops nothing.
	 */
	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide && size() > 1 && !removing) {
			if (!player.isCreative() && cell(state) != 0) {
				BlockPos zero = origin(pos, state);
				if (sameHinge(level.getBlockState(zero), state, 0)) {
					level.destroyBlock(zero, true, player);
				}
			}
			removeRest(level, pos, state);
		}
		super.playerWillDestroy(level, pos, state, player);
	}

	/** An explosion takes one cell: the rest goes too, cell 0 dropping the item if the explosion did not reach it. */
	@Override
	public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
		super.onBlockExploded(state, level, pos, explosion);
		if (!level.isClientSide && size() > 1 && !removing) {
			if (cell(state) != 0) {
				BlockPos zero = origin(pos, state);
				if (sameHinge(level.getBlockState(zero), state, 0)) {
					level.destroyBlock(zero, true);
				}
			}
			removeRest(level, pos, state);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(facing(state)));
	}

	/**
	 * LIMB-14b (user 11-19 #4, a joint looked at: a heap of black boxes): the outline / pick shape is one clean box, the
	 * bounds of this cell's part of the hinge - the 2 px voxel shape drew every step of it. Collision keeps the voxels.
	 */
	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		int n = size(), f = facing(state).get2DDataValue(), cell = cell(state);
		return OUTLINES.computeIfAbsent((n * 4 + f) * 125 + cell, key -> {
			VoxelShape d = voxels(n, f, cell);
			return d.isEmpty() ? Shapes.empty() : Shapes.create(d.bounds());
		});
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return voxels(size(), facing(state).get2DDataValue(), cell(state));
	}

	/** This cell's part of the hinge in 2 px voxels (collision; LimbHingeShape). */
	private static VoxelShape voxels(int n, int f, int cell) {
		return SHAPES.computeIfAbsent((n * 4 + f) * 125 + cell, key -> build(n, f, cell));
	}

	/** Boxes of 2 px voxels: runs along z, stacked up while the same run continues. */
	private static VoxelShape build(int n, int f, int cell) {
		BitSet v = LimbHingeShape.voxels(n, f, cell, SHAPE_RES);
		VoxelShape out = Shapes.empty();
		double u = 1.0 / SHAPE_RES;
		for (int x = 0; x < SHAPE_RES; x++) {
			int[] openY = new int[SHAPE_RES * SHAPE_RES + SHAPE_RES + 1];
			java.util.Arrays.fill(openY, -1);
			for (int y = 0; y <= SHAPE_RES; y++) {
				boolean[] run = new boolean[openY.length];
				if (y < SHAPE_RES) {
					for (int z = 0; z < SHAPE_RES; ) {
						if (!v.get((x * SHAPE_RES + y) * SHAPE_RES + z)) {
							z++;
							continue;
						}
						int z0 = z;
						while (z < SHAPE_RES && v.get((x * SHAPE_RES + y) * SHAPE_RES + z)) {
							z++;
						}
						run[z0 * (SHAPE_RES + 1) + z] = true;
					}
				}
				for (int key = 0; key < openY.length; key++) {
					if (openY[key] >= 0 && !run[key]) {
						int z0 = key / (SHAPE_RES + 1), z1 = key % (SHAPE_RES + 1);
						out = Shapes.or(out, Shapes.box(x * u, openY[key] * u, z0 * u, (x + 1) * u, y * u, z1 * u));
						openY[key] = -1;
					} else if (openY[key] < 0 && run[key]) {
						openY[key] = y;
					}
				}
			}
		}
		return out.optimize();
	}
}
