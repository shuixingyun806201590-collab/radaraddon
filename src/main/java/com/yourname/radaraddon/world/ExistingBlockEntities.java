package com.yourname.radaraddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 只遍历已加载 chunk 里<strong>已经存在</strong>的 BE，不调用 {@code Level#getBlockEntity}
 * （那会新建 BE，Farmers Delight 篮子等会 NPE）。
 */
public final class ExistingBlockEntities {

	private ExistingBlockEntities() {}

	public static void forEach(@Nullable Level level, BlockPos center, int rx, int ry, int rz,
	                           Consumer<BlockEntity> consumer) {
		if (level == null || center == null || consumer == null) return;
		int minX = center.getX() - rx, maxX = center.getX() + rx;
		int minY = center.getY() - ry, maxY = center.getY() + ry;
		int minZ = center.getZ() - rz, maxZ = center.getZ() + rz;
		forEachBox(level, minX, minY, minZ, maxX, maxY, maxZ, consumer);
	}

	public static void forEachBox(@Nullable Level level, int minX, int minY, int minZ,
	                              int maxX, int maxY, int maxZ, Consumer<BlockEntity> consumer) {
		if (level == null || consumer == null) return;
		int cx0 = minX >> 4;
		int cx1 = maxX >> 4;
		int cz0 = minZ >> 4;
		int cz1 = maxZ >> 4;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				net.minecraft.world.level.chunk.ChunkAccess now = level.getChunkSource().getChunkNow(cx, cz);
				if (!(now instanceof LevelChunk)) continue;
				LevelChunk chunk = (LevelChunk) now;
				List<BlockEntity> copy = new ArrayList<>(chunk.getBlockEntities().values());
				for (BlockEntity be : copy) {
					if (be == null) continue;
					BlockPos p = be.getBlockPos();
					if (p.getX() < minX || p.getX() > maxX) continue;
					if (p.getY() < minY || p.getY() > maxY) continue;
					if (p.getZ() < minZ || p.getZ() > maxZ) continue;
					consumer.accept(be);
				}
			}
		}
	}

	/**
	 * 只读已有 BE。用 {@code getChunkNow}，绝不同步 {@code getChunk}/{@code getBlockEntity}
	 *（Spark C2qzEqSOi2：{@code RequestSyncPacket} 在未加载格上卡主线程）。
	 */
	@Nullable
	public static BlockEntity get(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null) return null;
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		net.minecraft.world.level.chunk.ChunkAccess now = level.getChunkSource().getChunkNow(cx, cz);
		if (!(now instanceof LevelChunk)) return null;
		LevelChunk chunk = (LevelChunk) now;
		return chunk.getBlockEntities().get(pos);
	}

	/**
	 * 人在主世界、方块在船坞时，先按玩家脚下的船找到船坞再取已有 BE。
	 * 不在主世界对船坞坐标调用 {@code getBlockEntity}。
	 */
	@Nullable
	public static BlockEntity sensorFor(@Nullable net.minecraft.server.level.ServerPlayer player, @Nullable BlockPos pos) {
		if (player == null || pos == null) return null;
		net.minecraft.server.level.ServerLevel level = player.serverLevel();
		BlockEntity be = sensorAt(level, pos);
		if (be != null) return be;
		Object ship = playerShip(player);
		if (ship == null) return null;
		net.minecraft.server.level.ServerLevel yard =
				com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) return null;
		return get(yard, pos);
	}

	/**
	 * 机载操作包用。先 {@link #sensorFor}，没有再把世界坐标换成船坞坐标取已有方块。
	 * 问到的坐标对不上时，用已经打开的菜单、画面观众或头瞄记下的那一块。
	 * 不在主世界对船坞坐标调用 {@code getBlockEntity}。
	 */
	@Nullable
	public static BlockEntity radarAction(@Nullable net.minecraft.server.level.ServerPlayer player,
										   @Nullable BlockPos asked) {
		if (player == null || asked == null) return null;
		BlockEntity be = lookupShipRadar(player, asked);
		if (be != null) return be;
		if (player.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu menu) {
			BlockPos mp = menu.getBlockPos();
			if (mp != null && !mp.equals(asked)) {
				be = lookupShipRadar(player, mp);
				if (be != null) return be;
			}
		}
		BlockPos watched = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.PICTURE_VIEWERS.get(player.getUUID());
		if (watched != null && !watched.equals(asked)) {
			be = lookupShipRadar(player, watched);
			if (be != null) return be;
		}
		BlockPos head = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.HEADTRACK_PLAYERS.get(player.getUUID());
		if (head != null && !head.equals(asked)) {
			be = lookupShipRadar(player, head);
			if (be != null) return be;
		}
		return rememberedRadar(player, asked);
	}

	/** 坐标查找失败时，正在看画面或头瞄的那一块雷达可以直接用。 */
	@Nullable
	private static BlockEntity rememberedRadar(net.minecraft.server.level.ServerPlayer player, BlockPos asked) {
		com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity held =
				com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.heldFor(player.getUUID());
		if (held == null || asked == null) return null;
		BlockPos hp = held.getBlockPos();
		if (hp != null && asked.equals(hp)) return held;
		BlockPos watched = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.PICTURE_VIEWERS.get(player.getUUID());
		if (watched != null && (asked.equals(watched) || (hp != null && watched.equals(hp)))) return held;
		BlockPos head = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.HEADTRACK_PLAYERS.get(player.getUUID());
		if (head != null && (asked.equals(head) || (hp != null && head.equals(hp)))) return held;
		BlockPos key = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.PICTURE_KEYS.get(player.getUUID());
		if (key != null && asked.equals(key)) return held;
		return null;
	}

	/**
	 * 船坞坐标用世界距离会判成不在旁边。人在这块雷达的船上、开着菜单、或正在头瞄，就允许操作。
	 */
	public static boolean radarActionNear(@Nullable net.minecraft.server.level.ServerPlayer player,
										   @Nullable BlockPos asked, @Nullable BlockEntity be) {
		if (player == null || be == null) return false;
		if (asked != null && com.yourname.radaraddon.network.NetworkGuards.requireNearBlock(
				player, asked, com.yourname.radaraddon.network.NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			return true;
		}
		BlockPos bp = be.getBlockPos();
		if (bp != null && com.yourname.radaraddon.network.NetworkGuards.requireNearBlock(
				player, bp, com.yourname.radaraddon.network.NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			return true;
		}
		if (!(be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity)) return false;
		if (player.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu menu) {
			BlockPos mp = menu.getBlockPos();
			if (mp != null && (mp.equals(asked) || mp.equals(bp))) return true;
		}
		BlockPos watched = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.PICTURE_VIEWERS.get(player.getUUID());
		if (watched != null && (watched.equals(bp) || watched.equals(asked))) return true;
		BlockPos head = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.HEADTRACK_PLAYERS.get(player.getUUID());
		if (head != null && (head.equals(bp) || head.equals(asked))) return true;
		return sameShip(player, be);
	}

	@Nullable
	private static BlockEntity lookupShipRadar(net.minecraft.server.level.ServerPlayer player, BlockPos pos) {
		BlockEntity be = sensorFor(player, pos);
		if (be != null) return be;
		net.minecraft.server.level.ServerLevel level = player.serverLevel();
		Object ship = playerShip(player);
		if (ship == null) return null;
		net.minecraft.server.level.ServerLevel yard =
				com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) return null;
		BlockPos yardPos = com.yourname.radaraddon.vs2.VS2ReflectionHelper.worldToShipyard(ship, pos);
		if (yardPos == null || yardPos.equals(pos)) return null;
		return get(yard, yardPos);
	}

	private static boolean sameShip(net.minecraft.server.level.ServerPlayer player, BlockEntity be) {
		Level bl = be.getLevel();
		if (bl == null || be.getBlockPos() == null) return false;
		Object blockShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(bl, be.getBlockPos());
		if (blockShip == null && bl != player.serverLevel()) {
			blockShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(
					player.serverLevel(), be.getBlockPos());
		}
		if (blockShip == null) return false;
		long id = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(blockShip);
		if (id == 0L) return false;
		net.minecraft.server.level.ServerLevel level = player.serverLevel();
		Object at = playerShip(player);
		return at != null && com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(at) == id;
	}

	/**
	 * 玩家所在的船。先认座椅 / VS 骑乘（CampaignPlayerShip），再退回脚下坐标和包围盒。
	 * 只按"包围盒包住玩家、中心最近"会在两架机贴近时认成对方：面板送来的世界坐标被换进对方船坞，
	 * 同一蓝图的雷达正好落在同一格，画面和按键都串到对方雷达上（用户 10-20）。
	 */
	@Nullable
	public static Object playerShip(@Nullable net.minecraft.server.level.ServerPlayer player) {
		if (player == null) return null;
		net.minecraft.server.level.ServerLevel level = player.serverLevel();
		Object ship = null;
		try {
			ship = com.yourname.radaraddon.campaign.CampaignPlayerShip.ship(player);
		} catch (Throwable ignored) {
		}
		if (ship == null) ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
		if (ship == null) ship = shipContaining(level, player.position());
		return ship;
	}

	/**
	 * 脚下那一格不属于船时，用船体世界盒找玩家所在的船。
	 * 以前取“外扩 8 格的盒子里离盒心最近”的船：两架飞机相距十来米时盒子重叠，驾驶员常更靠近邻机盒心，
	 * 画面、锁定、模式包就落到邻机雷达上（同一蓝图的两架飞机船坞相对坐标相同，换算后正好命中对方雷达）。
	 * 现在先看玩家脚下/身边换算到各船船坞里有没有实心方块，再按到船体表面的距离，最后才看盒心。
	 */
	@Nullable
	private static Object shipContaining(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 pos) {
		if (level == null || pos == null) return null;
		java.util.List<Object> ships = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getAllShips(level);
		if (ships == null || ships.isEmpty()) return null;
		Object best = null;
		double bestScore = Double.MAX_VALUE;
		for (Object ship : ships) {
			if (ship == null) continue;
			net.minecraft.world.phys.AABB box = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipAABB(ship);
			if (box == null || !box.inflate(8.0).contains(pos)) continue;
			double score;
			if (standsOn(level, ship, pos)) {
				score = pos.distanceToSqr(box.getCenter()) * 1.0e-9;
			} else {
				double hull = com.yourname.radaraddon.vs2.VS2ReflectionHelper.distanceToShipHull(pos, ship);
				score = 1.0 + (Double.isFinite(hull) ? hull : 64.0);
			}
			if (score < bestScore) {
				bestScore = score;
				best = ship;
			}
		}
		return best;
	}

	/** 玩家脚下一格到头顶、左右一格内，换算进这条船的船坞后有没有非空气方块（只读已加载区块）。 */
	private static boolean standsOn(net.minecraft.server.level.ServerLevel level, Object ship, net.minecraft.world.phys.Vec3 pos) {
		net.minecraft.server.level.ServerLevel yard =
				com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) yard = level;
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos w = BlockPos.containing(pos.x + dx, pos.y + dy - 0.2, pos.z + dz);
					BlockPos y = com.yourname.radaraddon.vs2.VS2ReflectionHelper.worldToShipyard(ship, w);
					if (y == null || y.equals(w)) continue;
					if (!blockState(yard, y).isAir()) return true;
				}
			}
		}
		return false;
	}

	/**
	 * 岸基：已加载 chunk 里的 BE。船上 {@link #get} 看不到船坞区块时，跟 1.5.0beta 一样走
	 * {@code Level#getBlockEntity}（VS 会改接到已有方块）。没有船在管这个坐标时不调用，避免未加载格生成区块卡住主线程。
	 */
	@Nullable
	public static BlockEntity sensorAt(@Nullable Level level, @Nullable BlockPos pos) {
		BlockEntity be = get(level, pos);
		if (be != null || level == null || pos == null) return be;
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()
				|| !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
		if (ship == null) {
			ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, pos);
		}
		if (ship == null) return null;
		if (level instanceof net.minecraft.server.level.ServerLevel sl) {
			net.minecraft.server.level.ServerLevel yard =
					com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
			if (yard != null && yard != level) {
				be = get(yard, pos);
				if (be != null) return be;
			}
		}
		try {
			return level.getBlockEntity(pos);
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * 只读已加载 chunk 的块。禁止 {@code Level#getBlockState}：船坞约 ±2.8e7 会生成主世界，
	 * C2ME Aquifer / Canary 实体区下标溢出崩服（2026-09-12 {@code drone_station}）。
	 */
	public static BlockState blockState(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null) return Blocks.AIR.defaultBlockState();
		if (level.isOutsideBuildHeight(pos)) return Blocks.AIR.defaultBlockState();
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		net.minecraft.world.level.chunk.ChunkAccess now = level.getChunkSource().getChunkNow(cx, cz);
		if (!(now instanceof LevelChunk chunk)) return Blocks.AIR.defaultBlockState();
		try {
			return chunk.getBlockState(pos);
		} catch (Throwable t) {
			return Blocks.AIR.defaultBlockState();
		}
	}
}
