package com.yourname.radaraddon.compat.create;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * /myship 出入库会把 Create {@code Network}（整网 SU + Size + 旧 Id）和旧船坞 {@code Source}
 * 写进新船。第一个 BE {@code initFromTE} 把整网应力填进虚空桶，齿轮箱显示「虚空消耗」、整船过载。
 * 创造马达只是让转速非 0，传播器才能把 Source 改回邻格。
 * <p>
 * 已在世界里的船不会走蓝图 sanitize：读盘仍按同一个 Id {@code addSilently}，
 * 不相连的机器共享一张网 → 全船过载、引擎因 overstressed 发不出力。
 */
public final class CreateKineticRedeploy {

	/** Paste depth: a deploy that calls another deploy must not end the outer paste early (its remaining blocks would
	 *  keep their saved Network.Id and join the old network: the "void stress" this class exists for). */
	private static final ThreadLocal<int[]> SCHEMATIC_PASTE = ThreadLocal.withInitial(() -> new int[1]);

	private CreateKineticRedeploy() {}

	public static void beginSchematicPaste() {
		SCHEMATIC_PASTE.get()[0]++;
	}

	public static void endSchematicPaste() {
		int[] d = SCHEMATIC_PASTE.get();
		if (--d[0] <= 0) SCHEMATIC_PASTE.remove();
	}

	public static boolean isSchematicPaste() {
		return SCHEMATIC_PASTE.get()[0] > 0;
	}

	public static void sanitizeNbt(CompoundTag tag) {
		sanitizeNbtDeep(tag, 0);
	}

	/**
	 * Contraption 实体 NBT 里方块 BE 嵌在 {@code Contraption.Blocks[].nbt}，
	 * 只清顶层 Network 会把旧网 Id 带进虚空桶。
	 */
	private static void sanitizeNbtDeep(CompoundTag tag, int depth) {
		if (tag == null || tag.isEmpty() || depth > 16) {
			return;
		}
		stripKineticKeys(tag);
		for (String key : new ArrayList<>(tag.getAllKeys())) {
			Tag t = tag.get(key);
			if (t instanceof CompoundTag ct) {
				sanitizeNbtDeep(ct, depth + 1);
			} else if (t instanceof ListTag lt && lt.getElementType() == Tag.TAG_COMPOUND) {
				for (int i = 0; i < lt.size(); i++) {
					sanitizeNbtDeep(lt.getCompound(i), depth + 1);
				}
			}
		}
	}

	/**
	 * Create 官方贴蓝图靠 {@code wasMoved} 跳过这些键。0.5.1j {@code write()} 实际写出：
	 * {@code Speed}、{@code Source}、{@code Network.{Id,Stress,Capacity,Size,AddedStress,AddedCapacity}}。
	 */
	public static void stripKineticIdentity(CompoundTag tag) {
		if (tag == null || tag.isEmpty()) {
			return;
		}
		stripKineticKeys(tag);
	}

	private static void stripKineticKeys(CompoundTag tag) {
		boolean kinetic = tag.contains("Network")
				|| tag.contains("Source")
				|| tag.contains("NeedsSpeedUpdate")
				|| (tag.contains("Speed") && looksCreateKinetic(tag));
		if (!kinetic) {
			return;
		}
		tag.remove("Network");
		tag.remove("Source");
		tag.remove("Speed");
		tag.remove("AddedStress");
		tag.remove("AddedCapacity");
		tag.putBoolean("NeedsSpeedUpdate", true);
	}

	private static boolean looksCreateKinetic(CompoundTag tag) {
		String id = tag.contains("id", Tag.TAG_STRING) ? tag.getString("id") : "";
		if (id.startsWith("create:")) {
			return true;
		}
		String low = id.toLowerCase(java.util.Locale.ROOT);
		return low.contains("shaft") || low.contains("gearbox") || low.contains("kinetic")
				|| low.contains("cogwheel") || low.contains("clutch") || low.contains("gearshift");
	}

