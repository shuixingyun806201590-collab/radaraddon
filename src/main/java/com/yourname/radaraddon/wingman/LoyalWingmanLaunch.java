package com.yourname.radaraddon.wingman;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 把胶粘簇装进 Contraption、清空世界、生成飞行实体。不碰船坞出入库。
 * 挂架在 VS 船上时，机体从船体素剥下，实体生成在世界坐标（僚机仍不是 VS 船）。
 */
public final class LoyalWingmanLaunch {

	private LoyalWingmanLaunch() {}

	public static String tryLaunch(ServerLevel sl, BlockPos rackPos, Direction facing, @org.jetbrains.annotations.Nullable ServerPlayer player) {
		if (sl == null || rackPos == null || facing == null) return "§c无效挂架";
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c无效世界";
		LoyalWingmanScanResult scan = LoyalWingmanGlueScan.scan(sl, rackPos, facing);
		if (!scan.ok()) {
			return "§c" + (scan.error != null ? scan.error : "识别失败");
		}
		String power = WingmanPower.preflight(sl, scan.blocks);
		if (power != null) {
			return "§c" + power;
		}
		LoyalWingmanContraption c = new LoyalWingmanContraption();
		if (!c.fillFromWorld(sl, scan.origin, scan.blocks, scan.glueBoxes, facing)) {
			return "§c组装失败";
		}
		Object rackShip = VS2ReflectionHelper.getShipManagingPos(sl, rackPos);
		Object bodyShip = VS2ReflectionHelper.getShipManagingPos(sl, scan.origin);
		if (bodyShip == null && !scan.blocks.isEmpty()) {
			bodyShip = VS2ReflectionHelper.getShipManagingPos(sl, scan.blocks.get(0));
		}
		Object poseShip = bodyShip != null ? bodyShip : rackShip;
		Vec3 originWorld = worldOrigin(poseShip, scan.origin);
		if (originWorld == null || FarCoordEntityGuard.isLethalWorldPos(originWorld.x, originWorld.y, originWorld.z)) {
			return "§c坐标异常";
		}
		Direction launchFacing = worldFacing(rackShip != null ? rackShip : bodyShip, facing);
		LoyalWingmanEntity entity = LoyalWingmanEntity.create(sl, c, launchFacing);
		WingmanPower.capture(entity);
		entity.setPos(originWorld.x, originWorld.y, originWorld.z);
		entity.setHomeRack(rackPos);
		entity.setHomeFacing(facing);
		BlockPos pivot = (bodyShip != null && rackShip != null && bodyShip != rackShip)
				? rackPos.relative(facing) : scan.origin;
		entity.setHomePivot(pivot);
		Vec3 hold = originWorld.add(0.0, 8.0, 0.0);
		entity.setMode(WingmanMode.HOLD);
		entity.setHoldPoint(hold);
		entity.launchTicks = 30;
		Vec3 launch = WingmanFlight.fromYawPitch(
				entity.getInitialYaw(), WingmanFlight.LAUNCH_PITCH).scale(WingmanFlight.LAUNCH_BPT);
		if (poseShip != null) {
			Vec3 inherit = VS2ReflectionHelper.getPointWorldVelocity(poseShip, originWorld);
			if (inherit != null) {
				launch = launch.add(inherit.scale(0.05));
			}
		}
		entity.setContraptionMotion(launch);
		List<Entity> riders = collectCamoRiders(sl, scan, poseShip, originWorld);
		clearWorldBlocks(sl, scan.blocks);
		if (!sl.addFreshEntity(entity)) {
			return "§c无法生成僚机";
		}
		mountCamoRiders(entity, riders);
		discardGlue(sl, scan, poseShip, originWorld);
		BlockPos station = stationFor(sl, rackPos);
		if (station != null) {
			entity.setStationPos(station);
			if (DroneStationIndex.bind(sl, station, entity.getUUID())) {
				entity.slotIndex = DroneStationIndex.slotOf(station, entity.getUUID());
			} else if (player != null) {
				player.displayClientMessage(net.minecraft.network.chat.Component.literal(
						"§e站台已满，僚机未绑定"), true);
			}
		}
		if (player != null) {
			player.displayClientMessage(net.minecraft.network.chat.Component.literal(
					"§a僚机已离架  " + scan.blocks.size() + " 块 · 待命离地。站台：跟随/盘旋/返航"), true);
		}
		return null;
	}

