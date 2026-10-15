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
		DsPaymentTxn.resetLimits();
		com.yourname.radaraddon.deadlystrike.v2.DsMountStock.clear();
		DsPaymentSavedData.forgetUnsaved();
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
		if (!ShipYardSavedData.get(player.server).profile(player.getUUID()).canBindMore()) {
			return new DsQuoteOutcome("BLOCKED", "世界绑定已满，未扣费");
		}
		int have = ChequeCurrency.balanceInInventory(player.getInventory());
		if (have < hold.price && !player.isCreative() && !player.hasPermissions(2)) {
			return new DsQuoteOutcome("BLOCKED", "券不足，需要 " + hold.price + "，未扣费");
		}
		HOLDS.remove(player.getUUID());
		return DsPaymentService.pay(player, hold, request, nearId, pos, near, asset, hull);
	}

	/** Login and the periodic tick do not take or return coupons. */
	public static void resume(ServerPlayer player) {
		if (player == null) return;
		DsPaymentService.continueBinds(player.server, player.serverLevel().getGameTime());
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
