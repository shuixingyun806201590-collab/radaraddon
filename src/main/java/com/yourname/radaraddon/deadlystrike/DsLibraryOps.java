package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.network.BlueprintTransferPacket;
import com.yourname.radaraddon.shipyard.BlueprintImportOps;
import com.yourname.radaraddon.shipyard.BlueprintImportScan;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 程序库读写、运用、蓝图导出、TAOV 登记。不改船坞出入库主体。
 */
public final class DsLibraryOps {

	private DsLibraryOps() {
	}

	public static String sanitize(String raw) {
		if (raw == null) {
			raw = "";
		}
		String s = raw.replaceAll("[^\\w\\u4e00-\\u9fff\\-]+", "_");
		if (s.length() > 40) {
			s = s.substring(0, 40);
		}
		if (s.isBlank()) {
			s = "program";
		}
		return s;
	}

	public static DsGraphProgram worldDefault(net.minecraft.world.level.Level level, boolean air, boolean bomber) {
		if (!(level instanceof ServerLevel sl) || sl.getServer() == null) {
			return air ? DsGraphProgram.airProgram(bomber) : DsGraphProgram.starter();
		}
		DsGraphProgram stored = DsLibrarySavedData.get(sl.getServer()).worldDefault(air, bomber);
		if (stored != null && !stored.isEmpty()) {
			return stored;
		}
		return air ? DsGraphProgram.airProgram(bomber) : DsGraphProgram.starter();
	}

	public static void sendList(ServerPlayer player, BlockPos pos, String status) {
		sendList(player, pos, status, "", null);
	}

