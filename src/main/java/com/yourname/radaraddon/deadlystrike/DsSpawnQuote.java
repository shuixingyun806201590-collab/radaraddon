package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.deadlystrike.v2.DsAiAsset;
import com.yourname.radaraddon.deadlystrike.v2.DsBlueprintService;
import com.yourname.radaraddon.shipyard.BlueprintImportScan;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.shipyard.PlayerYardProfile;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.shipyard.TaovHarborPriceLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Prices a stored hull with the shipyard quote, then charges only on pay. */
public final class DsSpawnQuote {
	private static final long QUOTE_MS = 10L * 60L * 1000L;
	private static final Map<UUID, DsSpawnHold> HOLDS = new ConcurrentHashMap<>();

	private DsSpawnQuote() {
	}

	public static void clear() {
		HOLDS.clear();
		com.yourname.radaraddon.deadlystrike.v2.DsSpawnReceipt.clear();
	}

	public static DsQuoteOutcome quote(ServerPlayer player, DsAiAsset asset, byte[] hull) {
		HOLDS.entrySet().removeIf(e -> e.getValue().expires < System.currentTimeMillis());
		DsQuoteOutcome refused = screen(player, asset, hull);
		if (refused != null) {
			return refused;
		}
		try {
			AircraftBlueprint copy = DsRtbExchange.decodeHull(hull);
			if (copy == null) {
				return new DsQuoteOutcome("BLOCKED", "船体读不出来，未报价");
			}
			BlueprintImportScan.Result scan = BlueprintImportScan.inspect(copy);
			if (!scan.passed) {
				String why = scan.reasons.isEmpty() ? "审查未过" : scan.reasons.get(0);
				return new DsQuoteOutcome("BLOCKED", why);
			}
			TaovHarborPriceLookup.Quote price = TaovHarborPriceLookup.price(player, scan.billable);
			if (!price.rejects.isEmpty() || price.total <= 0) {
				String why = price.rejects.isEmpty() ? "没有可计价的方块" : price.rejects.get(0);
				return new DsQuoteOutcome("BLOCKED", why);
			}
			ShipYardSavedData data = ShipYardSavedData.get(player.server);
			PlayerYardProfile profile = data.profile(player.getUUID());
			ShipYardOps.touchOnline(player);
			if (!profile.canBindMore()) {
				return new DsQuoteOutcome("BLOCKED", "世界绑定已满，未报价");
			}
			DsSpawnHold hold = new DsSpawnHold();
			hold.hullHash = DsBlueprintService.sha(hull);
			hold.assetHash = com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.hash(com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.encode(asset));
			hold.price = price.total;
			hold.expires = System.currentTimeMillis() + QUOTE_MS;
			hold.charged = false;
			HOLDS.put(player.getUUID(), hold);
			return new DsQuoteOutcome("QUOTE", "应付 " + price.total + " 券，再点支付生成");
		} catch (Exception ex) {
			return new DsQuoteOutcome("BLOCKED", "报价失败，未扣费");
		}
	}

