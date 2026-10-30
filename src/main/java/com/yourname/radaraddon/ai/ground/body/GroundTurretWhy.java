package com.yourname.radaraddon.ai.ground.body;

/**
 * GV-8: why a blueprint tank's turret did not assemble. {@code OrdinanceTelBlockEntity.assemble()} returns silently on four paths (not a
 * live level, not a bearing block, Create found no structure, Create threw {@code AssemblyException}); {@link GroundTurretProbe} reads the
 * facts after a failed attempt and this pure rule names the path, first cause first. Offline-tested (tools/ai/test_ground_blueprint.py).
 * Top-level class.
 */
public final class GroundTurretWhy {
	public static final String TEL_MISSING = "tel-missing";
	public static final String NOT_LIVE = "not-live-level";
	public static final String NOT_BEARING = "not-bearing";
	public static final String LOST = "assembled-then-lost";
	public static final String CREATE_EXCEPTION = "create-exception";
	public static final String ANCHOR_EMPTY = "anchor-empty";
	public static final String CAMPAIGN_GUARD = "campaign-guard";
	public static final String CREATE_EMPTY = "create-empty";
	public static final String NEST_PREP = "nest-prep";
	public static final String UNKNOWN = "unknown";
	/** The TEL assembled but no CBC gun rides it (the gun blocks went into the turret as plain blocks: GV-3 cannot load or fire). */
	public static final String GUN_MISSING = "gun-missing";

	private GroundTurretWhy() {
	}

	/**
	 * @param telFound        an {@code OrdinanceTelBlockEntity} stands at the build's {@code telYard}
	 * @param live            its level passes {@code isLiveMinecraftLevel}
	 * @param bearing         its block is a Create {@code BearingBlock}
	 * @param running         the bearing says it runs
	 * @param movedAlive      its structure entity exists and is alive
	 * @param createException the TEL's last {@code AssemblyException} or the dry run's (empty = none)
	 * @param anchorAir       the cell in front of the TEL (Create's anchor) is air
	 * @param guard           {@code CampaignProtection.locked} holds the anchor (campaign capture guard: {@code moveBlock} returns false)
	 * @param dryOk           a bare Create bearing assembly of the same TEL (no TK-005 nest step) succeeds
	 */
	public static String classify(boolean telFound, boolean live, boolean bearing, boolean running, boolean movedAlive,
			String createException, boolean anchorAir, boolean guard, boolean dryOk) {
		if (!telFound) return TEL_MISSING;
		if (!live) return NOT_LIVE;
		if (!bearing) return NOT_BEARING;
		if (running && !movedAlive) return LOST;
		if (createException != null && !createException.isEmpty()) return CREATE_EXCEPTION;
		if (anchorAir) return ANCHOR_EMPTY;
		if (guard) return CAMPAIGN_GUARD;
		if (!dryOk) return CREATE_EMPTY;
		return NEST_PREP;
	}

	/** One line for the log / status, Chinese, after the code. */
	public static String text(String code) {
		if (TEL_MISSING.equals(code)) return "船坞里 telYard 处没有转台方块实体";
		if (NOT_LIVE.equals(code)) return "转台所在世界不是真实 MC 世界（FakeLevel）";
		if (NOT_BEARING.equals(code)) return "转台格的方块状态不是 Create 轴承";
		if (LOST.equals(code)) return "组装后结构实体立刻没了（被移除）";
		if (CREATE_EXCEPTION.equals(code)) return "Create 组装抛 AssemblyException";
		if (ANCHOR_EMPTY.equals(code)) return "转台前方（Create 锚点）是空气";
		if (CAMPAIGN_GUARD.equals(code)) return "战役防拆护栏把锚点判成战役装备（moveBlock 返回 false）";
		if (CREATE_EMPTY.equals(code)) return "Create 泛洪没抓到方块";
		if (NEST_PREP.equals(code)) return "单独 Create 组装能成，TK-005 嵌套准备那步失败";
		if (GUN_MISSING.equals(code)) return "转台装上了，但 CBC 炮没组成（炮身当普通方块进了炮塔）";
		return "原因未识别";
	}
}
