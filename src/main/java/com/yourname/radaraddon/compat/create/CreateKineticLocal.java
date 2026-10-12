package com.yourname.radaraddon.compat.create;

import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.chainDrive.ChainDriveBlock;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Create 轴连接（shaft）在 {@code getRotationSpeedModifier} 里<strong>不检查距离</strong>：
 * 同轴两端有传动面就会返回 ±1。平时只扫六邻所以没事；船上一旦有模组把候选邻居扩远，
 * 互不相连的动能就会并成一张网——一处通应力，全船跟着转。
 */
public final class CreateKineticLocal {

	private CreateKineticLocal() {}

	public static boolean isVirtualCannonMount(KineticBlockEntity self) {
		String cn = self.getClass().getName();
		return cn.contains("CannonMountInterface") || cn.contains("FixedCannonMount");
	}

	/** 伺服/滑块/铰接：出库后由 ControlCraft 自己重连，不要 clearKinetic 拆掉附属船。 */
	public static boolean isShipConnectorKinetic(KineticBlockEntity self) {
		for (Class<?> c = self.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			String n = c.getName();
			if (n.contains("ShipConnectorBlockEntity")
					|| n.contains("AbstractMotor")
					|| n.contains("AbstractSlider")
					|| n.contains("AbstractJointBlockEntity")) {
				return true;
			}
		}
		return false;
	}

	public static boolean shouldPreserveKineticIdentity(KineticBlockEntity self) {
		return isVirtualCannonMount(self) || isShipConnectorKinetic(self);
	}

	private static final ThreadLocal<Level> SHIP_CHUNK_LEVEL = new ThreadLocal<>();
	private static final ThreadLocal<Long> SHIP_CHUNK_GT = ThreadLocal.withInitial(() -> Long.MIN_VALUE);
	private static final ThreadLocal<Map<Long, Boolean>> SHIP_CHUNK_MAP = ThreadLocal.withInitial(HashMap::new);

	/** VS 船坞体素在千万格外。读盘时 {@code level} 经常还是 null，必须先看坐标。 */
	public static boolean isShipyardPos(@Nullable BlockPos pos) {
		return pos != null && (Math.abs(pos.getX()) > 100_000 || Math.abs(pos.getZ()) > 100_000);
	}

	/**
	 * 只认船坞坐标 / 官方船坞 chunk。禁止 {@code getShipManagingPos} 的世界 AABB 回退
	 * （停泊船体盒会把岸上工厂当成船 → 拆网、虚空应力、马达转输出不转）。
	 */
	public static boolean isOnShip(KineticBlockEntity self) {
		if (self == null) {
			return false;
		}
		return isOnShip(self.getLevel(), self.getBlockPos());
	}

	public static boolean isOnShip(Level level, BlockPos pos) {
		if (pos == null) {
			return false;
		}
		if (isShipyardPos(pos)) {
			return true;
		}
		if (level == null) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		long gt = level.getGameTime();
		Map<Long, Boolean> map = SHIP_CHUNK_MAP.get();
		if (SHIP_CHUNK_LEVEL.get() != level || SHIP_CHUNK_GT.get() != gt) {
			SHIP_CHUNK_LEVEL.set(level);
			SHIP_CHUNK_GT.set(gt);
			map.clear();
		}
		long key = ChunkPos.asLong(cx, cz);
		Boolean hit = map.get(key);
		if (hit != null) {
			return hit;
		}
		boolean on = VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz);
		map.put(key, on);
		return on;
	}

	/**
	 * {@code Source} 是否还在同一艘船上。组船 relocate 会把世界坐标 Source 带进船坞，
	 * 护目镜就画进虚空；那种 Source 必须丢掉。
	 */
	public static boolean sourceOnSameShip(KineticBlockEntity self) {
		if (self == null || self.source == null) {
			return false;
		}
		Level level = self.getLevel();
		if (level == null) {
			return false;
		}
		Object here = shipAt(level, self.getBlockPos());
		if (here == null) {
			return true;
		}
		Object src = shipAt(level, self.source);
		if (src == null) {
			return false;
		}
		return VS2ReflectionHelper.getShipId(here) == VS2ReflectionHelper.getShipId(src);
	}

	private static Object shipAt(Level level, BlockPos pos) {
		Object loaded = VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
		if (loaded != null) {
			return loaded;
		}
		return VS2ReflectionHelper.getShipManagingPos(level, pos);
	}

	public static boolean physicallyLinked(KineticBlockEntity a, KineticBlockEntity b) {
		return RotationPropagator.isConnected(a, b) || RotationPropagator.isConnected(b, a);
	}

	@Nullable
	public static BlockEntity existingBlockEntity(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		var chunk = level.getChunkSource().getChunkNow(cx, cz);
		if (chunk == null) {
			return null;
		}
		return chunk.getBlockEntities().get(pos);
	}

	/**
	 * {@code getRotationSpeedModifier} 已给出非 0 时：是否允许跨过 1 格以上。
	 * 大齿轮对角 / 链条传动 / {@code isCustomConnection}（皮带等）放行。
	 */
	public static boolean allowLongRangeModifier(KineticBlockEntity from, KineticBlockEntity to) {
		BlockPos diff = to.getBlockPos().subtract(from.getBlockPos());
		int manh = diff.distManhattan(BlockPos.ZERO);
		if (manh <= 1) {
			return true;
		}
		int nonzero = 0;
		if (diff.getX() != 0) nonzero++;
		if (diff.getY() != 0) nonzero++;
		if (diff.getZ() != 0) nonzero++;
		boolean axisAligned = nonzero == 1;
		// 大齿轮啮合是 (1,0,1) 一类，曼哈顿 2 且非单轴
		if (manh == 2 && !axisAligned) {
			return true;
		}
		BlockState fromState = from.getBlockState();
		BlockState toState = to.getBlockState();
		if (from.isCustomConnection(to, fromState, toState) || to.isCustomConnection(from, toState, fromState)) {
			return true;
		}
		return isChainDriveFamily(fromState.getBlock()) && isChainDriveFamily(toState.getBlock());
	}

	private static boolean isChainDriveFamily(Block block) {
		return block instanceof ChainDriveBlock;
	}
}
