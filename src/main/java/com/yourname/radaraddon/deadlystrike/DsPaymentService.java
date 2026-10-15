package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The only workbench call that takes coupons. A proved-empty placement is refunded in this same call. */
public final class DsPaymentService {
	private DsPaymentService() {
	}

	public static DsQuoteOutcome pay(ServerPlayer player, DsSpawnHold hold, String request, long nearId, BlockPos pos,
			Object near, com.yourname.radaraddon.deadlystrike.v2.DsAiAsset asset, byte[] hull) {
		if (player == null || hold == null || request == null || request.isBlank()) {
			return new DsQuoteOutcome("BLOCKED", "没有这笔支付");
		}
		DsPaymentSavedData data = DsPaymentSavedData.get(player.server);
		int price = player.isCreative() || player.hasPermissions(2) ? 0 : hold.price;
		DsPaymentRecord draft = new DsPaymentRecord(request, player.getUUID().toString(), "SPAWN");
		draft.price = price;
		draft.hullHash = hold.hullHash;
		draft.assetId = asset == null || asset.displayName == null ? "" : asset.displayName;
		draft.gameTime = 0L;
		draft.dimension = "minecraft:overworld";
		if (player.serverLevel() != null) {
			draft.gameTime = player.serverLevel().getGameTime();
			if (player.serverLevel().dimension() != null && player.serverLevel().dimension().location() != null) {
				draft.dimension = player.serverLevel().dimension().location().toString();
			}
		}
		DsPaymentTxn.Wallet wallet = wallet(player);
		DsPaymentTxn.Result result = DsPaymentTxn.pay(data.book, wallet, () -> {
			boolean placed = DsRtbExchange.spawnCharged(player, nearId, pos, near, hull, asset, request);
			String phase = DsRtbExchange.spawnStatus(player, nearId, asset, request);
			if (phase == null || phase.isBlank()) phase = "UNKNOWN";
			if (placed && "READY".equals(phase)) return new DsSpawnOutcome(1L, "READY");
			if (placed) return new DsSpawnOutcome(1L, phase);
			if ("FAILED".equals(phase) || "ABSENT".equals(phase)) return new DsSpawnOutcome(0L, phase);
			return new DsSpawnOutcome(0L, phase);
		}, draft, "");
		data.setDirty();
		String code = "OK".equals(result.code) || "DONE".equals(result.code) ? "OK" : "BLOCKED";
		return new DsQuoteOutcome(code, result.note);
	}

	/** Bind continuation never takes or returns coupons except a proved-empty ledger row. */
	public static void continueBinds(MinecraftServer server, long now) {
		if (server == null) {
			return;
		}
		DsPaymentSavedData data = DsPaymentSavedData.get(server);
		DsPaymentTxn.resume(data.book, now, row -> {
			ServerPlayer player = online(server, row.player);
			if (player == null) {
				return DsPaymentResume.SKIP;
			}
			return DsPaymentResume.of(DsRtbExchange.spawnPhase(player, row.requestId), true);
		}, row -> {
			ServerPlayer player = online(server, row.player);
			return player == null ? null : wallet(player);
		});
		data.setDirty();
	}

	static ServerPlayer online(MinecraftServer server, String id) {
		if (server == null || id == null || id.isBlank()) {
			return null;
		}
		try {
			return server.getPlayerList().getPlayer(java.util.UUID.fromString(id));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	static DsPaymentTxn.Wallet wallet(ServerPlayer player) {
		return new DsPaymentTxn.Wallet() {
			@Override
			public int balance() {
				return ChequeCurrency.balanceInInventory(player.getInventory());
			}

			@Override
			public boolean take(int amount) {
				return amount <= 0 || ChequeCurrency.tryTake(player, amount);
			}

			@Override
			public void give(int amount) {
				if (amount > 0) ChequeCurrency.giveChequePoints(player, amount);
			}
		};
	}
}
