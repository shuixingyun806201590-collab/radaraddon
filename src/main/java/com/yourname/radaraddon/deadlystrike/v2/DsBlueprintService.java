package com.yourname.radaraddon.deadlystrike.v2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/**
 * 工坊里的草稿和正在飞的方案是两份。
 * 保存草稿不改飞行中的大脑；没有船体时只能存「仅方案」。
 */
public final class DsBlueprintService {

	public DsBrainSpec live;
	public DsBrainSpec draft;
	public int liveGeneration = 1;
	public boolean dirty;
	public String note = "";
    public String hostBaseline;
    public List<DsAssetRef> dependencies = List.of();
	private final java.util.ArrayDeque<DsBrainSpec> undo = new java.util.ArrayDeque<>();
	private final java.util.ArrayDeque<DsBrainSpec> redo = new java.util.ArrayDeque<>();
	private final java.util.Map<String, Integer> baselines = new java.util.HashMap<>();
	public void baseline(DsAssetRef ref) { baselines.putIfAbsent(ref.assetId, ref.revision); }

	public String storedId() {
		return baselines.isEmpty() ? "" : baselines.keySet().iterator().next();
	}

	public DsBlueprintService(DsBrainSpec start) {
		this.live = start;
		this.draft = start;
	}

	public DsInstallPlan addGun(boolean nosePresent) {
		DsBrainSpec before = draft;
		DsWorkbenchModel model = new DsWorkbenchModel(draft);
		DsInstallPlan plan = model.addGun(nosePresent);
		if (plan.spec != null && plan.spec != draft) {
			undo.addLast(before);
			redo.clear();
			draft = plan.spec;
			dirty = true;
		}
		note = plan.created ? "新增机炮自卫；轰炸任务保留；原机体性能不变" : "已经装过机炮";
		return plan;
	}

	public boolean installModule(DsUserCatalog catalog, String id, int revision) {
		String instance = "u_" + Integer.toUnsignedString((id + "@" + revision).hashCode());
		DsBrainSpec next = catalog == null ? null : catalog.install(draft, id, revision, instance);
		if (next == null) {
			note = "没有这个能力";
			return false;
		}
		if (next == draft) {
			note = "已经装过 " + id + "@" + revision;
			return false;
		}
		undo.addLast(draft);
		redo.clear();
		draft = next;
		dirty = true;
		note = "已装上 " + id + "@" + revision + "，机体没变";
		return true;
	}

	public boolean undoEdit() {
		if (undo.isEmpty()) {
			note = "没有可撤销的修改";
			return false;
		}
		redo.addLast(draft);
		draft = undo.removeLast();
		dirty = true;
		note = "已撤销";
		return true;
	}

	public boolean redoEdit() {
		if (redo.isEmpty()) {
			note = "没有可重做的修改";
			return false;
		}
		undo.addLast(draft);
		draft = redo.removeLast();
		dirty = true;
		note = "已重做";
		return true;
	}

	public DsAssetResult savePlan(DsAssetRepository repo, DsAssetRef ref, String name, String requestId) throws IOException {
		DsAssetResult result = write(repo, ref, name, requestId, "PLAN", "", null);
		if (result.ok()) {
			note = "已保存方案；当前单位未改";
		}
		return result;
	}

	public DsAssetResult saveFull(DsAssetRepository repo, DsAssetRef ref, String name, byte[] hull, String requestId) throws IOException {
		if (hull == null || hull.length == 0) {
			note = "仅方案：完整蓝图还缺船体";
			return new DsAssetResult("PLAN_ONLY", null, requestId);
		}
		String hash = sha(hull);
		DsAssetResult result = write(repo, ref, name, requestId, "FULL", hash, hull);
		if (!result.ok() || result.asset == null) {
			return result;
		}
		note = "已保存完整蓝图";
		dirty = false;
		return result;
	}

	private DsAssetResult write(DsAssetRepository repo, DsAssetRef ref, String name, String requestId, String kind, String hullHash, byte[] hull)
            throws IOException {
        // Request identity is independent of the newly allocated revision.
        DsAiAsset payload = new DsAiAsset(DsAiAsset.SCHEMA, new DsAssetRef(ref.assetId, 1), name, draft, dependencies, "", kind, hullHash);
        String hash = DsAssetCodec.hash(DsAssetCodec.encode(payload));
        DsAssetResult replay = repo.replay(requestId, hash);
        if (replay != null) return replay;
        int expected = baselines.getOrDefault(ref.assetId, 0);
        DsAiAsset asset = new DsAiAsset(DsAiAsset.SCHEMA, new DsAssetRef(ref.assetId, expected + 1), name, draft, dependencies, "", kind, hullHash);
        DsAssetResult result = repo.commit(asset, expected, requestId, hash, hull);
        if (result.ok()) baselines.put(ref.assetId, result.asset.ref.revision);
        return result;
    }

	public DsCompileResult apply() {
		DsCompileResult compiled = DsModuleCompiler.compile(draft);
		if (!compiled.ok()) {
			note = compiled.diagnostics.isEmpty() ? "方案无效" : compiled.diagnostics.get(0).detail;
			return compiled;
		}
		live = draft;
		liveGeneration++;
		note = "已应用到当前单位，没有生成新船";
		return compiled;
	}

	public boolean acceptReceipt(int generation) {
		return generation == liveGeneration;
	}

	public static void exportPackage(Path dir, DsAiAsset asset, byte[] hull) throws IOException {
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("manifest.txt"), DsAssetCodec.encode(asset), StandardCharsets.UTF_8);
		if (hull != null && hull.length > 0) {
			Files.write(dir.resolve("hull.bin"), hull);
		}
	}

	public static DsAiAsset importPackage(Path dir, DsAssetRepository empty, String requestId) throws IOException {
		String text = Files.readString(dir.resolve("manifest.txt"), StandardCharsets.UTF_8);
		DsAiAsset asset = DsAssetCodec.decode(text);
		if (asset == null) {
			return null;
		}
		Path hull = dir.resolve("hull.bin");
		if ("FULL".equals(asset.kind)) {
			if (!Files.isRegularFile(hull) || !asset.hullHash.equals(sha(Files.readAllBytes(hull)))) {
				return null;
			}
		}
        DsAssetResult saved = empty.commit(asset, 0, requestId, DsAssetCodec.hash(DsAssetCodec.encode(asset)),
                "FULL".equals(asset.kind) ? Files.readAllBytes(hull) : null);
        if (!saved.ok() || saved.asset == null) return null;
		return saved.asset;
	}

	public static String sha(byte[] bytes) {
		try {
			byte[] dig = MessageDigest.getInstance("SHA-256").digest(bytes);
			return HexFormat.of().formatHex(dig);
		} catch (Exception ex) {
			return "";
		}
	}
}
