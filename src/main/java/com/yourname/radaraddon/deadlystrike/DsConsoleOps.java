package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * 指挥台和船上策略之间的读写。武备只经 {@link DsHooks#loadout}。
 */
public final class DsConsoleOps {

	private DsConsoleOps() {
	}

	public static void open(ServerPlayer player, Level level, BlockPos pos) {
		DsConsoleHost console = find(player, level, pos);
		boolean allowed = console != null && allow(player, pos, console);
		if (console == null || !allowed) {
			return;
		}
		DsLibraryOps.sendList(player, pos, "");
	}

	public static void openEditor(ServerPlayer player, BlockPos pos) {
		DsConsoleHost console = find(player, player == null ? null : player.serverLevel(), pos);
		if (console == null || !allow(player, pos, console)) {
			return;
		}
		sendEditor(player, console);
	}

	public static void openEditorGraph(ServerPlayer player, DsConsoleHost gate, DsGraphProgram graph) {
		if (player == null || gate == null || !allow(player, gate.getBlockPos(), gate)) {
			return;
		}
		DsGraphProgram shown = graph != null && !graph.isEmpty() ? graph : gate.defaultProgram();
		long ship = shipOf(gate.getLevel(), gate.getBlockPos());
		DsLoadout load = ship > 0L
				? DsHooks.loadout(player.serverLevel(), ship)
				: DsLoadout.empty(0L, 0L);
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(shown, gate.policy());
		DsPolicyChannel.sendToClient(player, DsPolicySyncPacket.capture(
				gate.getBlockPos(), ship, policy, true, shown, load, gate.airConsole()));
	}

	public static boolean openEditorRemote(ServerPlayer player, DsConsoleHost gate, long shipId) {
		if (player == null || gate == null || shipId <= 0L || !allow(player, gate.getBlockPos(), gate)) {
			return false;
		}
		BlockPos target = DsPolicyStore.hostPos(shipId);
		if (target == null) {
			return false;
		}
		DsConsoleHost remote = findRemote(player, shipId, target);
		if (remote == null) {
			return false;
		}
		String dim = dimensionOf(remote.getLevel());
		DsEditGrant.remember(player.getUUID(), remote.getBlockPos(), shipId, dim,
				DsHostGeneration.current(dim, shipId, remote.getBlockPos()));
		sendEditor(player, remote);
		return true;
	}

	private static void sendEditor(ServerPlayer player, DsConsoleHost console) {
		long ship = shipOf(console.getLevel(), console.getBlockPos());
		DsLoadout load = ship > 0L
				? DsHooks.loadout(player.serverLevel(), ship)
				: DsLoadout.empty(0L, 0L);
		DsGraphProgram shown = console.customProgram() && console.program() != null && !console.program().isEmpty()
				? console.program()
				: console.defaultProgram();
		DsPolicyChannel.sendToClient(player, DsPolicySyncPacket.capture(
				console.getBlockPos(), ship, console.policy(), console.customProgram(), shown, load,
				console.airConsole()));
	}

	public static DsConsoleHost hostOf(ServerPlayer player, BlockPos pos) {
		if (player == null || pos == null) {
			return null;
		}
		DsConsoleHost console = find(player, player.serverLevel(), pos);
		if (console == null || !allow(player, pos, console)) {
			return null;
		}
		return console;
	}

	public static void apply(ServerPlayer player, DsPolicySavePacket pkt) {
		if (player == null || pkt == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.serverLevel())) {
			return;
		}
		DsConsoleHost console = find(player, player.serverLevel(), pkt.pos);
		if (console == null || !allow(player, pkt.pos, console)) {
			return;
		}
		if (hasV2(console) || com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(shipOf(console.getLevel(), console.getBlockPos()))) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("V2方案请在AI工坊修改"), false);
            return;
        }
        DsGraphProgram graph = pkt.program == null ? null : pkt.program.readyToInstall();
		boolean custom = graph != null && !graph.isEmpty();
		DsEngagePolicy merged = DsEngagePolicy.fromProgram(graph, DsPolicySyncPacket.copyPolicy(pkt.policy));
		console.applyLocal(merged, custom, graph);
		DsHostGeneration.bump(dimensionOf(console.getLevel()), shipOf(console.getLevel(), console.getBlockPos()),
				console.getBlockPos());
		stampAirHosts(console, merged, custom, graph);
		long ship = shipOf(console.getLevel(), console.getBlockPos());
		if (ship > 0L) {
			if (custom) {
				DsPolicyStore.markWritten(ship);
			}
			if (graph != null) {
				DsTaovTuneApply.apply(player.serverLevel(), ship, graph);
			}
		}
	}

	public static void push(DsConsoleHost console) {
		if (console == null) {
			return;
		}
		Level level = console.getLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		long ship = shipOf(level, console.getBlockPos());
		if (ship <= 0L) {
			return;
		}
        if (hasV2(console) || com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(ship)) return;
		if (com.yourname.radaraddon.strike.BomberRaidOps.isMember(ship)) {
			return;
		}
		if (!console.airConsole() && level instanceof ServerLevel sl
				&& DsLoadoutScan.of(sl, ship).hasAirBrain) {
			return;
		}
		boolean customNow = console.customProgram() && console.program() != null
				&& !console.program().isEmpty();
		BlockPos at = console.getBlockPos();
		BlockPos owner = DsPolicyStore.hostPos(ship);
		long seen = DsPolicyStore.hostSeen(ship);
		if (owner != null && at != null && !owner.equals(at) && seen > 0L
				&& System.currentTimeMillis() - seen < 25000L) {
			if (!customNow || DsPolicyStore.written(ship)) {
				return;
			}
		}
		DsHooks.setPolicy(ship, DsPolicySyncPacket.copyPolicy(console.policy()));
		DsGraphProgram graph = null;
		if (customNow) {
			graph = console.program();
			DsHooks.setProgram(ship, graph);
			DsPolicyStore.markWritten(ship);
		} else if (console.airConsole()) {
			if (DsPolicyStore.written(ship)) {
				return;
			}
			graph = console.defaultProgram();
			DsHooks.setProgram(ship, graph);
		} else {
			DsHooks.setProgram(ship, null);
		}
		String slug = "";
		Object vs = VS2ReflectionHelper.getLoadedShipManagingPos(level, console.getBlockPos());
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipManagingPos(level, console.getBlockPos());
		}
		if (vs != null) {
			slug = VS2ReflectionHelper.getShipSlug(vs);
		}
		String dim = "";
		if (level.dimension() != null && level.dimension().location() != null) {
			dim = level.dimension().location().toString();
		}
		boolean bomber = graph != null && DsGraphProgram.looksLikeBomber(graph);
		DsPolicyStore.rememberHost(ship, console.getBlockPos(), dim, console.airConsole(), bomber,
				slug == null ? "" : slug);
	}

	public static boolean stampAirHosts(DsConsoleHost source, DsEngagePolicy policy, boolean custom,
			DsGraphProgram graph) {
		if (source == null || !source.airConsole()) {
			return false;
		}
		Level level = source.getLevel();
		BlockPos origin = source.getBlockPos();
		if (!(level instanceof ServerLevel sl) || origin == null) {
			return false;
		}
		long ship = shipOf(sl, origin);
		if (ship <= 0L) {
			return false;
		}
		Object vs = VS2ReflectionHelper.getLoadedShipManagingPos(sl, origin);
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipManagingPos(sl, origin);
		}
		AABB yard = vs == null ? null : VS2ReflectionHelper.getShipyardAABB(vs);
		if (!DsHostScope.include(yard != null, ship, ship)) {
			return false;
		}
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(vs, sl);
		if (yardLevel == null) {
			yardLevel = sl;
		}
		java.util.function.Consumer<BlockEntity> stamp = be -> {
			if (!(be instanceof DsConsoleHost host) || !host.airConsole() || host.getBlockPos() == null) {
				return;
			}
			if (origin.equals(host.getBlockPos())) {
				return;
			}
			if (hasV2(host)) return;
            long hostShip = shipOf(host.getLevel() == null ? sl : host.getLevel(), host.getBlockPos());
			if (!DsHostScope.include(true, ship, hostShip)) {
				return;
			}
			DsGraphProgram copy = graph == null ? null : new DsGraphProgram(graph.copyNodes());
			host.applyLocal(DsPolicySyncPacket.copyPolicy(policy), custom, copy);
			DsHostGeneration.bump(dimensionOf(host.getLevel()), hostShip, host.getBlockPos());
		};
		ExistingBlockEntities.forEachBox(yardLevel,
				(int) Math.floor(yard.minX), (int) Math.floor(yard.minY), (int) Math.floor(yard.minZ),
				(int) Math.ceil(yard.maxX), (int) Math.ceil(yard.maxY), (int) Math.ceil(yard.maxZ),
				stamp);
		return true;
	}

	public static long shipOf(Level level, BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 0L;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		}
		if (ship == null) {
			return 0L;
		}
		long id = VS2ReflectionHelper.getShipId(ship);
		return id > 0L ? id : 0L;
	}

	private static DsConsoleHost find(ServerPlayer player, Level level, BlockPos pos) {
		BlockEntity be = ExistingBlockEntities.get(level, pos);
		if (!(be instanceof DsConsoleHost) && player != null) {
			be = ExistingBlockEntities.sensorFor(player, pos);
		}
		if (be instanceof DsConsoleHost host) {
			return host;
		}
		if (player == null || pos == null) {
			return null;
		}
		for (long id : DsPolicyStore.liveHostIds()) {
			BlockPos hp = DsPolicyStore.hostPos(id);
			if (pos.equals(hp)) {
				return findRemote(player, id, pos);
			}
		}
		return null;
	}

	private static DsConsoleHost findRemote(ServerPlayer player, long shipId, BlockPos pos) {
		if (player == null || player.server == null || pos == null || shipId <= 0L) {
			return null;
		}
		String dim = DsPolicyStore.hostDim(shipId);
		if (dim == null || dim.isBlank()) {
			return null;
		}
		try {
			ResourceLocation rl = new ResourceLocation(dim);
			ServerLevel sl = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
			BlockEntity be = ExistingBlockEntities.get(sl, pos);
			if (be instanceof DsConsoleHost host
					&& DsHostScope.sameShip(shipId, shipOf(sl, host.getBlockPos()))) {
				return host;
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	private static boolean allow(ServerPlayer player, BlockPos asked, DsConsoleHost console) {
		if (player == null || console == null) {
			return false;
		}
		String dim = dimensionOf(console.getLevel());
		long consoleShip = shipOf(console.getLevel(), console.getBlockPos());
		int askedGen = DsHostGeneration.current(dim, consoleShip, asked);
		int hostGen = DsHostGeneration.current(dim, consoleShip, console.getBlockPos());
		if (DsEditGrant.matches(player.getUUID(), asked, consoleShip, dim, askedGen)
				|| (console.getBlockPos() != null && DsEditGrant.matches(player.getUUID(), console.getBlockPos(),
				consoleShip, dim, hostGen))) {
			return true;
		}
		if (NetworkGuards.requireNearBlock(player, asked, 24.0)) {
			return true;
		}
		BlockPos at = console.getBlockPos();
		if (at != null && NetworkGuards.requireNearBlock(player, at, 24.0)) {
			return true;
		}
		long playerShip = shipOf(player.serverLevel(), player.blockPosition());
		return playerShip > 0L && playerShip == consoleShip;
	}

	static String dimensionOf(Level level) {
		if (level == null || level.dimension() == null || level.dimension().location() == null) {
			return "";
		}
		return level.dimension().location().toString();
	}

    public static boolean hasV2(DsConsoleHost host) {
        if (host instanceof com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity b) return !b.brainText().isBlank();
        if (host instanceof com.yourname.radaraddon.block.entity.DsConsoleBlockEntity c) return !c.brainText().isBlank();
        return false;
    }
}