	public static void beforeLoad(BlockEntity be) {
		if (!(be instanceof KineticBlockEntity kinetic)) {
			return;
		}
		if (CreateKineticLocal.shouldPreserveKineticIdentity(kinetic)) {
			return;
		}
		kinetic.warnOfMovement();
	}

	/** 灌完 NBT 后再清一次，防止 VS relocate 的 save/load 把世界坐标 Source 写回来。 */
	public static void afterLoad(BlockEntity be) {
		if (!(be instanceof KineticBlockEntity kinetic)) {
			return;
		}
		if (CreateKineticLocal.shouldPreserveKineticIdentity(kinetic)) {
			return;
		}
		if (!isSchematicPaste() && !CreateKineticLocal.isOnShip(kinetic)) {
			return;
		}
		kinetic.clearKineticInformation();
		kinetic.warnOfMovement();
		kinetic.updateSpeed = true;
	}

	/**
	 * 船上不要按存档里的 Network.Id 并网。{@code initialize} 里 {@code initFromTE}
	 * 会把整船 Size/Stress 倒进虚空桶，随后所有同 Id 的齿轮箱进同一张网。
	 */
	public static void forgetSavedShipNetwork(KineticBlockEntity kinetic) {
		if (kinetic == null || CreateKineticLocal.shouldPreserveKineticIdentity(kinetic)) {
			return;
		}
		// 官方只在搬家（wasMoved / 贴蓝图）时丢掉 Network.Id。同坐标读盘要留给 Create
		// initFromTE + addSilently 自己扣虚空桶。
		if (!isSchematicPaste()) {
			return;
		}
		Level level = kinetic.getLevel();
		if (level == null || level.isClientSide || !kinetic.hasNetwork()) {
			return;
		}
		kinetic.clearKineticInformation();
		kinetic.updateSpeed = true;
	}

	public static void refreshBoilerIfController(Object be) {
		if (!(be instanceof FluidTankBlockEntity tank)) {
			return;
		}
		Level level = tank.getLevel();
		if (level == null || level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!isSchematicPaste() && !CreateKineticLocal.isOnShip(level, tank.getBlockPos())) {
			return;
		}
		if (!tank.isController()) {
			return;
		}
		try {
			tank.updateBoilerState();
		} catch (Exception ignored) {
		}
	}

	/**
	 * 成员已经全部加载、却不是一张物理连通图 → 按邻格重建网（等同拆了重放，不掉方块）。
	 * @return true 若执行了拆网
	 */
	public static boolean splitIfWifiMerged(Collection<KineticBlockEntity> members) {
		if (members == null || members.size() < 2) {
			return false;
		}
		List<KineticBlockEntity> live = new ArrayList<>(members.size());
		boolean anyShip = false;
		for (KineticBlockEntity m : members) {
			if (m == null || m.isRemoved()) {
				continue;
			}
			Level level = m.getLevel();
			BlockPos pos = m.getBlockPos();
			if (level == null || level.isClientSide || pos == null || !level.isLoaded(pos)) {
				return false;
			}
			if (CreateKineticLocal.isOnShip(m)) {
				anyShip = true;
			}
			live.add(m);
		}
		if (!anyShip || live.size() < 2) {
			return false;
		}
		if (!hasDisconnectedComponent(live)) {
			return false;
		}
		reattachMembers(live);
		return true;
	}

