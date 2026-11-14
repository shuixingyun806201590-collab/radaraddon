package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.List;

/**
 * CVBG-RAIL-1 §3.4 / §3.5-3: may this ship be installed on a slide rail? Every reason found is returned (empty list =
 * yes), each with the fixed text the player sees. First version refuses rather than migrates any ship-id-keyed identity
 * (TK-016 8; user 11-12 agreed: claimed / bound / insured ships stay off the rail). Pure; top-level class.
 */
public final class ShipEligibility {

	public static final int MAX_BLOCKS = 4096;
	/** Largest shipyard box scanned cell by cell (64³). */
	public static final long MAX_BOX_VOLUME = 64L * 64L * 64L;
	public static final double MAX_DISTANCE = 8.0, MAX_SPEED = 3.0, MAX_SPIN = 30.0, MAX_TILT = 30.0;
	/** How many off-whitelist / coordinate-reference ids the message lists. */
	public static final int LIST = 5;

	/** Block namespaces allowed on a carriage (review H6: a whitelist, not a blacklist). */
	public static final List<String> NAMESPACES = List.of("minecraft", "create");
	/** Our own blocks allowed besides the namespaces. */
	public static final List<String> OWN = List.of("radaraddon:slide_rail", "radaraddon:slide_rail_drive");
	/** Explicitly refused although in an allowed namespace (absolute position in their NBT, review N1). */
	public static final List<String> DENY = List.of("create:belt",
			// its top-level "Source" is its display source, which the kinetic sanitizer strips (gate-2 re-review R3)
			"create:display_link",
			// gate-2 round 3: fire is not in Create's brittle list and removes itself in onPlace when written before the
			// block under it (N1); TNT can be lit by a powered wire's connection being recomputed mid-write (N3)
			"minecraft:fire", "minecraft:soul_fire", "minecraft:tnt");

	public enum Reason {
		SELECTION_STALE("选中已失效（船变了、滑轨被拆或超过 30 秒），请重新选中船上的滑轨"),
		TARGET_ON_SHIP("目标滑轨在一条 VS 船上，只能装到地面滑轨"),
		AI_NAME("AI / 系统船不能上滑轨"),
		TAOV_AI("TAOV AI 船不能上滑轨"),
		CLAIMED("已认领 / 绑定的船首版不能上滑轨（先入库或解除绑定）"),
		INSURED("已投保的船首版不能上滑轨"),
		STATIC_HOLD("船被其他功能冻结中，不能上滑轨"),
		CAMPAIGN("战役单位不能上滑轨"),
		COMPANIONS("带 ControlCraft 伴随船的船不能上滑轨"),
		FOREIGN_ENTITIES("船上有展示框、掉落物、生物或其他结构实体，先清掉再上滑轨"),
		OFF_WHITELIST("船上有首版不支持的方块"),
		COORDINATE_REFS("船上有记着坐标的方块（如传送带），首版不支持"),
		TOO_MANY_BLOCKS("方块太多（上限 " + MAX_BLOCKS + "）"),
		TOO_LARGE("船体包围盒太大（上限 " + MAX_BOX_VOLUME + " 格）"),
		NOT_ROUND_TRIP("船上有变回船时不能原样恢复的方块，首版不支持"),
		SCALED("船被缩放过，不能上滑轨"),
		UNLOADED("船有区块未加载，靠近一点再试"),
		TOO_FAST("船还在动，先停稳"),
		SPINNING("船还在转，先停稳"),
		TILTED("船倾斜超过 30°，先摆正"),
		TOO_FAR("离目标滑轨太远（需在 8 格内）"),
		FORBIDDEN_PLACE("这里不能切换（战役基地或工业维度）"),
		MASS_UNKNOWN("读不到船的质量，不能上滑轨"),
		// checked by TransitionSteps, not by check(): the target volume, the capture and the spawn packet
		TARGET_BLOCKED("落轨位置有方块或其他滑轨结构挡着"),
		CAPTURE_FAILED("捕获失败（世界未改动）"),
		PACKET_TOO_BIG("结构太大，客户端收不下（世界未改动）"),
		// release
		SETTLING("还在落轨，稍等"),
		DUPLICATE_SUSPECTED("这个结构对应的旧船仍然存在（可能是崩溃留下的两份），已拒绝变回，请管理员处理"),
		CREATE_FAILED("建船失败（结构未改动）"),
		CHECK_FAILED("结构自检失败（未改动）"),
		NOT_READY("船还没加载完成，稍后再试"),
		RAIL_UNREADABLE("读不到这条地面滑轨线路");