	/** 优先绑同一艘船上的操作站，附近 24 格只是船上没有站时的退路。 */
	private static BlockPos stationFor(ServerLevel sl, BlockPos rackPos) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, rackPos);
		if (ship != null) {
			long shipId = VS2ReflectionHelper.getShipId(ship);
			BlockPos same = WingmanRackIndex.stationOnShip(sl, shipId);
			if (same != null) return same;
		}
		return DroneStationIndex.nearest(sl, rackPos, 24.0);
	}

	private static Vec3 worldOrigin(Object ship, BlockPos origin) {
		if (origin == null) return null;
		if (ship == null) {
			return new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
		}
		return VS2ReflectionHelper.shipyardPosToWorld(
				ship, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
	}

	private static Direction worldFacing(Object ship, Direction facing) {
		if (ship == null || facing == null) return facing == null ? Direction.NORTH : facing;
		Vec3 dir = VS2ReflectionHelper.transformDirectionToWorld(
				ship, facing.getStepX(), facing.getStepY(), facing.getStepZ());
		if (dir == null || dir.horizontalDistanceSqr() < 1.0e-6) return facing;
		return Direction.getNearest(dir.x, 0, dir.z);
	}

	/** Create 组装清块：活塞移动 + 禁掉落，Copycats/Copy Foxies 不会把伪装吐回世界。 */
	private static final int CLEAR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS
			| Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_MOVE_BY_PISTON;

	private static void clearWorldBlocks(ServerLevel sl, List<BlockPos> blocks) {
		if (sl == null || blocks == null) return;
		for (BlockPos p : blocks) {
			if (p == null || sl.getBlockState(p).isAir()) continue;
			sl.setBlock(p, Blocks.AIR.defaultBlockState(), CLEAR_FLAGS);
		}
	}

	private static List<Entity> collectCamoRiders(ServerLevel sl, LoyalWingmanScanResult scan,
			Object ship, Vec3 originWorld) {
		List<Entity> out = new ArrayList<>();
		if (sl == null || scan == null || scan.blocks.isEmpty()) return out;
		AABB yard = new AABB(scan.origin);
		for (BlockPos p : scan.blocks) {
			yard = yard.minmax(new AABB(p));
		}
		yard = yard.inflate(0.35);
		addCamoRiders(sl, yard, out);
		if (ship != null) {
			AABB world = LoyalWingmanGlueScan.aabbYardToWorld(ship, yard);
			if (world != null) addCamoRiders(sl, world, out);
		} else if (originWorld != null) {
			addCamoRiders(sl, new AABB(originWorld, originWorld).inflate(8.0), out);
		}
		return out;
	}

	private static void addCamoRiders(ServerLevel sl, AABB box, List<Entity> out) {
		if (sl == null || box == null) return;
		try {
			for (Entity e : sl.getEntities((Entity) null, box, LoyalWingmanLaunch::isCamoRider)) {
				if (e != null && e.isAlive() && !out.contains(e)) out.add(e);
			}
		} catch (Throwable ignored) {
		}
	}

	private static boolean isCamoRider(Entity e) {
		if (e == null || !e.isAlive() || e instanceof Player || e instanceof SuperGlueEntity) return false;
		if (e instanceof Fox) return true;
		try {
			String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
			return id.contains("copyfox") || id.contains("copy_fox");
		} catch (Throwable t) {
			return false;
		}
	}

	private static void mountCamoRiders(LoyalWingmanEntity host, List<Entity> riders) {
		if (host == null || riders == null) return;
		for (Entity e : riders) {
			if (e == null || !e.isAlive() || e.isPassenger() || e.isVehicle()) continue;
			try {
				e.startRiding(host, true);
			} catch (Throwable ignored) {
			}
		}
	}

	private static void discardGlue(ServerLevel sl, LoyalWingmanScanResult scan, Object ship, Vec3 originWorld) {
		AABB yard = new AABB(scan.origin);
		for (BlockPos p : scan.blocks) {
			yard = yard.minmax(new AABB(p));
		}
		yard = yard.inflate(1.0);
		discardGlueIn(sl, yard);
		if (ship != null) {
			AABB world = LoyalWingmanGlueScan.aabbYardToWorld(ship, yard);
			if (world != null) {
				discardGlueIn(sl, world);
			} else if (originWorld != null) {
				discardGlueIn(sl, new AABB(originWorld, originWorld).inflate(12.0));
			}
		}
	}

	/**
	 * 挂架在 VS 船上时，Create 默认 {@code disassemble} 会按实体世界坐标落块（海里一块）。
	 * 这里写回捕获时的船坞格，胶也落在船坞；乘客放到船体世界坐标，避免进船坞被远距守卫清掉。
	 * @return true 已拆完并 {@code discard}
	 */
	public static boolean placeBackOnShip(LoyalWingmanEntity entity) {
		if (entity == null || entity.getContraption() == null) return false;
		if (!(entity.level() instanceof ServerLevel sl)) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		StructureTransform st = restoreTransformOf(entity);
		if (st == null) return false;
		BlockPos origin = originOf(entity);
		if (origin == null || origin.equals(BlockPos.ZERO)) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, origin);
		if (ship == null && !entity.homeRack().equals(BlockPos.ZERO)) {
			ship = VS2ReflectionHelper.getShipManagingPos(sl, entity.homeRack());
		}
		ServerLevel dest = ship != null ? VS2ReflectionHelper.resolveShipyardLevel(ship, sl) : sl;
		if (dest == null) dest = sl;
		try {
			dest.getChunk(origin);
			VS2ReflectionHelper.keepShipyardRegion(dest, origin.getX() >> 4, origin.getZ() >> 4, 8);
		} catch (Throwable ignored) {
		}
		var c = entity.getContraption();
		try {
			c.stop(dest);
		} catch (Throwable ignored) {
		}
		List<Entity> riders = new ArrayList<>(entity.getPassengers());
		for (Entity r : riders) {
			try {
				r.stopRiding();
			} catch (Throwable ignored) {
			}
		}
		try {
			c.addBlocksToWorld(dest, st);
		} catch (Throwable ignored) {
		}
		Vec3 drop = entity.homeWorld();
		if (drop == null || FarCoordEntityGuard.isLethalWorldPos(drop.x, drop.y, drop.z)) {
			drop = entity.position();
		}
		for (Entity r : riders) {
			if (r == null || !r.isAlive()) continue;
			try {
				r.setPos(drop.x, drop.y + 0.2, drop.z);
			} catch (Throwable ignored) {
			}
		}
		entity.discard();
		return true;
	}

	static BlockPos originOf(LoyalWingmanEntity entity) {
		if (entity == null) return BlockPos.ZERO;
		var c = entity.getContraption();
		if (c != null && c.anchor != null && !c.anchor.equals(BlockPos.ZERO)) {
			return c.anchor.immutable();
		}
		if (!entity.homePivot().equals(BlockPos.ZERO)) return entity.homePivot();
		return entity.homeRack();
	}

	@Nullable
	static StructureTransform restoreTransformOf(LoyalWingmanEntity entity) {
		if (entity == null) return null;
		BlockPos origin = originOf(entity);
		if (origin == null || origin.equals(BlockPos.ZERO)) return null;
		boolean onShip = false;
		var lvl = entity.level();
		if (lvl != null) {
			onShip = VS2ReflectionHelper.getShipManagingPos(lvl, origin) != null
					|| (!entity.homeRack().equals(BlockPos.ZERO)
					&& VS2ReflectionHelper.getShipManagingPos(lvl, entity.homeRack()) != null);
		}
		if (!onShip && com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(
				new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5))) {
			onShip = true;
		}
		if (!onShip) return null;
		ServerLevel sl = lvl instanceof ServerLevel s ? s : null;
		return LoyalWingmanContraption.restoreToOrigin(origin, facingOf(entity, sl != null ? sl : lvl));
	}

	static Direction facingOf(LoyalWingmanEntity entity, @Nullable Level level) {
		if (entity != null && entity.homeFacingSet()) {
			Direction stored = entity.homeFacing();
			if (stored != null && stored.getAxis().isHorizontal()) return stored;
		}
		if (level != null && entity != null && !entity.homeRack().equals(BlockPos.ZERO)) {
			try {
				var st = level.getBlockState(entity.homeRack());
				if (st.hasProperty(LoyalWingmanRackBlock.FACING)) {
					return st.getValue(LoyalWingmanRackBlock.FACING);
				}
				if (st.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) {
					return st.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
				}
			} catch (Throwable ignored) {
			}
		}
		return Direction.SOUTH;
	}

	private static void discardGlueIn(ServerLevel sl, AABB box) {
		if (sl == null || box == null) return;
		try {
			for (SuperGlueEntity glue : sl.getEntitiesOfClass(SuperGlueEntity.class, box.inflate(1.0),
					e -> e != null && e.isAlive())) {
				glue.discard();
			}
		} catch (Throwable ignored) {
		}
	}
}
