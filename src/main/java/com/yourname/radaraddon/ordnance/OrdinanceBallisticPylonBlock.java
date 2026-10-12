package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * 弹道导弹侧装挂架 / 挂架尾部。贴墙或贴地放在弹体旁一格，模型伸进弹格夹住弹体。
 * CBC 火炮底座组装走 {@link com.yourname.radaraddon.bread.cannon.OrdinanceRailAssembly}，
 * 邻接挂架+尾架+这一根弹自动并进同一座，不靠强力胶。
 */
public class OrdinanceBallisticPylonBlock extends FaceAttachedHorizontalDirectionalBlock implements IWrenchable {

	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/** 临时调姿：Y=pose&3，X=(pose>>2)&3，Z=(pose>>4)&3，各 0/90/180/270。Z 由客户端模型转。 */
	public static final IntegerProperty POSE = IntegerProperty.create("pose", 0, 63);

	private final boolean tail;

	public OrdinanceBallisticPylonBlock(boolean tail) {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(2.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		this.tail = tail;
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(FACE, AttachFace.WALL)
				.setValue(POWERED, false)
				.setValue(POSE, 0));
	}

	public boolean tail() {
		return tail;
	}

	public static boolean isPylon(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof OrdinanceBallisticPylonBlock;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, FACE, POWERED, POSE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState inherit = inheritNeighborPose(ctx, defaultBlockState());
		BlockState placed = inherit != null ? inherit : super.getStateForPlacement(ctx);
		if (placed == null) {
			return null;
		}
		boolean powered = ctx.getLevel().hasNeighborSignal(ctx.getClickedPos());
		return placed.setValue(POWERED, powered);
	}

