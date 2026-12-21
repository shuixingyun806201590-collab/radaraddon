package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 返航排队。先记住当时在场的船，生成出唯一的新船才删旧船并交接。
 * 认不出新船时不改旁边的船，旧船继续留着。
 */
public final class DsRtbRefresh {

	private static final CopyOnWriteArrayList<DsRtbJob> JOBS = new CopyOnWriteArrayList<>();
	private static final Set<Long> HOLD = ConcurrentHashMap.newKeySet();
	private static boolean jobsLoaded;

	private DsRtbRefresh() {
	}

    public static void clearSession() { JOBS.clear(); HOLD.clear(); jobsLoaded = false; }

	public static boolean holding(long shipId) {
		return shipId > 0L && HOLD.contains(shipId);
	}

	public static boolean begin(ServerLevel level, long shipId, BlockPos worldPos, Object ship, float seconds) {
		if (level == null || shipId <= 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		// Never retire a hull parked in TAOV's pool (SP-1, user 10-26 "我也不删你的怪"; 10-25 log: pooled 313 / 314 were deleted, emptying the
		// pool TAOV and /cai spawn from). Restored from 94de5195, which the 10-24 legacy-AI restore had taken out with the rest.
		if (com.yourname.radaraddon.arena.TaovAiBridge.pooled(shipId)) {
			return false;
		}
        // Campaign hulls already have a persistent owner. A temporary empty
        // inventory during assembly must never replace that owner's VS ship.
        if (CampaignBodies.member(level, shipId)) {
            CampaignBodies.pilotReturn(level, shipId);
            return false;
        }
        // V2 uses the returned ship from its own copy. The command path cannot name that ship.
        if (com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(shipId)) {
            return DsRtbExchange.start(level, shipId, worldPos, ship);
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
		if (holding(shipId)) {
			return true;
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
		com.yourname.radaraddon.deadlystrike.v2.DsAiAsset asset =
				com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.asset(shipId);
		if (asset != null) {
			job.assetId = asset.ref.assetId;
			job.assetRevision = asset.ref.revision;
			job.brainText = com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.encode(asset);
		}
		job.oldShipId = shipId;
		job.seenIds = idsNow(level);
		JOBS.add(job);
		HOLD.add(shipId);
		saveJobs(level);
		return true;
	}

	public static void tick(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		loadJobs(level);
		if (JOBS.isEmpty()) {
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
			if (job.brainText != null && !job.brainText.isBlank() || job.assetId != null && !job.assetId.isBlank()) {
                HOLD.remove(job.oldShipId);
                continue; // Keep the pending record for recovery; never respawn/adopt a V2 job by distance.
            }
            // Includes jobs loaded from saves made before this ownership guard.
            // Drop the pending action only. No retirement, copy or nearby adoption.
            if (CampaignBodies.member(level, job.oldShipId)
                    || com.yourname.radaraddon.arena.TaovAiBridge.pooled(job.oldShipId)) {
                HOLD.remove(job.oldShipId);
                drop.add(job);
                continue;
            }
            if (now < job.dueTick) {
				continue;
			}
			if (!job.spawned) {
				// Persist first: a restart after this point must not issue a second /cai spawn.
				job.spawned = true;
				saveJobs(level);
				// Clear the slot before spawning: the old hull at the same coordinates made the copy overlap it,
				// and keeping it after a failed adoption left two full ships.
				retireOld(level, job);
				spawn(level, job);
			}
			long newId = findNewShip(level, job);
			if (newId > 0L) {
				adopt(level, job, newId);
				drop.add(job);
				continue;
			}
			if (now > job.dueTick + 80L) {
				HOLD.remove(job.oldShipId);
				drop.add(job);
			}
		}
		if (!drop.isEmpty()) {
			JOBS.removeAll(drop);
			saveJobs(level);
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
		if (job.seenIds == null) {
			return 0L;
		}
		long found = 0L;
		double bestD = 80.0 * 80.0;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			if (ship == null) {
				continue;
			}
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L || seen(job, id) || CampaignBodies.member(level, id)) {
				continue;
			}
			Vec3 c = shipPos(ship);
			if (c == null) {
				continue;
			}
			double dx = c.x - job.x;
			double dz = c.z - job.z;
			double d = dx * dx + dz * dz;
			if (d >= bestD) {
				continue;
			}
			// Only ships that appeared after begin() are candidates; a blueprint with companions spawns
			// several, so take the nearest instead of refusing (which left the copy without its program).
			bestD = d;
			found = id;
		}
		return found;
	}

	private static void adopt(ServerLevel level, DsRtbJob job, long shipId) {
		if (job.oldShipId != shipId) retireOld(level, job);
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
		if (job.brainText != null && !job.brainText.isBlank()) {
			com.yourname.radaraddon.deadlystrike.v2.DsAiAsset asset =
					com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.decode(job.brainText);
			com.yourname.radaraddon.deadlystrike.v2.DsCompileResult compiled = asset == null
					? null : com.yourname.radaraddon.deadlystrike.v2.DsModuleCompiler.compile(asset.brain);
			if (compiled != null && compiled.ok()) {
				com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.bind(
						shipId, new com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime(compiled.brain));
				com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.remember(shipId, asset);
			}
		}
	}

	private static void retireOld(ServerLevel level, DsRtbJob job) {
		if (job.oldShipId <= 0L) return;
		Object old = VS2ReflectionHelper.getLoadedShipById(level, job.oldShipId);
		if (old == null) {
			old = VS2ReflectionHelper.getShipById(level, job.oldShipId);
		}
		DsHooks.clear(job.oldShipId);
		if (old != null) {
			VS2ShipOps.deleteShip(level, old);
		}
		HOLD.remove(job.oldShipId);
	}

	private static Vec3 shipPos(Object ship) {
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		if (pos != null) {
			return pos;
		}
		net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(ship);
		return box == null ? null : box.getCenter();
	}

	private static long[] idsNow(ServerLevel level) {
		List<Object> ships = VS2ReflectionHelper.getAllShips(level);
		long[] ids = new long[ships.size()];
		int n = 0;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id > 0L) {
				ids[n++] = id;
			}
		}
		return java.util.Arrays.copyOf(ids, n);
	}