	private static boolean hasDisconnectedComponent(List<KineticBlockEntity> live) {
		Map<Long, KineticBlockEntity> byPos = new HashMap<>(live.size() * 2);
		for (KineticBlockEntity m : live) {
			byPos.put(m.getBlockPos().asLong(), m);
		}
		Set<KineticBlockEntity> remaining = new HashSet<>(live);
		ArrayDeque<KineticBlockEntity> q = new ArrayDeque<>();
		KineticBlockEntity start = live.get(0);
		q.add(start);
		remaining.remove(start);
		while (!q.isEmpty()) {
			KineticBlockEntity cur = q.poll();
			BlockPos p = cur.getBlockPos();
			for (Direction d : Direction.values()) {
				offerLocal(byPos.get(p.relative(d).asLong()), remaining, q);
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						int manh = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
						if (manh != 2) {
							continue;
						}
						offerLocal(byPos.get(p.offset(dx, dy, dz).asLong()), remaining, q);
					}
				}
			}
		}
		if (remaining.isEmpty()) {
			return false;
		}
		Set<KineticBlockEntity> seen = new HashSet<>(live);
		seen.removeAll(remaining);
		boolean progressed = true;
		while (progressed && !remaining.isEmpty()) {
			progressed = false;
			List<KineticBlockEntity> snapshot = new ArrayList<>(seen);
			Iterator<KineticBlockEntity> it = remaining.iterator();
			while (it.hasNext()) {
				KineticBlockEntity cand = it.next();
				BlockPos cp = cand.getBlockPos();
				for (KineticBlockEntity s : snapshot) {
					BlockPos sp = s.getBlockPos();
					int cheb = Math.max(Math.max(Math.abs(cp.getX() - sp.getX()), Math.abs(cp.getY() - sp.getY())),
							Math.abs(cp.getZ() - sp.getZ()));
					if (cheb > 16) {
						continue;
					}
					if (CreateKineticLocal.physicallyLinked(cand, s)) {
						it.remove();
						seen.add(cand);
						progressed = true;
						break;
					}
				}
			}
		}
		return !remaining.isEmpty();
	}

	private static void offerLocal(KineticBlockEntity n, Set<KineticBlockEntity> remaining, ArrayDeque<KineticBlockEntity> q) {
		if (n == null || !remaining.remove(n)) {
			return;
		}
		q.add(n);
	}

	public static void reattachMembers(Collection<KineticBlockEntity> members) {
		if (members == null || members.isEmpty()) {
			return;
		}
		List<KineticBlockEntity> copy = new ArrayList<>(members);
		for (KineticBlockEntity kinetic : copy) {
			if (kinetic == null || kinetic.isRemoved()) {
				continue;
			}
			if (CreateKineticLocal.shouldPreserveKineticIdentity(kinetic)) {
				continue;
			}
			try {
				if (kinetic.hasNetwork() || kinetic.hasSource()) {
					kinetic.removeSource();
				}
				kinetic.clearKineticInformation();
				kinetic.attachKinetics();
			} catch (Exception ignored) {
			}
		}
	}

	public static void reattachShip(ServerLevel yard, Object ship) {
		if (yard == null || ship == null) {
			return;
		}
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		if (box == null) {
			return;
		}
		int minX = (int) Math.floor(box.minX);
		int minY = (int) Math.floor(box.minY);
		int minZ = (int) Math.floor(box.minZ);
		int maxX = (int) Math.ceil(box.maxX);
		int maxY = (int) Math.ceil(box.maxY);
		int maxZ = (int) Math.ceil(box.maxZ);
		for (int x = minX; x < maxX; x++) {
			for (int y = minY; y < maxY; y++) {
				for (int z = minZ; z < maxZ; z++) {
					BlockPos pos = new BlockPos(x, y, z);
					if (!yard.isLoaded(pos)) {
						continue;
					}
					BlockEntity be = CreateKineticLocal.existingBlockEntity(yard, pos);
					if (be instanceof FluidTankBlockEntity tank) {
						refreshBoilerIfController(tank);
					}
					if (!(be instanceof KineticBlockEntity kinetic) || kinetic.isRemoved()) {
						continue;
					}
					if (CreateKineticLocal.shouldPreserveKineticIdentity(kinetic)) {
						continue;
					}
					try {
						if (kinetic.hasNetwork() || kinetic.hasSource()) {
							kinetic.removeSource();
						}
						kinetic.clearKineticInformation();
						kinetic.attachKinetics();
					} catch (Exception ignored) {
					}
				}
			}
		}
	}

	public static void scheduleReattach(MinecraftServer server, ServerLevel yard, Object ship) {
		if (server == null || yard == null || ship == null) {
			return;
		}
		int now = server.getTickCount();
		for (int delay : new int[]{1, 8, 20, 40}) {
			server.tell(new TickTask(now + delay, () -> {
				try {
					reattachShip(yard, ship);
				} catch (Exception ignored) {
				}
			}));
		}
	}
}