	@Nullable
	private static BlockState inheritNeighborPose(BlockPlaceContext ctx, BlockState self) {
		if (ctx == null || self == null) {
			return null;
		}
		BlockPos npos = ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite());
		BlockState ns = ctx.getLevel().getBlockState(npos);
		if (!ns.hasProperty(FACE) || !ns.hasProperty(FACING)
				|| !self.hasProperty(FACE) || !self.hasProperty(FACING)) {
			return null;
		}
		BlockState posed = self.setValue(FACE, ns.getValue(FACE)).setValue(FACING, ns.getValue(FACING));
		if (ns.hasProperty(POSE) && posed.hasProperty(POSE)) {
			posed = posed.setValue(POSE, ns.getValue(POSE));
		}
		return posed;
	}

	@Override
	public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
		return originalState;
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext ctx) {
		return bumpAxis(state, ctx, 1);
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext ctx) {
		return bumpAxis(state, ctx, -1);
	}

	private InteractionResult bumpAxis(BlockState state, UseOnContext ctx, int dir) {
		Level level = ctx.getLevel();
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		Direction hit = ctx.getClickedFace();
		if (hit == null) {
			hit = Direction.UP;
		}
		int pose = rotatePose(state.getValue(POSE), hit.getAxis(), dir);
		BlockState next = state.setValue(POSE, pose);
		level.setBlock(ctx.getClickedPos(), next, 3);
		playRotateSound(level, ctx.getClickedPos());
		Player player = ctx.getPlayer();
		String line = describeTune(next) + " 轴=" + hit.getAxis().getName();
		if (player != null) {
			player.displayClientMessage(Component.literal(line), true);
		}
		appendTuneLog(level, ctx.getClickedPos(), next, hit, dir, player);
		return InteractionResult.SUCCESS;
	}

	/** 点哪面绕哪轴 +90°（dir=-1 则反过来）。 */
	static int rotatePose(int pose, Direction.Axis axis, int dir) {
		int y = pose & 3;
		int x = (pose >> 2) & 3;
		int z = (pose >> 4) & 3;
		int step = dir < 0 ? 3 : 1;
		switch (axis) {
			case Y -> y = (y + step) & 3;
			case X -> x = (x + step) & 3;
			case Z -> z = (z + step) & 3;
		}
		return y | (x << 2) | (z << 4);
	}

	static int poseTiltX(int pose) {
		return ((pose >> 2) & 3) * 90;
	}

	static int poseSpinY(int pose) {
		return (pose & 3) * 90;
	}

	static int poseRollZ(int pose) {
		return ((pose >> 4) & 3) * 90;
	}

	/**
	 * 地板 pose=0 的原版 x。east/west 来自玩家扳手；南北是同一套
	 * 「原版 YXZ 再加 Z 滚转」下绕世界 Y 转 90° 的等价角（不能对 Y 加 180，大 X 会翻面）。
	 */
	static int baseModelX(BlockState state) {
		if (state.getValue(FACE) != AttachFace.FLOOR) {
			return 0;
		}
		Direction facing = state.getValue(FACING);
		if (tailOf(state)) {
			return switch (facing) {
				case NORTH -> 0;
				case EAST -> 270;
				case SOUTH -> 180;
				case WEST -> 90;
				default -> 270;
			};
		}
		return switch (facing) {
			case NORTH -> 0;
			case EAST -> 90;
			case SOUTH -> 180;
			case WEST -> 270;
			default -> 90;
		};
	}

	static int baseModelY(BlockState state) {
		AttachFace face = state.getValue(FACE);
		Direction facing = state.getValue(FACING);
		if (face == AttachFace.FLOOR) {
			return tailOf(state) ? 180 : 0;
		}
		return switch (face) {
			case WALL -> switch (facing) {
				case NORTH -> 270;
				case EAST -> 0;
				case SOUTH -> 90;
				default -> 180;
			};
			case CEILING -> switch (facing) {
				case NORTH -> 90;
				case EAST -> 180;
				case SOUTH -> 270;
				default -> 0;
			};
			default -> 0;
		};
	}

	static boolean tailOf(BlockState state) {
		return state.getBlock() instanceof OrdinanceBallisticPylonBlock p && p.tail;
	}

	/** 地板校准：挂架 z=90，尾架 z=270。扳手 extraZ 叠在这上面。 */
	public static int bakedZSteps(BlockState state) {
		if (state == null || !state.hasProperty(FACE) || state.getValue(FACE) != AttachFace.FLOOR) {
			return 0;
		}
		return tailOf(state) ? 3 : 1;
	}

	static int modelX(BlockState state) {
		int pose = state.getValue(POSE);
		return (baseModelX(state) + poseTiltX(pose)) % 360;
	}

	static int modelY(BlockState state) {
		int pose = state.getValue(POSE);
		return (baseModelY(state) + poseSpinY(pose)) % 360;
	}

	static int modelZ(BlockState state) {
		int pose = state.hasProperty(POSE) ? state.getValue(POSE) : 0;
		return ((bakedZSteps(state) + ((pose >> 4) & 3)) & 3) * 90;
	}

	String describeTune(BlockState state) {
		int pose = state.getValue(POSE);
		return (tail ? "尾架" : "挂架")
				+ " face=" + state.getValue(FACE).getSerializedName()
				+ " facing=" + state.getValue(FACING).getSerializedName()
				+ " pose=" + pose
				+ " extraX=" + poseTiltX(pose)
				+ " extraY=" + poseSpinY(pose)
				+ " extraZ=" + poseRollZ(pose)
				+ " → 模型 x=" + modelX(state) + " y=" + modelY(state) + " z=" + modelZ(state);
	}

	private static void appendTuneLog(Level level, BlockPos pos, BlockState state, Direction hit, int dir,
			Player player) {
		OrdinanceBallisticPylonBlock block = (OrdinanceBallisticPylonBlock) state.getBlock();
		int pose = state.getValue(POSE);
		String who = player == null ? "?" : player.getGameProfile().getName();
		String json = "{\"who\":\"" + who
				+ "\",\"dim\":\"" + level.dimension().location()
				+ "\",\"pos\":[" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + "]"
				+ ",\"tail\":" + block.tail
				+ ",\"face\":\"" + state.getValue(FACE).getSerializedName() + "\""
				+ ",\"facing\":\"" + state.getValue(FACING).getSerializedName() + "\""
				+ ",\"pose\":" + pose
				+ ",\"axis\":\"" + (hit == null ? "?" : hit.getAxis().getName()) + "\""
				+ ",\"dir\":" + dir
				+ ",\"extraX\":" + poseTiltX(pose)
				+ ",\"extraY\":" + poseSpinY(pose)
				+ ",\"extraZ\":" + poseRollZ(pose)
				+ ",\"modelX\":" + modelX(state)
				+ ",\"modelY\":" + modelY(state)
				+ ",\"modelZ\":" + modelZ(state)
				+ ",\"t\":" + System.currentTimeMillis() + "}\n";
		System.out.println("[PylonTune] " + block.describeTune(state));
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		try {
			Path logDir = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("debug");
			Files.createDirectories(logDir);
			Files.write(logDir.resolve("pylon_tune.jsonl"), bytes,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	@Override
	public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return true;
	}

	@Override
	public BlockState updateShape(BlockState state, Direction facing, BlockState facingState,
			LevelAccessor level, BlockPos pos, BlockPos facingPos) {
		return state;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return pylonShape(state);
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) {
		return true;
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
		return 0;
	}

	/** 地板：薄垫贴格子顶面（模型躺平后在顶部）。墙面仍贴 FACING。 */
	static VoxelShape pylonShape(BlockState state) {
		Direction facing = state.getValue(FACING);
		AttachFace face = state.getValue(FACE);
		return switch (face) {
			case FLOOR -> floorPad(facing);
			case CEILING -> ceilingPad(facing.getOpposite());
			case WALL -> hugSlab(facing);
		};
	}

	static VoxelShape floorPad(Direction into) {
		return switch (into) {
			case NORTH -> box(0.0, 12.0, -4.0, 16.0, 16.0, 16.0);
			case SOUTH -> box(0.0, 12.0, 0.0, 16.0, 16.0, 20.0);
			case WEST -> box(-4.0, 12.0, 0.0, 16.0, 16.0, 16.0);
			case EAST -> box(0.0, 12.0, 0.0, 20.0, 16.0, 16.0);
			default -> box(0.0, 12.0, 0.0, 16.0, 16.0, 16.0);
		};
	}

	static VoxelShape ceilingPad(Direction into) {
		return switch (into) {
			case NORTH -> box(0.0, 12.0, -4.0, 16.0, 16.0, 16.0);
			case SOUTH -> box(0.0, 12.0, 0.0, 16.0, 16.0, 20.0);
			case WEST -> box(-4.0, 12.0, 0.0, 16.0, 16.0, 16.0);
			case EAST -> box(0.0, 12.0, 0.0, 20.0, 16.0, 16.0);
			default -> box(0.0, 12.0, 0.0, 16.0, 16.0, 16.0);
		};
	}

	static VoxelShape hugSlab(Direction into) {
		return switch (into) {
			case NORTH -> box(0.0, 1.0, 0.0, 16.0, 15.0, 4.0);
			case SOUTH -> box(0.0, 1.0, 12.0, 16.0, 15.0, 16.0);
			case WEST -> box(0.0, 1.0, 0.0, 4.0, 15.0, 16.0);
			case EAST -> box(12.0, 1.0, 0.0, 16.0, 15.0, 16.0);
			case UP -> box(1.0, 12.0, 1.0, 15.0, 16.0, 15.0);
			case DOWN -> box(1.0, 0.0, 1.0, 15.0, 4.0, 15.0);
		};
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState state, Level world, BlockPos pos, Block neighbor,
			BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
		if (world.isClientSide() || !(world instanceof ServerLevel sl)) {
			return;
		}
		boolean powered = world.getBestNeighborSignal(pos) > 0;
		boolean was = state.getValue(POWERED);
		if (powered != was) {
			world.setBlock(pos, state.setValue(POWERED, powered), 2);
		}
		if (powered && !was) {
			tryFire(sl, pos);
		}
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (SensorDisplayWrench.isWrench(player.getItemInHand(hand))) {
			return InteractionResult.PASS;
		}
		if (world.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (world instanceof ServerLevel sl && player.getItemInHand(hand).isEmpty()) {
			boolean ok = tryFire(sl, pos);
			player.displayClientMessage(Component.translatable(
					ok ? "block.radaraddon.ordinance_ballistic_pylon.fired"
							: "block.radaraddon.ordinance_ballistic_pylon.miss"), true);
		}
		return InteractionResult.SUCCESS;
	}

	public static boolean tryFire(ServerLevel level, BlockPos pylonPos) {
		OrdinanceLayout layout = OrdinanceScan.scanFromSupport(level, pylonPos, level.getBlockState(pylonPos));
		if (layout == null) {
			return false;
		}
		BlockPos core = layout.corePos();
		return core != null && OrdinanceLaunch.tryFire(level, core);
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable(tail
				? "block.radaraddon.ordinance_ballistic_pylon_tail.description_0"
				: "block.radaraddon.ordinance_ballistic_pylon.description_0"));
		list.add(Component.translatable("block.radaraddon.ordinance_ballistic_pylon.description_1"));
		list.add(Component.translatable("block.radaraddon.ordinance_ballistic_pylon.description_wrench"));
	}
}
