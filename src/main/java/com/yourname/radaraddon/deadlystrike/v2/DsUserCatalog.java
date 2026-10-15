package com.yourname.radaraddon.deadlystrike.v2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Versioned user graphs. An install pins one revision and does not expand it into the host airframe. */
public final class DsUserCatalog {
	private final Path file;
	private final Map<String, List<DsUserModule>> modules = new LinkedHashMap<>();

	public DsUserCatalog(Path file) {
		this.file = file;
		load();
	}

	public int latest(String id) {
		List<DsUserModule> rows = modules.get(id);
		return rows == null || rows.isEmpty() ? 0 : rows.get(rows.size() - 1).revision;
	}

	public DsUserModule find(String id, int revision) {
		List<DsUserModule> rows = modules.get(id);
		if (rows == null) {
			return null;
		}
		for (DsUserModule row : rows) {
			if (row.revision == revision) {
				return row;
			}
		}
		return null;
	}

	/** A compiled B1 program becomes revision 1 of a new id. An id that already exists is left alone. */
	public DsUserModule saveBlocks(String id, String text) throws IOException {
		if (id == null || id.isBlank() || id.length() > 48 || latest(id) != 0) return null;
		if (com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockEditor.packet(text) == null) return null;
		var program = com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockCodec.decode(text);
		if (program == null || !com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockCompiler.compile(program).ok()) return null;
		List<DsUserModule> rows = modules.computeIfAbsent(id, key -> new ArrayList<>());
		DsUserModule saved = new DsUserModule(id, 1, text);
		rows.add(saved);
		store();
		return saved;
	}

	public DsUserModule save(String id, List<DsLegacyNode> nodes) throws IOException {
		if (id == null || id.isBlank() || id.length() > 48 || nodes == null || nodes.isEmpty()) {
			return null;
		}
		if (DsLegacyMigration.convertNodes(nodes, List.of()).spec == null) {
			return null;
		}
		String graph = DsLegacyGraph.encode(nodes);
		List<DsUserModule> rows = modules.computeIfAbsent(id, key -> new ArrayList<>());
		int revision = rows.isEmpty() ? 1 : rows.get(rows.size() - 1).revision + 1;
		DsUserModule saved = new DsUserModule(id, revision, graph);
		rows.add(saved);
		store();
		return saved;
	}

	public DsBrainSpec install(DsBrainSpec host, String id, int revision, String instanceId) {
		DsUserModule module = find(id, revision);
		if (host == null || host.airframe == null || module == null || instanceId == null || instanceId.isBlank()) {
			return null;
		}
		if (host.instance(instanceId) != null) {
			return host;
		}
		List<DsModuleInstance> items = new ArrayList<>(host.instances);
		List<String> order = new ArrayList<>(host.arbitrationOrder);
		Map<String, String> params = new LinkedHashMap<>();
		if (module.graph.startsWith("B1")) params.put("b1", module.graph);
		else params.put("graph", module.graph);
		params.put("ref", id + "@" + revision);
		params.put("frame", "WING");
		items.add(new DsModuleInstance(instanceId, "radaraddon:user_graph", 1, true, "TASK", null, 30, params, ""));
		order.add(instanceId);
		return new DsBrainSpec(host.airframe, host.mainInstanceId, items, order);
	}

	private void load() {
		if (file == null || !Files.exists(file)) {
			return;
		}
		try {
			Properties properties = new Properties();
			try (var in = Files.newInputStream(file)) {
				properties.load(in);
			}
			for (String key : properties.stringPropertyNames()) {
				if (!key.startsWith("graph.")) {
					continue;
				}
				String[] parts = key.substring("graph.".length()).split("@", 2);
				if (parts.length != 2) {
					continue;
				}
				String graph = new String(Base64.getDecoder().decode(properties.getProperty(key)), StandardCharsets.UTF_8);
				modules.computeIfAbsent(parts[0], ignored -> new ArrayList<>())
						.add(new DsUserModule(parts[0], Integer.parseInt(parts[1]), graph));
			}
		} catch (Exception ex) {
			modules.clear();
		}
	}

	private void store() throws IOException {
		Properties properties = new Properties();
		for (List<DsUserModule> rows : modules.values()) {
			for (DsUserModule row : rows) {
				properties.setProperty("graph." + row.id + "@" + row.revision,
						Base64.getEncoder().encodeToString(row.graph.getBytes(StandardCharsets.UTF_8)));
			}
		}
		Path dir = file.getParent();
		if (dir != null) {
			Files.createDirectories(dir);
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (var out = Files.newOutputStream(tmp)) {
			properties.store(out, "user modules");
		}
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}
}
