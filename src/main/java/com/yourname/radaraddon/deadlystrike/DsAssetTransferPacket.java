package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsAiPackage;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetLimits;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetRepository;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetResult;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetTransfer;
import com.yourname.radaraddon.deadlystrike.v2.DsForkLedger;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.network.NetworkEvent;

import java.nio.file.Path;
import java.util.function.Supplier;

/** One piece of a blueprint upload. The length is checked before the array is kept. */
public final class DsAssetTransferPacket {
	public final String transferId;
	public final String phase;
	public final int index;
	public final int totalBytes;
	public final int chunkCount;
	public final String hash;
	public final byte[] payload;

	public DsAssetTransferPacket(String transferId, String phase, int index, int totalBytes, int chunkCount, String hash, byte[] payload) {
		this.transferId = transferId == null ? "" : transferId;
		this.phase = phase == null ? "" : phase;
		this.index = index;
		this.totalBytes = totalBytes;
		this.chunkCount = chunkCount;
		this.hash = hash == null ? "" : hash;
		this.payload = payload == null ? new byte[0] : payload;
	}

	public static void encode(DsAssetTransferPacket pkt, FriendlyByteBuf buf) {
		buf.writeUtf(pkt.transferId, 64);
		buf.writeUtf(pkt.phase, 8);
		buf.writeVarInt(pkt.index);
		buf.writeVarInt(pkt.totalBytes);
		buf.writeVarInt(pkt.chunkCount);
		buf.writeUtf(pkt.hash, 64);
		buf.writeByteArray(pkt.payload);
	}

	public static DsAssetTransferPacket decode(FriendlyByteBuf buf) {
		String transferId = buf.readUtf(64);
		String phase = buf.readUtf(8);
		int index = buf.readVarInt();
		int totalBytes = buf.readVarInt();
		int chunkCount = buf.readVarInt();
		String hash = buf.readUtf(64);
		byte[] payload = buf.readByteArray(DsAssetLimits.MAX_CHUNK);
		return new DsAssetTransferPacket(transferId, phase, index, totalBytes, chunkCount, hash, payload);
	}

	public static void handle(DsAssetTransferPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || pkt == null) {
				return;
			}
			String code = "REJECTED";
			String blockNote = "";
			try {
				DsAssetTransfer transfer = DsAssetTransfers.live();
				String actor = sender.getUUID().toString();
				long now = sender.getServer().getTickCount();
                transfer.expire(now);
				if ("BEGIN".equals(pkt.phase)) {
					code = transfer.begin(actor, pkt.transferId, pkt.totalBytes, pkt.chunkCount, pkt.hash, now);
				} else if ("CHUNK".equals(pkt.phase)) {
					code = transfer.chunk(actor, pkt.transferId, pkt.index, pkt.payload);
				} else if ("END".equals(pkt.phase)) {
                    Path root = sender.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-ai-v2");
                    DsAssetRepository repo = new DsAssetRepository(root);
                    String request = actor + ":" + pkt.transferId;
                    boolean blocks = pkt.transferId.startsWith("blk");
                    DsAssetResult replay = blocks ? null : DsAiPackage.replayImport(repo, actor, "world", request, pkt.hash);
                    if (replay != null) {
                        transfer.cancel(actor, pkt.transferId);
                        code = replay.code;
                    } else {
                        code = transfer.end(actor, pkt.transferId, pkt.hash);
                        if ("OK".equals(code)) {
                            byte[] body = transfer.take(actor, pkt.transferId);
                            if (blocks) {
                                String[] accepted = acceptBlocks(root, body);
                                code = accepted[0];
                                blockNote = accepted[1];
                            } else {
                                DsAssetResult saved = DsAiPackage.read(repo, null, actor, "world", body, request, false,
                                        hull -> com.yourname.radaraddon.shipyard.BlueprintImportScan.inspect(DsRtbExchange.decodeHull(hull)).passed);
                                code = saved.code;
                                if (saved.ok() && saved.asset != null) com.yourname.radaraddon.deadlystrike.v2.DsAssetOwners.claim(root, saved.asset.ref.assetId, sender.getUUID());
                            }
                        }
                    }
				}
			} catch (RuntimeException ex) {
				code = "REJECTED";
			} catch (Exception ex) {
				code = "IO";
			}
			String phaseNote = (pkt.phase == null ? "" : pkt.phase) + " " + code;
			if (pkt.transferId != null && pkt.transferId.startsWith("blk") && "END".equals(pkt.phase)) {
				phaseNote = blockNote == null || blockNote.isBlank() ? code : blockNote;
			}
			if (phaseNote.length() > 80) phaseNote = phaseNote.substring(0, 80);
			DsAssetChannel.sendToClient(sender, new DsAssetResultPacket(0L, code, phaseNote, pkt.transferId));
		});
		ctx.get().setPacketHandled(true);
	}

	/** Recompile B1 from a finished upload. Success stores revision 1 of a new user module. */
	private static String[] acceptBlocks(Path root, byte[] body) {
		if (body == null) return new String[] {"REJECTED", "积木文本过长或不是 B1"};
		String text = new String(body, java.nio.charset.StandardCharsets.UTF_8);
		if (com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockEditor.packet(text) == null) {
			return new String[] {"REJECTED", "积木文本过长或不是 B1"};
		}
		var program = com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockCodec.decode(text);
		if (program == null) return new String[] {"REJECTED", "积木文本过长或不是 B1"};
		var compiled = com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockCompiler.compile(program);
		if (compiled == null || !compiled.ok()) {
			String why = compiled == null || compiled.diagnostics.isEmpty() ? "积木不能编译" : compiled.diagnostics.get(0).message;
			return new String[] {"REJECTED", why};
		}
		try {
			com.yourname.radaraddon.deadlystrike.v2.DsUserCatalog catalog = new com.yourname.radaraddon.deadlystrike.v2.DsUserCatalog(
					root.resolve("user-modules.properties"));
			String id = "u" + com.yourname.radaraddon.deadlystrike.v2.DsBlueprintService.sha(body).substring(0, 12);
			com.yourname.radaraddon.deadlystrike.v2.DsUserModule have = catalog.find(id, 1);
			if (have != null && text.equals(have.graph)) return new String[] {"OK", "已交给服务器"};
			com.yourname.radaraddon.deadlystrike.v2.DsUserModule saved = catalog.saveBlocks(id, text);
			if (saved == null || saved.revision != 1) return new String[] {"REJECTED", "没能存成新能力"};
			return new String[] {"OK", "已交给服务器"};
		} catch (Exception ex) {
			return new String[] {"IO", ex.getClass().getSimpleName()};
		}
	}
}