	public static DsQuoteOutcome pay(ServerPlayer player, long nearId, BlockPos pos, Object near, DsAiAsset asset,
			byte[] hull, String request) {
		DsQuoteOutcome refused = screen(player, asset, hull);
		if (refused != null) {
			return refused;
		}
		com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal journal;
		String saved;
		try {
			journal = journal(player);
			saved = request == null ? "" : journal.phase(request);
		} catch (Exception ex) {
			return new DsQuoteOutcome("BLOCKED", "支付记录读不出来，未扣费");
		}
		String previous = DsRtbExchange.spawnStatus(player, nearId, asset, request);
		String decision = com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal.decide(saved, previous);
		if ("REFUND".equals(decision)) return refund(player, journal, request);
		if ("HOLD".equals(decision)) return new DsQuoteOutcome("BLOCKED", "原支付待核对，未重复扣费或生成");
		if ("DONE".equals(decision)) {
			return "READY".equals(previous)
					? new DsQuoteOutcome("OK", "此请求已生成，未重复扣费")
					: new DsQuoteOutcome("BLOCKED", "原请求已结束，请重新报价");
		}
		if ("READY".equals(previous)) return new DsQuoteOutcome("OK", "此请求已生成，未重复扣费");
		if (!"ABSENT".equals(previous)) return new DsQuoteOutcome("BLOCKED", "原请求待核对，未重复扣费或生成");
		if (ArenaOps.blocksShipYard(player)) {
			return new DsQuoteOutcome("BLOCKED", "对战中不能生成");
		}
		DsSpawnHold hold = HOLDS.get(player.getUUID());
		if (hold == null) {
			return new DsQuoteOutcome("BLOCKED", "还没有报价");
		}
		if (System.currentTimeMillis() > hold.expires) {
			HOLDS.remove(player.getUUID());
			return new DsQuoteOutcome("BLOCKED", "报价已过期，请重新生成报价");
		}
		if (!hold.hullHash.equals(DsBlueprintService.sha(hull)) || !hold.assetHash.equals(
				com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.hash(com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec.encode(asset)))) {
			return new DsQuoteOutcome("REJECTED", "报价和这份蓝图不一致");
		}
		if (!ChequeCurrency.itemsPresent()) {
			return new DsQuoteOutcome("BLOCKED", "没有绿宝石券，未生成");
		}
		ShipYardOps.touchOnline(player);
		if (!ShipYardSavedData.get(player.server).profile(player.getUUID()).canBindMore())
			return new DsQuoteOutcome("BLOCKED", "世界绑定已满，未扣费");
		int have = ChequeCurrency.balanceInInventory(player.getInventory());
		if (have < hold.price) {
			return new DsQuoteOutcome("BLOCKED", "券不足，需要 " + hold.price + "，未扣费");
		}
		try {
			journal.put(request, "RESERVED", hold.price);
		} catch (Exception ex) {
			return new DsQuoteOutcome("BLOCKED", "支付记录写不进去，未扣费");
		}
		if (!ChequeCurrency.tryTake(player, hold.price)) {
			try { journal.put(request, "ABORTED", hold.price); } catch (Exception ignored) { }
			return new DsQuoteOutcome("BLOCKED", "扣款失败，未生成");
		}
		try {
			journal.put(request, "TAKEN", hold.price);
		} catch (Exception ex) {
			return new DsQuoteOutcome("BLOCKED", "已扣费，支付记录待核对；请勿重复支付");
		}
		hold.charged = true;
		hold.request = request;
		HOLDS.remove(player.getUUID()); // A paid quote is never available for a second charge.
		com.yourname.radaraddon.deadlystrike.v2.DsSpawnReceipt.mark(player.getUUID().toString(), request);
		boolean spawned;
		try { spawned = DsRtbExchange.spawnCharged(player, nearId, pos, near, hull, asset, request); }
		catch (RuntimeException ex) {
			try { journal.put(request, "UNKNOWN", hold.price); } catch (Exception ignored) { }
			return new DsQuoteOutcome("BLOCKED", "已扣费，生成结果待核对；请勿重复支付");
		}
		finally { com.yourname.radaraddon.deadlystrike.v2.DsSpawnReceipt.consume(player.getUUID().toString(), request); }
		if (!spawned) {
			String status = DsRtbExchange.spawnStatus(player, nearId, asset, request);
			if (!"ABSENT".equals(status) && !"FAILED".equals(status)) {
				try { journal.put(request, "UNKNOWN", hold.price); } catch (Exception ignored) { }
				return new DsQuoteOutcome("BLOCKED", "已扣费，生成或绑定结果待核对；未自动退款或重造");
			}
			return refund(player, journal, request);
		}
		try { journal.put(request, "SETTLED", hold.price); } catch (Exception ignored) { }
		HOLDS.remove(player.getUUID());
		return new DsQuoteOutcome("OK", "已扣 " + hold.price + " 券并生成");
	}

	public static void resume(ServerPlayer player) {
		if (player == null) return;
		try {
			com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal journal = journal(player);
			for (String request : journal.requests()) {
				String decision = com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal.decide(
						journal.phase(request), DsRtbExchange.spawnPhase(player, request));
				if ("REFUND".equals(decision)) refund(player, journal, request);
			}
		} catch (Exception ex) {
			System.err.println("[DS workbench] payment resume: " + ex.getClass().getSimpleName());
		}
	}

	private static DsQuoteOutcome refund(ServerPlayer player,
			com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal journal, String request) {
		try {
			int price = journal.price(request);
			if (price <= 0) return new DsQuoteOutcome("BLOCKED", "退款金额待核对，未退款");
			journal.put(request, "REFUNDING", price);
			ChequeCurrency.giveChequePoints(player, price);
			journal.put(request, "REFUNDED", price);
			return new DsQuoteOutcome("BLOCKED", "生成失败，已退回 " + price + " 券");
		} catch (Exception ex) {
			return new DsQuoteOutcome("BLOCKED", "退款记录待核对，未再次退款");
		}
	}

	private static com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal journal(ServerPlayer player) {
		java.nio.file.Path file = player.server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
				.resolve("ds-ai-v2").resolve("payments").resolve(player.getUUID() + ".properties");
		return new com.yourname.radaraddon.deadlystrike.v2.DsPaymentJournal(file);
	}

	private static DsQuoteOutcome screen(ServerPlayer player, DsAiAsset asset, byte[] hull) {
		if (player == null || asset == null || hull == null || hull.length == 0) {
			return new DsQuoteOutcome("BLOCKED", "没有可报价的完整蓝图");
		}
		if (ArenaOps.blocksShipYard(player)) {
			return new DsQuoteOutcome("BLOCKED", "对战中不能生成");
		}
		return null;
	}
}

final class DsSpawnHold {
	String request = "";
	int price;
	String hullHash = "";
	String assetHash = "";
	long expires;
	boolean charged;
}

final class DsQuoteOutcome {
	final String code;
	final String note;

	DsQuoteOutcome(String code, String note) {
		this.code = code;
		this.note = note;
	}
}
