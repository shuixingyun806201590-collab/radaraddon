package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.tac.GroundDrivable;

/**
 * GV-4 游戏侧：射击位搜索的"车能停在这里"= GV-2 地图净空 ≥ 规则需求。候选点所在块还没派生层时先在导航预算内构建（每 tick 12 单位，GV-2
 * 的同一预算；超预算的候选这次算不行，2 s 后重搜再看），不然 40–85 m 外的候选永远未知（对局台 tac_cover_1 实测）。顶层类。
 */
public final class GroundTacDrivable implements GroundDrivable {
	private final GroundNavMap map;
	private final GroundNavRules rules;
	private final GroundNavBudget budget;

	public GroundTacDrivable(GroundNavMap map, GroundNavRules rules, GroundNavBudget budget) {
		this.map = map;
		this.rules = rules;
		this.budget = budget;
	}

	@Override
	public boolean drivable(double x, double z) {
		int c = map.clear8At(x, z);
		if (c < 0 && budget != null) {
			map.ensureDerivedAt(x, z, budget);
			c = map.clear8At(x, z);
		}
		return c >= rules.clearNeed8;
	}
}