	private static boolean seen(DsRtbJob job, long id) {
		if (job.seenIds == null) {
			return true;
		}
		for (long seen : job.seenIds) {
			if (seen == id) {
				return true;
			}
		}
		return false;
	}

	private static Path jobFile(ServerLevel level) {
		MinecraftServer server = level.getServer();
		if (server == null) {
			return null;
		}
		return server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("ds-rtb-jobs.txt");
	}

	private static void loadJobs(ServerLevel level) {
		if (jobsLoaded) {
			return;
		}
		jobsLoaded = true;
		Path file = jobFile(level);
		if (file == null || !Files.exists(file)) {
			return;
		}
		try {
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				DsRtbJob job = parseJob(file.getParent(), line);
				if (job == null) {
					continue;
				}
				JOBS.add(job);
				if (job.oldShipId > 0L && job.brainText.isBlank() && job.assetId.isBlank()) {
					HOLD.add(job.oldShipId);
				}
			}
		} catch (Exception ignored) {
		}
	}

	private static void saveJobs(ServerLevel level) {
		Path file = jobFile(level);
		if (file == null) {
			return;
		}
		try {
			List<String> lines = new ArrayList<>();
			for (DsRtbJob job : JOBS) {
				if (job == null) {
					continue;
				}
				lines.add(job.dim + "\t" + job.ns + "\t" + job.name + "\t" + job.x + "\t" + job.y + "\t" + job.z + "\t"
						+ job.yawRad + "\t" + job.dueTick + "\t" + job.oldShipId + "\t" + job.assetId + "\t"
						+ job.assetRevision + "\t" + seenText(job.seenIds) + "\t" + job.spawned);
				if (job.brainText != null && !job.brainText.isBlank() && job.oldShipId > 0L) {
					Files.writeString(file.getParent().resolve("ds-rtb-" + job.oldShipId + ".txt"), job.brainText,
							StandardCharsets.UTF_8);
				}
			}
			Files.write(file, lines, StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	private static String seenText(long[] ids) {
		if (ids == null || ids.length == 0) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < ids.length; i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(ids[i]);
		}
		return sb.toString();
	}

	private static DsRtbJob parseJob(Path dir, String line) {
		if (line == null || line.isBlank()) {
			return null;
		}
		String[] p = line.split("\t", -1);
		if (p.length < 12) {
			return null;
		}
		DsRtbJob job = new DsRtbJob();
		job.dim = p[0];
		job.ns = p[1];
		job.name = p[2];
		job.x = Double.parseDouble(p[3]);
		job.y = Double.parseDouble(p[4]);
		job.z = Double.parseDouble(p[5]);
		job.yawRad = Double.parseDouble(p[6]);
		job.dueTick = Long.parseLong(p[7]);
		job.oldShipId = Long.parseLong(p[8]);
		job.assetId = p[9];
		job.assetRevision = Integer.parseInt(p[10]);
		if (!p[11].isBlank()) {
			String[] ids = p[11].split(",");
			job.seenIds = new long[ids.length];
			for (int i = 0; i < ids.length; i++) {
				job.seenIds[i] = Long.parseLong(ids[i]);
			}
		} else {
			job.seenIds = new long[0];
		}
		// Field 13 was added later; older lines have not spawned yet.
		job.spawned = p.length > 12 && Boolean.parseBoolean(p[12]);
		Path brain = dir.resolve("ds-rtb-" + job.oldShipId + ".txt");
		try {
			if (Files.exists(brain)) {
				job.brainText = Files.readString(brain, StandardCharsets.UTF_8);
			}
		} catch (Exception ignored) {
			job.brainText = "";
		}
		return job;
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
