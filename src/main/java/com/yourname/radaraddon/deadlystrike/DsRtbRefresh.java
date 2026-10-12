package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 返航：记下示意图，删船，N 秒后 /cai spawn 原样满弹。不改 {@code VS2ShipOps.deleteShip} 内部。
 */
public final class DsRtbRefresh {

	private static final CopyOnWriteArrayList<DsRtbJob> JOBS = new CopyOnWriteArrayList<>();

	private DsRtbRefresh() {
	}

	public static boolean begin(ServerLevel level, long shipId, BlockPos worldPos, Object ship, float seconds) {
		if (level == null || shipId <= 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		String ns = DsPolicyStore.hostNs(shipId);
		String name = DsPolicyStore.hostName(shipId);
		if (name == null || name.isBlank()) {
			String slug = DsPolicyStore.hostSlug(shipId);
			ns = nsOfSlug(slug);
			name = nameOfSlug(slug);
		}
		if (name == null || name.isBlank()) {
			return false;
		}
		if (ns == null || ns.isBlank()) {
			ns = DsTaovPoolInsert.nsOf(name);
		}
		if (ns == null || ns.isBlank()) {
			ns = "default";
		}
		Vec3 pos = shipPos(ship);
		if (pos == null && worldPos != null) {
			pos = Vec3.atCenterOf(worldPos);
		}
		if (pos == null) {
			return false;
		}
		DsRtbJob job = new DsRtbJob();
		job.dim = level.dimension() == null || level.dimension().location() == null
				? "" : level.dimension().location().toString();
		job.ns = ns;
		job.name = name;
		job.x = pos.x;
		job.y = pos.y;
		job.z = pos.z;
		job.yawRad = VS2ReflectionHelper.getShipYawRadians(ship);
		float sec = seconds > 0.2f ? seconds : 5.0f;
		job.dueTick = level.getGameTime() + Math.max(20, Math.round(sec * 20.0f));
		DsProgram prog = DsPolicyStore.program(shipId);
		if (prog instanceof DsGraphProgram graph) {
			job.graph = new DsGraphProgram(graph.copyNodes());
		}
		job.policy = DsPolicyStore.policy(shipId);
		job.air = DsPolicyStore.hostAir(shipId);
		job.bomber = DsPolicyStore.hostBomber(shipId);
		JOBS.add(job);
		DsHooks.clear(shipId);
		VS2ShipOps.deleteShip(level, ship);
		return true;
	}

	public static void tick(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || JOBS.isEmpty()) {
			return;
		}
		String dim = level.dimension() == null || level.dimension().location() == null
				? "" : level.dimension().location().toString();
		long now = level.getGameTime();
		List<DsRtbJob> drop = new ArrayList<>();
		for (DsRtbJob job : JOBS) {
			if (job == null || !dim.equals(job.dim)) {
				continue;
			}
			if (now < job.dueTick) {
				continue;
			}
			if (!job.spawned) {
				spawn(level, job);
				job.spawned = true;
			}
			long newId = findNewShip(level, job);
			if (newId > 0L) {
				adopt(level, job, newId);
				drop.add(job);
				continue;
			}
			if (now > job.dueTick + 80L) {
				drop.add(job);
			}
		}
		if (!drop.isEmpty()) {
			JOBS.removeAll(drop);
		}
	}

	private static void spawn(ServerLevel level, DsRtbJob job) {
		MinecraftServer server = level.getServer();
		if (server == null || job.name == null || job.name.isBlank()) {
			return;
		}
		try {
			CommandSourceStack src = server.createCommandSourceStack()
					.withLevel(level)
					.withPosition(new Vec3(job.x, job.y, job.z))
					.withPermission(4)
					.withSuppressedOutput();
			String cmd = "cai spawn " + job.ns + " " + job.name;
			server.getCommands().performPrefixedCommand(src, cmd);
		} catch (Throwable ignored) {
		}
	}

	private static long findNewShip(ServerLevel level, DsRtbJob job) {
		long best = 0L;
		double bestD = 80.0 * 80.0;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			if (ship == null) {
				continue;
			}
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L) {
				continue;
			}
			Vec3 c = shipPos(ship);
			if (c == null) {
				continue;
			}
			double dx = c.x - job.x;
			double dz = c.z - job.z;
			double d = dx * dx + dz * dz;
			if (d < bestD) {
				bestD = d;
				best = id;
			}
		}
		return best;
	}

	private static void adopt(ServerLevel level, DsRtbJob job, long shipId) {
		if (job.graph != null) {
			DsHooks.setProgram(shipId, job.graph);
		}
		if (job.policy != null) {
			DsPolicyStore.setPolicy(shipId, job.policy);
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(level, shipId);
		}
		Vec3 c = shipPos(ship);
		BlockPos pos = c == null ? BlockPos.containing(job.x, job.y, job.z) : BlockPos.containing(c);
		DsPolicyStore.rememberHost(shipId, pos, job.dim, job.air, job.bomber, job.name);
		DsPolicyStore.rememberSchematic(shipId, job.ns, job.name);
		if (job.graph != null) {
			DsTaovTuneApply.apply(level, shipId, job.graph);
		}
	}

	private static Vec3 shipPos(Object ship) {
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		if (pos != null) {
			return pos;
		}
		net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(ship);
		return box == null ? null : box.getCenter();
	}

	public static String nsOfSlug(String slug) {
		if (slug == null || slug.isBlank()) {
			return "default";
		}
		String s = slug.trim();
		int dash = s.indexOf('-');
		if (dash > 0 && dash < s.length() - 1) {
			return s.substring(0, dash);
		}
		String ns = DsTaovPoolInsert.nsOf(s);
		return ns == null || ns.isBlank() ? "default" : ns;
	}

	public static String nameOfSlug(String slug) {
		if (slug == null || slug.isBlank()) {
			return "";
		}
		String s = slug.trim();
		int dash = s.indexOf('-');
		if (dash > 0 && dash < s.length() - 1) {
			return s.substring(dash + 1);
		}
		return s.toLowerCase(Locale.ROOT);
	}
}
