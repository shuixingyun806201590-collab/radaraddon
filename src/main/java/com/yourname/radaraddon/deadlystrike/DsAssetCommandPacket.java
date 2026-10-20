package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.DsConsoleBlockEntity;
import com.yourname.radaraddon.deadlystrike.v2.DsAiAsset;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetOwners;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetRef;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetRepository;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetResult;
import com.yourname.radaraddon.deadlystrike.v2.DsBlueprintService;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainSpec;
import com.yourname.radaraddon.deadlystrike.v2.DsCompileResult;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.network.NetworkEvent;

import java.nio.file.Path;
import java.util.function.Supplier;

/** Client asks the server to edit the draft. The server answers with a result packet. */
public final class DsAssetCommandPacket {

	public final BlockPos pos;
	public final long shipId;
	public final String op;
	public final String name;
	public final String requestId;
	public final boolean nosePresent;

	public DsAssetCommandPacket(BlockPos pos, long shipId, String op, String name, String requestId, boolean nosePresent) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.shipId = shipId;
		this.op = op == null ? "" : op;
		this.name = name == null ? "" : name;
		this.requestId = requestId == null ? "" : requestId;
		this.nosePresent = nosePresent;
	}

	public static void encode(DsAssetCommandPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeLong(pkt.shipId);
		buf.writeUtf(pkt.op, 16);
		buf.writeUtf(pkt.name, 80);
		buf.writeUtf(pkt.requestId, 64);
		buf.writeBoolean(pkt.nosePresent);
	}

	public static DsAssetCommandPacket decode(FriendlyByteBuf buf) {
		return new DsAssetCommandPacket(buf.readBlockPos(), buf.readLong(), buf.readUtf(16), buf.readUtf(80), buf.readUtf(64), buf.readBoolean());
	}

	public static void handle(DsAssetCommandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || pkt == null) {
				return;
			}
			String code = "REJECTED";
			String note = "未授权";
			try {
				if (pkt.requestId.isBlank() || !VS2ReflectionHelper.isLiveMinecraftLevel(sender.serverLevel())) {
					note = "世界未就绪";
				} else {
					long actual = DsConsoleOps.shipOf(sender.serverLevel(), pkt.pos);
                    BlockEntity target = com.yourname.radaraddon.world.ExistingBlockEntities.get(sender.serverLevel(), pkt.pos);
                    boolean hostAllowed = target instanceof DsConsoleHost && DsWorkbenchAccess.allowed(sender, actual)
                            && DsBrainV2Attach.canApply(sender.serverLevel(), pkt.pos, actual);
					if (pkt.shipId <= 0L || actual != pkt.shipId || !hostAllowed) {
						note = "未授权";
					} else {
						BlockEntity be = target;
						DsBrainSpec spec = specOf(be, actual);
                        if ("OPEN".equals(pkt.op)) DsWorkbenchHost.drop(sender.getUUID(), actual);
                        // Explicit NEW is a fresh draft, never a guessed conversion of a V1 graph.
                        if ("NEW".equals(pkt.op) && be instanceof BvrAirBrainBlockEntity
                                && (brainText(be).isBlank() || DsAssetCodec.decode(brainText(be)) != null)) {
                            DsWorkbenchHost.drop(sender.getUUID(), actual);
                            spec = DsBrainSpec.bomber();
                        }
						DsBlueprintService shop = DsWorkbenchHost.open(sender.getUUID(), actual, spec);
						if (shop != null && shop.hostBaseline == null) {
                            shop.hostBaseline = brainText(be);
                            DsAiAsset original = DsAssetCodec.decode(shop.hostBaseline);
                            if (original != null) shop.dependencies = original.dependencies;
                            Path root = sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2");
                            DsAiAsset saved = new DsAssetRepository(root).load(safe(pkt.name) + "_" + actual);
                            if (saved != null) shop.baseline(saved.ref);
                        }
                        if ("MIGRATE".equals(pkt.op)) {
							if (!brainText(be).isBlank() && DsAssetCodec.decode(brainText(be)) == null) {
								note = "损坏的V2不会被迁移覆盖";
							} else if (DsAssetCodec.decode(brainText(be)) != null) {
								note = "当前已经是V2";
							} else {
								java.util.List<com.yourname.radaraddon.deadlystrike.v2.DsLegacyNode> nodes = DsLegacyScan.nodes(be);
								com.yourname.radaraddon.deadlystrike.v2.DsMigrationReport report = nodes.isEmpty()
										? com.yourname.radaraddon.deadlystrike.v2.DsLegacyMigration.convert(java.util.List.of(), DsLegacyScan.tokens(be))
										: com.yourname.radaraddon.deadlystrike.v2.DsLegacyMigration.convertNodes(nodes, DsLegacyScan.tokens(be));
								if ("MIGRATED".equals(report.code) && report.spec != null) {
									DsWorkbenchHost.drop(sender.getUUID(), actual);
									shop = DsWorkbenchHost.open(sender.getUUID(), actual, report.spec);
									if (shop != null) {
										shop.hostBaseline = brainText(be);
                                        shop.dirty = true;
										shop.note = "已生成V2草稿，旧图仍在";
										code = "OK";
										note = shop.note;
									}
								} else {
									note = report.diagnostics.isEmpty() ? "旧图保留，没有迁移" : report.diagnostics.get(0);
								}
							}
                        } else if ("SAVE_MOD".equals(pkt.op) || "USE_MOD".equals(pkt.op)) {
							String[] answered = module(sender, pkt, be, shop);
							code = answered[0];
							note = answered[1];
						} else if ("LOAD".equals(pkt.op) || "EXPORT".equals(pkt.op) || "LIST".equals(pkt.op)
								|| "SPAWN".equals(pkt.op) || "PAY".equals(pkt.op)) {
							String[] answered = library(sender, pkt, be, shop, actual);
							code = answered[0];
							note = answered[1];
						} else if (shop == null) {
							note = "没有V2方案；可以新建，或迁移已保存的旧图";
						} else if ("OPEN".equals(pkt.op)) {
                            code = "OK"; note = "已重新读取当前V2方案";
                        } else if ("NEW".equals(pkt.op)) {
                            code = "OK";
                            note = "已新建轰炸草稿，未修改当前单位";
						} else if ("ADD".equals(pkt.op)) {
							shop.addGun(be instanceof BvrAirBrainBlockEntity);
							code = "OK";
							note = shop.note;
						} else if ("UNDO".equals(pkt.op)) {
							code = shop.undoEdit() ? "OK" : "REJECTED";
							note = shop.note;
						} else if ("REDO".equals(pkt.op)) {
							code = shop.redoEdit() ? "OK" : "REJECTED";
							note = shop.note;
						} else if ("APPLY".equals(pkt.op)) {
							if (!java.util.Objects.equals(shop.hostBaseline, brainText(be))) {
                                DsAssetChannel.sendToClient(sender, new DsAssetResultPacket(pkt.shipId, "CONFLICT", "当前脑已变化，请重新读取当前", pkt.requestId));
                                return;
                            }
                            DsCompileResult compiled = shop.apply();
							if (compiled.ok()) {
								DsAiAsset asset = new DsAiAsset(DsAiAsset.SCHEMA,
										new DsAssetRef("radaraddon:live_" + actual, shop.liveGeneration),
										pkt.name, shop.live, shop.dependencies, "");
								DsV2Bindings.queue(actual, compiled.brain, asset);
								remember(be, DsAssetCodec.encode(asset));
                                shop.hostBaseline = DsAssetCodec.encode(asset);
								code = "QUEUED";
								note = "已排队，下一拍才换上";
							} else {
								note = shop.note;
							}
						} else if ("SAVE".equals(pkt.op)) {
							Path root = sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2");
							DsAssetRepository repo = new DsAssetRepository(root);
							DsAssetRef ref = new DsAssetRef(assetKey(repo, shop, pkt.name, actual), 1);
							if (!DsAssetOwners.mayWrite(root, ref.assetId, repo.load(ref.assetId) != null, sender.getUUID().toString(), sender.hasPermissions(2), actual)) {
								code = "REJECTED";
								note = "这份方案属于其他玩家，请换个名字另存";
							} else {
								DsAssetResult saved = shop.savePlan(repo, ref, pkt.name, sender.getUUID() + ":" + pkt.requestId);
								if (saved.ok()) DsAssetOwners.claim(root, ref.assetId, sender.getUUID());
								code = saved.code;
								note = saved.ok() ? shop.note : saved.code;
							}
						} else if ("FULL".equals(pkt.op)) {
							Path root = sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2");
							Object ship = VS2ReflectionHelper.getShipById(sender.serverLevel(), actual);
							byte[] hull = DsHullCapture.capture(sender.serverLevel(), ship);
							DsAssetRef ref = new DsAssetRef(assetKey(new DsAssetRepository(root), shop, pkt.name, actual), 1);
							if (!DsAssetOwners.mayWrite(root, ref.assetId, new DsAssetRepository(root).load(ref.assetId) != null, sender.getUUID().toString(), sender.hasPermissions(2), actual)) {
								code = "REJECTED";
								note = "这份蓝图属于其他玩家，请换个名字另存";
							} else {
								DsAssetResult saved = shop.saveFull(new DsAssetRepository(root), ref, pkt.name, hull, sender.getUUID() + ":" + pkt.requestId);
								if (saved.ok()) DsAssetOwners.claim(root, ref.assetId, sender.getUUID());
								code = saved.code;
								note = saved.ok() ? shop.note : (saved.code == null ? shop.note : saved.code);
								if ("PLAN_ONLY".equals(saved.code)) note = shop.note;
							}
						} else if ("PREVIEW".equals(pkt.op)) {
							java.util.List<String> lines = com.yourname.radaraddon.deadlystrike.v2.DsLogicPreview.run(
									shop.draft, com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot.cruise(sender.serverLevel().getGameTime()));
							code = "OK";
							note = lines.size() < 2 ? lines.get(0) : lines.get(1);
							if (note.length() > 80) note = note.substring(0, 80);
						}
					}
				}
			} catch (RuntimeException ex) {
				code = "REJECTED";
				note = "请求无效";
			} catch (Exception ex) {
				code = "IO";
				note = "保存失败，上一份仍可读";
			}
			if (note.length() > 80) {
				note = note.substring(0, 80);
			}
			if (code.length() > 16) {
				code = "REJECTED";
			}
			DsAssetChannel.sendToClient(sender, new DsAssetResultPacket(pkt.shipId, code, note, pkt.requestId));
		});
		ctx.get().setPacketHandled(true);
	}

	private static DsBrainSpec specOf(BlockEntity be, long shipId) {
		String text = "";
		if (be instanceof DsConsoleBlockEntity console) {
			text = console.brainText();
		} else if (be instanceof BvrAirBrainBlockEntity brain) {
			text = brain.brainText();
		}
		if (text != null && !text.isBlank()) {
			DsAiAsset asset = DsAssetCodec.decode(text);
            return asset == null ? null : asset.brain;
		}
		DsBrainRuntime runtime = DsV2Bindings.get(shipId);
		return runtime == null ? null : runtime.compiled.spec;
	}

    private static String brainText(BlockEntity be) {
        if (be instanceof DsConsoleBlockEntity c) return c.brainText();
        if (be instanceof BvrAirBrainBlockEntity b) return b.brainText();
        return "";
    }

	private static void remember(BlockEntity be, String text) {
		if (be instanceof DsConsoleBlockEntity console) {
			console.applyBrainV2(text);
		} else if (be instanceof BvrAirBrainBlockEntity brain) {
			brain.applyBrainV2(text);
		}
	}

	private static String[] module(ServerPlayer sender, DsAssetCommandPacket pkt, BlockEntity be, DsBlueprintService shop) {
		String raw = pkt.name == null ? "" : pkt.name.trim();
		int at = raw.lastIndexOf('@');
		String id = moduleId(at > 0 ? raw.substring(0, at) : raw);
		int revision = 0;
		if (at > 0) {
			try {
				revision = Integer.parseInt(raw.substring(at + 1).trim());
			} catch (NumberFormatException ex) {
				return new String[] {"REJECTED", "修订号不对"};
			}
		}
		if (id.isEmpty()) {
			return new String[] {"REJECTED", "名称只能用小写、数字和下划线"};
		}
		try {
			com.yourname.radaraddon.deadlystrike.v2.DsUserCatalog catalog = new com.yourname.radaraddon.deadlystrike.v2.DsUserCatalog(
					sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2").resolve("user-modules.properties"));
			if ("SAVE_MOD".equals(pkt.op)) {
				com.yourname.radaraddon.deadlystrike.v2.DsUserModule saved = catalog.save(id, DsLegacyScan.nodes(be));
				if (saved == null) {
					return new String[] {"REJECTED", "这张图还不能存成能力"};
				}
				return new String[] {"OK", "已保存能力 " + saved.id + "@" + saved.revision};
			}
			if (shop == null) {
				return new String[] {"REJECTED", "没有V2方案；可以新建，或迁移已保存的旧图"};
			}
			int rev = revision > 0 ? revision : catalog.latest(id);
			if (rev < 1 || !shop.installModule(catalog, id, rev)) {
				return new String[] {"REJECTED", shop == null ? "没有这个能力" : shop.note};
			}
			return new String[] {"OK", shop.note};
		} catch (Exception ex) {
			return new String[] {"REJECTED", "能力没有写上"};
		}
	}

	private static String moduleId(String name) {
		StringBuilder out = new StringBuilder();
		if (name != null) {
			for (int i = 0; i < name.length() && out.length() < 48; i++) {
				char c = Character.toLowerCase(name.charAt(i));
				if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
					out.append(c);
				}
			}
		}
		return out.toString();
	}

	private static String[] library(net.minecraft.server.level.ServerPlayer sender, DsAssetCommandPacket pkt, BlockEntity be,
			DsBlueprintService shop, long actual) throws Exception {
		String code = "REJECTED";
		String note = "库里没有这份方案";
		Path root = sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2");
		DsAssetRepository repo = new DsAssetRepository(root);
		if ("LIST".equals(pkt.op)) {
			int plans = 0;
			int fulls = 0;
			StringBuilder names = new StringBuilder();
			for (DsAiAsset item : repo.list()) {
				if (!DsAssetOwners.mayRead(root, item.ref.assetId, sender.getUUID().toString(), sender.hasPermissions(2))) continue;
				if ("FULL".equals(item.kind)) fulls++;
				else plans++;
				if (names.length() < 1800) {
					if (names.length() > 0) names.append('\n');
					names.append(item.ref.assetId);
				}
			}
			DsAssetChannel.sendToClient(sender, new DsAssetLibraryPacket(names.toString()));
			return new String[] {"OK", "方案" + plans + " 完整" + fulls};
		}
		if ("LOAD".equals(pkt.op)) {
			DsAiAsset asset = repo.load(pkt.name == null ? "" : pkt.name.trim());
			if (!brainText(be).isBlank() && DsAssetCodec.decode(brainText(be)) == null) {
				return new String[] {"REJECTED", "损坏的V2不会被库方案覆盖"};
			}
			if (asset == null || asset.brain == null || !DsAssetOwners.mayRead(root, asset.ref.assetId, sender.getUUID().toString(), sender.hasPermissions(2))) {
				return new String[] {code, note};
			}
			DsWorkbenchHost.drop(sender.getUUID(), actual);
			DsBlueprintService opened = DsWorkbenchHost.open(sender.getUUID(), actual, asset.brain);
			if (opened == null) {
				return new String[] {code, note};
			}
			opened.baseline(asset.ref);
			opened.hostBaseline = brainText(be);
			opened.dependencies = asset.dependencies;
			return new String[] {"OK", "已从库读取，当前单位未改"};
		}
		DsAiAsset asset = repo.load(pkt.name == null ? "" : pkt.name.trim());
		if (asset == null && shop != null) asset = repo.load(shop.storedId());
		// Same answer as a missing asset: do not confirm that another player's id exists.
		if (asset == null || !DsAssetOwners.mayRead(root, asset.ref.assetId, sender.getUUID().toString(), sender.hasPermissions(2))) {
			return new String[] {code, note};
		}
		byte[] hull = "FULL".equals(asset.kind) ? repo.loadHull(asset) : new byte[0];
		if ("EXPORT".equals(pkt.op)) {
			if ("FULL".equals(asset.kind) && (hull == null || hull.length == 0)) {
				return new String[] {"BLOCKED", "完整蓝图缺船体"};
			}
			sendExport(sender, root, asset, hull == null ? new byte[0] : hull, pkt.requestId);
			return new String[] {"SENT", "已发送，等待客户端保存确认"};
		}
		if (asset == null || !"FULL".equals(asset.kind)) {
			return new String[] {"PLAN_ONLY", "仅方案：生成还缺完整蓝图"};
		}
		Object ship = VS2ReflectionHelper.getShipById(sender.serverLevel(), actual);
		if (sender.isCreative()) {
			if (!com.yourname.radaraddon.deadlystrike.v2.DsSpawnDecision.mayDeploy(true, false)) {
				return new String[] {"BLOCKED", "未允许生成"};
			}
			boolean spawned = DsRtbExchange.spawnStored(sender, actual, pkt.pos, ship, hull, asset, pkt.requestId);
			return new String[] {spawned ? "OK" : "BLOCKED", spawned ? "已按返回的船号生成" : "生成没有绑定新船，当前单位还在"};
		}
		if (!"PAY".equals(pkt.op)) {
			DsQuoteOutcome quoted = DsSpawnQuote.quote(sender, asset, hull);
			return new String[] {quoted.code, quoted.note};
		}
		if (!com.yourname.radaraddon.deadlystrike.v2.DsSpawnDecision.mayDeploy(false, true)) {
			return new String[] {"BLOCKED", "未扣费，没有生成"};
		}
		DsQuoteOutcome paid = DsSpawnQuote.pay(sender, actual, pkt.pos, ship, asset, hull == null ? new byte[0] : hull, pkt.requestId);
		return new String[] {paid.code, paid.note};
	}

	private static String assetKey(DsAssetRepository repo, DsBlueprintService shop, String name, long ship) throws Exception {
		if (shop != null && !shop.storedId().isBlank()) {
			return shop.storedId();
		}
		return safe(name) + "_" + ship;
	}

	private static void sendExport(net.minecraft.server.level.ServerPlayer sender, Path root, DsAiAsset asset, byte[] hull, String request) throws Exception {
		byte[] zip = com.yourname.radaraddon.deadlystrike.v2.DsAiPackage.write(asset, hull);
		String file = fileName(asset.ref.assetId);
		String hash = DsBlueprintService.sha(zip);
		int size = com.yourname.radaraddon.deadlystrike.v2.DsAssetLimits.MAX_CHUNK;
		int count = Math.max(1, (zip.length + size - 1) / size);
		for (int i = 0; i < count; i++) {
			int from = i * size;
			int to = Math.min(zip.length, from + size);
			byte[] part = java.util.Arrays.copyOfRange(zip, from, to);
			DsAssetChannel.sendToClient(sender, new DsAssetDownloadPacket(request, file, zip.length, hash, i, count, part));
		}
	}

	private static String fileName(String assetId) {
		String raw = assetId == null ? "" : assetId.toLowerCase().replace("radaraddon:", "");
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < raw.length() && out.length() < 40; i++) {
			char c = raw.charAt(i);
			if (Character.isLetterOrDigit(c)) out.append(c);
			else if (c == '_' || c == '-') out.append('_');
		}
		if (out.length() == 0) out.append("plan");
		return out.substring(0, Math.min(16, out.length())) + "_" + DsAssetCodec.hash(assetId).substring(0, 32) + ".dsai2";
	}

	private static String safe(String name) {
		String raw = name == null || name.isBlank() ? "plan" : name.trim().toLowerCase();
		StringBuilder out = new StringBuilder("radaraddon:");
		for (int i = 0; i < raw.length() && out.length() < 48; i++) {
			char c = raw.charAt(i);
			out.append(Character.isLetterOrDigit(c) ? c : '_');
		}
		return out.toString();
	}
}