		public final String text;

		Reason(String text) {
			this.text = text;
		}
	}

	/** One refusal: the reason and the full text (with the listed ids where the reason has them). */
	public record Refusal(Reason reason, String text) {}

	private ShipEligibility() {}

	public static List<Refusal> check(ShipFacts f) {
		List<Refusal> out = new ArrayList<>();
		if (!f.selectionValid) add(out, Reason.SELECTION_STALE);
		if (f.targetOnShip) add(out, Reason.TARGET_ON_SHIP);
		if (f.aiOrSystemName) add(out, Reason.AI_NAME);
		if (f.taovAi) add(out, Reason.TAOV_AI);
		if (f.claimed) add(out, Reason.CLAIMED);
		if (f.insured) add(out, Reason.INSURED);
		if (f.staticHeld) add(out, Reason.STATIC_HOLD);
		if (f.campaignShell || f.campaignTank) add(out, Reason.CAMPAIGN);
		if (f.companions > 0) add(out, Reason.COMPANIONS);
		if (f.foreignEntities > 0) add(out, Reason.FOREIGN_ENTITIES);
		if (!f.offWhitelist.isEmpty()) out.add(new Refusal(Reason.OFF_WHITELIST, Reason.OFF_WHITELIST.text + "：" + list(f.offWhitelist)));
		if (!f.coordinateRefs.isEmpty()) out.add(new Refusal(Reason.COORDINATE_REFS, Reason.COORDINATE_REFS.text + "：" + list(f.coordinateRefs)));
		if (!f.notRoundTrip.isEmpty()) out.add(new Refusal(Reason.NOT_ROUND_TRIP, Reason.NOT_ROUND_TRIP.text + "：" + list(f.notRoundTrip)));
		if (f.blockCount > MAX_BLOCKS) add(out, Reason.TOO_MANY_BLOCKS);
		if (f.boxVolume > MAX_BOX_VOLUME) add(out, Reason.TOO_LARGE);
		if (f.scaled) add(out, Reason.SCALED);
		if (f.unloadedChunks > 0) add(out, Reason.UNLOADED);
		if (!(f.speed <= MAX_SPEED)) add(out, Reason.TOO_FAST);
		if (!(f.spinDegPerSec <= MAX_SPIN)) add(out, Reason.SPINNING);
		if (!(f.tiltDeg <= MAX_TILT)) add(out, Reason.TILTED);
		if (!(f.installDistance <= MAX_DISTANCE)) add(out, Reason.TOO_FAR);
		if (f.forbiddenPlace) add(out, Reason.FORBIDDEN_PLACE);
		if (!(f.mass > 0.0) || !Double.isFinite(f.mass)) add(out, Reason.MASS_UNKNOWN);
		return out;
	}

	/** Is a block id allowed on a carriage? */
	public static boolean whitelisted(String blockId) {
		if (blockId == null) {
			return false;
		}
		if (DENY.contains(blockId)) {
			return false;
		}
		if (OWN.contains(blockId)) {
			return true;
		}
		int colon = blockId.indexOf(':');
		String ns = colon < 0 ? "minecraft" : blockId.substring(0, colon);
		return NAMESPACES.contains(ns);
	}

	private static void add(List<Refusal> out, Reason r) {
		out.add(new Refusal(r, r.text));
	}

	private static String list(List<String> ids) {
		List<String> first = ids.size() > LIST ? ids.subList(0, LIST) : ids;
		return String.join("、", first) + (ids.size() > LIST ? " 等 " + ids.size() + " 种" : "");
	}
}
