package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * One payment call. A failed precheck does not touch the wallet or the book.
 * Coupons come back in the same call only when the ledger proves no ship was left.
 */
public final class DsPaymentTxn {
	public static final int QUOTE_TICKS = 12000;
	public static final int PAY_GAP = 40;
	public static final int BIND_LIMIT = 6000;
	private static final Map<String, Long> LAST = new HashMap<>();

	private DsPaymentTxn() {
	}

	public interface Wallet {
		int balance();

		boolean take(int amount);

		void give(int amount);
	}

	public interface Placer {
		DsSpawnOutcome place();
	}

	public static final class Result {
		public final String code;
		public final String note;

		Result(String code, String note) {
			this.code = code;
			this.note = note;
		}
	}

	public static void resetLimits() {
		LAST.clear();
	}

	public static int quotePrice(int harborTotal, boolean cargoStripped) {
		if (!cargoStripped || harborTotal <= 0 || harborTotal > Integer.MAX_VALUE / 4) return -1;
		return harborTotal;
	}

	/** Negative difference charges nothing. A price that does not fit is refused. */
	public static int rtbDifference(int next, int standing) {
		if (next < 0 || standing < 0 || next > Integer.MAX_VALUE / 4) return -1;
		long diff = (long) next - standing;
		return diff <= 0 ? 0 : (int) diff;
	}

	/** Old files become audit rows or stuck rows. Nothing here refunds. */
	public static String importPhase(String old) {
		return switch (old == null ? "" : old) {
			case "SETTLED", "REFUNDED", "ABORTED" -> "SETTLED";
			default -> "STUCK";
		};
	}

	public static Result pay(DsPaymentBook book, Wallet wallet, Placer placer, DsPaymentRecord draft, String refusal) {
		if (book == null || wallet == null || draft == null || draft.requestId.isBlank()) {
			return new Result("BLOCKED", "没有这笔支付");
		}
		DsPaymentRecord prior = book.find(draft.requestId);
		if (prior != null) return new Result("DONE", "已生成，不重复扣费");
		Long last = LAST.get(draft.player);
		if (last != null && draft.gameTime - last < PAY_GAP) return new Result("BLOCKED", "支付太频繁，未扣费");
		if (refusal != null && !refusal.isBlank()) return new Result("BLOCKED", refusal);
		if (draft.price < 0) return new Result("BLOCKED", "报价无效，未扣费");
		if (draft.price > 0 && wallet.balance() < draft.price) return new Result("BLOCKED", "券不足，未扣费");
		LAST.put(draft.player, draft.gameTime);
		if (draft.price > 0 && !wallet.take(draft.price)) return new Result("BLOCKED", "扣款失败，未生成");
		DsSpawnOutcome outcome;
		try {
			outcome = placer == null ? new DsSpawnOutcome(0L, "ABSENT") : placer.place();
		} catch (RuntimeException ex) {
			System.err.println("[DS payment] place " + draft.requestId + " " + ex.getClass().getName());
			outcome = new DsSpawnOutcome(0L, "UNKNOWN");
		}
		if (outcome == null) outcome = new DsSpawnOutcome(0L, "UNKNOWN");
		if (outcome.provedEmpty()) {
			refundEmpty(wallet, draft);
			book.put(draft);
			return new Result("REFUNDED", draft.note);
		}
		draft.shipId = Math.max(0L, outcome.shipId);
		if (outcome.ready()) {
			draft.phase = "SETTLED";
			if (draft.note == null || draft.note.isBlank()) draft.note = "已生成";
			book.put(draft);
			return new Result("OK", "已扣 " + draft.price + " 券并生成");
		}
		draft.phase = "BIND_PENDING";
		draft.note = "已生成，正在完成绑定";
		book.put(draft);
		return new Result("PENDING", draft.note);
	}

	public static void markPending(DsPaymentBook book, DsPaymentRecord draft) {
		draft.phase = "BIND_PENDING";
		draft.note = "已生成，正在完成绑定";
		book.put(draft);
	}

	/** Same-call and continuation refund when the ledger proves no ship was left. */
	public static void refundEmpty(Wallet wallet, DsPaymentRecord row) {
		if (row == null) {
			return;
		}
		if (wallet != null && row.price > 0) {
			wallet.give(row.price);
		}
		row.price = 0;
		row.phase = "SETTLED";
		row.note = "生成失败，已当场退回";
	}

	/** Continues a bind or marks it stuck. The old predicate only settles or waits. */
	public static int resume(DsPaymentBook book, long now, Predicate<DsPaymentRecord> ready) {
		return resume(book, now, row -> ready != null && ready.test(row) ? DsPaymentResume.SETTLE : DsPaymentResume.WAIT,
				row -> null);
	}

	public static int resume(DsPaymentBook book, long now, ToIntFunction<DsPaymentRecord> judge,
			Function<DsPaymentRecord, Wallet> wallets) {
		if (book == null) {
			return 0;
		}
		int changed = 0;
		for (DsPaymentRecord row : new ArrayList<>(book.all())) {
			if (!"BIND_PENDING".equals(row.phase)) {
				continue;
			}
			int action = judge == null ? DsPaymentResume.WAIT : judge.applyAsInt(row);
			if (action == DsPaymentResume.SKIP) {
				continue;
			}
			if (action == DsPaymentResume.SETTLE) {
				row.phase = "SETTLED";
				row.note = "绑定完成";
				changed++;
				continue;
			}
			if (action == DsPaymentResume.REFUND) {
				Wallet wallet = wallets == null ? null : wallets.apply(row);
				if (wallet == null) {
					continue;
				}
				refundEmpty(wallet, row);
				changed++;
				continue;
			}
			if (now - row.gameTime >= BIND_LIMIT) {
				row.phase = "STUCK";
				row.note = "绑定超时，等管理员";
				changed++;
			}
		}
		return changed;
	}

	/**
	 * Refund only the player named on the row, and only once.
	 * A missing wallet means the player is offline or the command came from the console.
	 */
	public static String resolve(DsPaymentBook book, Wallet wallet, String requestId, String action, String walletPlayer) {
		return resolve(book, wallet, requestId, action, walletPlayer, "");
	}

	public static String resolve(DsPaymentBook book, Wallet wallet, String requestId, String action, String walletPlayer,
			String spawnPhase) {
		DsPaymentRecord row = book == null ? null : book.find(requestId);
		if (row == null) return "没有这笔";
		if ("refund".equals(action)) {
			if ("ADMIN_REFUNDED".equals(row.phase)) return "已经退过";
			if (DsPaymentResume.blocksAdminRefund(spawnPhase)) return "船已生成或仍在生成";
			if (wallet == null || walletPlayer == null || walletPlayer.isBlank() || !walletPlayer.equals(row.player)) {
				return "玩家不在，未退";
			}
			if (row.price > 0) wallet.give(row.price);
			row.phase = "ADMIN_REFUNDED";
			row.note = "管理员退回";
			return "已退";
		}
		if ("keep".equals(action)) {
			row.phase = "ADMIN_KEPT";
			row.note = "管理员保留";
			return "保留";
		}
		if ("delete-ship".equals(action)) {
			row.note = "管理员删除船";
			return "已标记删除";
		}
		return "未知处置";
	}
}