	public static void sendList(ServerPlayer player, BlockPos pos, String status, String sidecarName, CompoundTag sidecar) {
		DsConsoleHost console = DsConsoleOps.hostOf(player, pos);
		if (console == null) {
			return;
		}
		long ship = DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos());
		List<DsLibraryEntry> rows = new ArrayList<>();
		Set<Long> seenShip = new HashSet<>();
		if (ship > 0L) {
			rows.add(liveRow(console, ship, true));
			seenShip.add(ship);
		}
		for (long id : DsPolicyStore.liveHostIds()) {
			if (!seenShip.add(id)) {
				continue;
			}
			DsLibraryEntry live = new DsLibraryEntry();
			String slug = DsPolicyStore.hostSlug(id);
			live.name = slug == null || slug.isBlank() ? ("船 #" + id) : slug;
			live.shipId = id;
			live.source = DsLibraryEntry.SRC_LIVE;
			live.air = DsPolicyStore.hostAir(id);
			live.bomber = DsPolicyStore.hostBomber(id);
			live.time = DsPolicyStore.hostSeen(id);
			live.note = "在场";
			rows.add(live);
		}
		DsTaovPoolInsert.collectCustom(rows);
		if (player.server != null) {
			for (DsLibraryEntry e : DsLibrarySavedData.get(player.server).list()) {
				if (rows.size() >= DsLibraryListPacket.MAX) {
					break;
				}
				DsLibraryEntry copy = e.copyMeta();
				copy.source = DsLibraryEntry.SRC_SAVED;
				rows.add(copy);
			}
		}
		if (rows.size() > DsLibraryListPacket.MAX) {
			rows = new ArrayList<>(rows.subList(0, DsLibraryListPacket.MAX));
		}
		DsPolicyChannel.sendToClient(player, new DsLibraryListPacket(
				console.getBlockPos(), ship, console.airConsole(), "", status == null ? "" : status,
				sidecarName, sidecar, rows));
	}

	private static DsLibraryEntry liveRow(DsConsoleHost console, long ship, boolean current) {
		DsLibraryEntry e = new DsLibraryEntry();
		String slug = "";
		if (console.getLevel() != null) {
			Object vs = VS2ReflectionHelper.getLoadedShipManagingPos(console.getLevel(), console.getBlockPos());
			if (vs == null) {
				vs = VS2ReflectionHelper.getShipManagingPos(console.getLevel(), console.getBlockPos());
			}
			if (vs != null) {
				slug = VS2ReflectionHelper.getShipSlug(vs);
			}
		}
		e.name = slug == null || slug.isBlank() ? ("船 #" + ship) : slug;
		e.shipId = ship;
		e.source = DsLibraryEntry.SRC_LIVE;
		e.air = console.airConsole();
		e.bomber = DsGraphProgram.looksLikeBomber(shown(console));
		e.time = System.currentTimeMillis();
		e.note = current ? "当前" : "在场";
		return e;
	}

	public static void handle(ServerPlayer player, DsLibraryActionPacket pkt) {
		if (player == null || pkt == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.serverLevel())) {
			return;
		}
		DsConsoleHost console = DsConsoleOps.hostOf(player, pkt.pos);
		if (console == null) {
			return;
		}
		switch (pkt.action) {
			case DsLibraryActionPacket.LIST -> sendList(player, pkt.pos, "");
			case DsLibraryActionPacket.OPEN_EDIT -> openEdit(player, console, pkt);
			case DsLibraryActionPacket.NEW -> createNew(player, console, pkt);
			case DsLibraryActionPacket.SAVE, DsLibraryActionPacket.SAVE_AS -> save(player, console, pkt);
			case DsLibraryActionPacket.SAVE_STAY -> saveStay(player, console, pkt);
			case DsLibraryActionPacket.RENAME -> rename(player, pkt);
			case DsLibraryActionPacket.DELETE -> delete(player, pkt);
			case DsLibraryActionPacket.APPLY, DsLibraryActionPacket.REPLACE -> apply(player, console, pkt, false);
			case DsLibraryActionPacket.SET_DEFAULT -> setDefault(player, console, pkt);
			case DsLibraryActionPacket.EXPORT_SHIP -> exportShip(player, console, pkt);
			case DsLibraryActionPacket.REGISTER_TAOV -> registerTaov(player, console, pkt);
			case DsLibraryActionPacket.HOT_REFRESH -> hotRefresh(player, console);
			case DsLibraryActionPacket.SPAWN -> spawn(player, pkt);
			default -> sendList(player, pkt.pos, "未知操作");
		}
	}

	private static void openEdit(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		if (pkt.program != null && !pkt.program.isEmpty()) {
			DsConsoleOps.openEditorGraph(player, console, pkt.program);
			return;
		}
		if (pkt.shipId > 0L) {
			long here = DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos());
			if (here == pkt.shipId) {
				DsConsoleOps.openEditor(player, pkt.pos);
				return;
			}
			if (DsConsoleOps.openEditorRemote(player, console, pkt.shipId)) {
				return;
			}
			sendList(player, pkt.pos, "那艘船未加载，靠近后再打开");
			return;
		}
		DsLibraryEntry named = pkt.name == null || pkt.name.isBlank()
				? null
				: DsLibrarySavedData.get(player.server).getNamed(sanitize(pkt.name));
		if (named != null && named.program != null && !named.program.isEmpty()) {
			DsConsoleOps.openEditorGraph(player, console, named.program);
			return;
		}
		DsGraphProgram fallback = console.airConsole()
				? DsGraphProgram.airProgram(pkt.bomber)
				: DsGraphProgram.starter();
		DsConsoleOps.openEditorGraph(player, console, fallback);
	}

	private static void createNew(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		String name = uniqueName(player, sanitize(pkt.name));
		boolean bomber = pkt.bomber || (console.airConsole() && (DsGraphProgram.looksLikeBomber(console.defaultProgram())
				|| DsGraphProgram.looksLikePgm(console.defaultProgram())));
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = name;
		e.air = console.airConsole();
		e.bomber = bomber;
		e.time = System.currentTimeMillis();
		e.program = console.airConsole() ? DsGraphProgram.airProgram(bomber) : DsGraphProgram.starter();
		e.policy = DsEngagePolicy.fromDifficulty(2);
		if (!DsLibrarySavedData.get(player.server).put(e)) {
			sendList(player, pkt.pos, "库已满，没有新建「" + name + "」");
			return;
		}
		sendList(player, pkt.pos, "已新建「" + name + "」");
		DsConsoleOps.openEditor(player, pkt.pos);
	}

	private static void save(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		String name = sanitize(pkt.action == DsLibraryActionPacket.SAVE_AS && !pkt.name2.isBlank() ? pkt.name2 : pkt.name);
		DsGraphProgram graph = pkt.program != null && !pkt.program.isEmpty()
				? pkt.program
				: shown(console);
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, pkt.policy != null ? pkt.policy : console.policy());
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = name;
		e.air = console.airConsole();
		e.bomber = pkt.bomber || DsGraphProgram.looksLikeBomber(graph) || DsGraphProgram.looksLikePgm(graph);
		e.time = System.currentTimeMillis();
		e.program = graph;
		e.policy = policy;
		if (!DsLibrarySavedData.get(player.server).put(e)) {
			sendList(player, pkt.pos, "库已满，没有保存「" + name + "」");
			return;
		}
		sendList(player, pkt.pos, "已保存「" + name + "」", name, e.save());
	}

	private static void saveStay(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		String name = sanitize(pkt.name);
		DsGraphProgram graph = pkt.program != null && !pkt.program.isEmpty()
				? pkt.program
				: shown(console);
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, pkt.policy != null ? pkt.policy : console.policy());
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = name;
		e.air = console.airConsole();
		e.bomber = pkt.bomber || DsGraphProgram.looksLikeBomber(graph) || DsGraphProgram.looksLikePgm(graph);
		e.time = System.currentTimeMillis();
		e.program = graph;
		e.policy = policy;
		if (!DsLibrarySavedData.get(player.server).put(e)) {
			player.displayClientMessage(Component.literal("库已满，没有保存「" + name + "」"), true);
			return;
		}
		player.displayClientMessage(Component.literal("已保存「" + name + "」"), true);
	}

	private static void rename(ServerPlayer player, DsLibraryActionPacket pkt) {
		String from = sanitize(pkt.name);
		String to = sanitize(pkt.name2);
		DsLibrarySavedData data = DsLibrarySavedData.get(player.server);
		DsLibraryEntry e = data.getNamed(from);
		if (e == null) {
			sendList(player, pkt.pos, "没有「" + from + "」");
			return;
		}
		if (!from.equals(to) && data.getNamed(to) != null) {
			sendList(player, pkt.pos, "名称已占用");
			return;
		}
		if (!data.rename(from, to)) {
			sendList(player, pkt.pos, "没有「" + from + "」");
			return;
		}
		sendList(player, pkt.pos, "已重命名为「" + to + "」");
	}

	private static void delete(ServerPlayer player, DsLibraryActionPacket pkt) {
		String name = sanitize(pkt.name);
		DsLibrarySavedData.get(player.server).remove(name);
		sendList(player, pkt.pos, "已删除「" + name + "」");
	}

	private static void apply(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt, boolean asDefault) {
		DsLibraryEntry e = resolve(player, console, pkt);
		if (e == null || e.program == null || e.program.isEmpty()) {
			sendList(player, pkt.pos, "没有可运用的程序");
			return;
		}
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(e.program, e.policy);
		DsGraphProgram graph = e.program == null ? null : e.program.readyToInstall();
		boolean custom = !asDefault && graph != null && !graph.isEmpty();
		console.applyLocal(policy, custom, graph);
		DsHostGeneration.bump(DsConsoleOps.dimensionOf(console.getLevel()),
				DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos()), console.getBlockPos());
		DsConsoleOps.stampAirHosts(console, policy, custom, graph);
		long ship = DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos());
		if (ship > 0L && console.getLevel() instanceof ServerLevel sl) {
			if (custom) {
				DsPolicyStore.markWritten(ship);
			} else {
				DsPolicyStore.clearWritten(ship);
			}
			DsTaovTuneApply.apply(sl, ship, graph);
		}
		sendList(player, pkt.pos, (asDefault ? "已设为默认并运用「" : "已运用「") + e.name + "」");
	}

	private static void setDefault(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		DsLibraryEntry e = resolve(player, console, pkt);
		if (e == null) {
			sendList(player, pkt.pos, "没有可设为默认的程序");
			return;
		}
		DsLibrarySavedData data = DsLibrarySavedData.get(player.server);
		if (!console.airConsole()) {
			data.index.surfaceDefault = e.name;
		} else if (e.bomber) {
			data.index.bomberDefault = e.name;
		} else {
			data.index.airDefault = e.name;
		}
		data.setDirty();
		apply(player, console, pkt, true);
	}

	private static void exportShip(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		long ship = DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos());
		if (ship <= 0L) {
			sendList(player, pkt.pos, "指挥台不在船上");
			return;
		}
		VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, ship);
		if (loc == null) {
			sendList(player, pkt.pos, "船未加载");
			return;
		}
		String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
		if (slug == null || slug.isBlank()) {
			slug = sanitize(pkt.name.isBlank() ? "ai_ship" : pkt.name);
		}
		AircraftBlueprint bp = FullShipIO.snapshotKeepItems(loc.level, loc.ship, slug);
		if (bp == null || bp.blocks.isEmpty()) {
			sendList(player, pkt.pos, "导出捕获失败");
			return;
		}
		AircraftBlueprint clean = BlueprintImportScan.sanitize(bp);
		if (clean == null) {
			sendList(player, pkt.pos, "导出剥离失败");
			return;
		}
		byte[] bytes;
		try {
			bytes = BlueprintImportOps.compress(clean.save());
		} catch (Exception e) {
			sendList(player, pkt.pos, "导出压缩失败");
			return;
		}
		if (bytes.length > BlueprintImportOps.MAX_COMPRESSED) {
			sendList(player, pkt.pos, "蓝图过大");
			return;
		}
		BlueprintTransferPacket.sendDownload(player, clean.name, bytes);
		DsGraphProgram graph = shown(console);
		DsLibraryEntry side = new DsLibraryEntry();
		side.name = clean.name;
		side.air = console.airConsole();
		side.bomber = DsGraphProgram.looksLikeBomber(graph);
		side.time = System.currentTimeMillis();
		side.program = graph;
		side.policy = DsEngagePolicy.fromProgram(graph, console.policy());
		side.note = "blueprint";
		sendList(player, pkt.pos, "已导出蓝图「" + clean.name + "」", clean.name, side.save());
	}

	private static void registerTaov(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		String name = sanitize(pkt.name);
		String reason = DsTaovPoolInsert.register(player.serverLevel(), name, console.airConsole());
		if (reason != null) {
			sendList(player, pkt.pos, reason);
			return;
		}
		sendList(player, pkt.pos, "已登记 TAOV：/cai spawn radaraddon " + name);
	}

	private static void hotRefresh(ServerPlayer player, DsConsoleHost console) {
		DsGraphProgram graph = shown(console);
		if (graph != null) {
			graph = graph.readyToInstall();
		}
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, console.policy());
		boolean custom = console.customProgram() || (graph != null && !graph.isEmpty());
		console.applyLocal(policy, custom, graph);
		DsHostGeneration.bump(DsConsoleOps.dimensionOf(console.getLevel()),
				DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos()), console.getBlockPos());
		DsConsoleOps.stampAirHosts(console, policy, custom, graph);
		long ship = DsConsoleOps.shipOf(console.getLevel(), console.getBlockPos());
		if (ship > 0L && console.getLevel() instanceof ServerLevel sl) {
			if (custom) {
				DsPolicyStore.markWritten(ship);
			}
			DsTaovTuneApply.apply(sl, ship, graph);
		}
		sendList(player, pktPos(console), "已热刷新飞控/空战/武器");
		player.displayClientMessage(Component.literal("§a已热刷新当前编制的积木参数"), false);
	}

	private static void spawn(ServerPlayer player, DsLibraryActionPacket pkt) {
		String name = sanitize(pkt.name);
		String ns = pkt.name2 == null || pkt.name2.isBlank() ? "radaraddon" : sanitize(pkt.name2);
		try {
			player.server.getCommands().performPrefixedCommand(
					player.createCommandSourceStack(),
					"cai spawn " + ns + " " + name);
			sendList(player, pkt.pos, "已尝试 /cai spawn " + ns + " " + name);
		} catch (Throwable t) {
			sendList(player, pkt.pos, "生成失败，请手动 /cai spawn " + ns + " " + name);
		}
	}

	private static DsLibraryEntry resolve(ServerPlayer player, DsConsoleHost console, DsLibraryActionPacket pkt) {
		if (pkt.program != null && !pkt.program.isEmpty()) {
			DsLibraryEntry e = new DsLibraryEntry();
			e.name = sanitize(pkt.name);
			e.program = pkt.program;
			e.policy = pkt.policy == null ? console.policy() : pkt.policy;
			e.bomber = pkt.bomber || DsGraphProgram.looksLikeBomber(pkt.program);
			e.air = console.airConsole();
			e.time = System.currentTimeMillis();
			return e;
		}
		return DsLibrarySavedData.get(player.server).getNamed(sanitize(pkt.name));
	}

	private static DsGraphProgram shown(DsConsoleHost console) {
		if (console.customProgram() && console.program() != null && !console.program().isEmpty()) {
			return console.program();
		}
		return console.defaultProgram();
	}

	private static String uniqueName(ServerPlayer player, String base) {
		DsLibrarySavedData data = DsLibrarySavedData.get(player.server);
		if (data.getNamed(base) == null) {
			return base;
		}
		for (int i = 2; i < 80; i++) {
			String n = base + "_" + i;
			if (data.getNamed(n) == null) {
				return n;
			}
		}
		return base + "_" + Long.toString(System.currentTimeMillis() % 10000L);
	}

	private static BlockPos pktPos(DsConsoleHost console) {
		return console.getBlockPos();
	}
}
