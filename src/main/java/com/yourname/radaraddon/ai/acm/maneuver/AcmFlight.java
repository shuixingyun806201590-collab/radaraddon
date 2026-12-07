package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 双机/编队分工：分侧（ship id 位异或奇偶，不用目标 id；双机两人相反）、错层高度、
 * 战斗展开 / 尾随站位、交战时"主攻 / 掩护"站位与掩护目标判定。距离格、速度格/秒。
 * 顶层类，勿写内部类型。
 */
public final class AcmFlight {

	/** 战斗展开：横向间隔、纵向落后、僚机高出。 */
	public static double SPREAD_LATERAL = 320.0;
	public static double SPREAD_BEHIND = 40.0;
	public static double WING_ALT_SEP = 45.0;
	/** 尾随：落后距离与高出。 */
	public static double TRAIL_BEHIND = 450.0;
	public static double TRAIL_ABOVE = 30.0;
	/** 掩护位：在交战圈侧方、上方。 */
	public static double SUPPORT_LATERAL = 450.0;
	public static double SUPPORT_ABOVE = 70.0;
	/** 不同双机之间的错层（格）。 */
	public static double PAIR_ALT_STEP = 30.0;
	/** 掩护判定：盯着搭档后半球的敌机距离。 */
	public static double COVER_RANGE = 700.0;

	private AcmFlight() {
	}

	/** 单机自身分侧：ship id 多位异或后的奇偶。 */
	public static int baseSide(long id) {
		long h = id ^ (id >>> 1) ^ (id >>> 7) ^ (id >>> 17) ^ (id >>> 31);
		return (h & 1L) == 0L ? 1 : -1;
	}

	/** 分侧：长机（或单机）用长机 id 的位奇偶，僚机取反，保证双机两人分向两边。 */
	public static int splitSide(long selfId, long leaderId, boolean isLeader) {
		int s = baseSide(leaderId);
		return isLeader ? s : -s;
	}

	/** 错层：僚机高出 WING_ALT_SEP；第 n 对双机再按 ±PAIR_ALT_STEP 交替。 */
	public static double altitudeOffset(int ordinal, boolean isLeader) {
		int pair = ordinal / 2;
		double pairOff = pair == 0 ? 0.0 : ((pair & 1) == 1 ? PAIR_ALT_STEP * ((pair + 1) / 2) : -PAIR_ALT_STEP * (pair / 2));
		return pairOff + (isLeader ? 0.0 : WING_ALT_SEP);
	}

	private static AcmVec right(AcmVec heading) {
		AcmVec h = heading.horizontal().norm(AcmVec.NORTH);
		return new AcmVec(-h.z, 0.0, h.x);
	}

	/** 战斗展开站位：长机侧方 side·SPREAD_LATERAL，略后，高出。 */
	public static AcmVec spreadPoint(AcmVec leaderPos, AcmVec leaderNose, int side) {
		AcmVec h = leaderNose.horizontal().norm(AcmVec.NORTH);
		return leaderPos.addScaled(right(leaderNose), side * SPREAD_LATERAL).addScaled(h, -SPREAD_BEHIND)
				.addScaled(AcmVec.UP, WING_ALT_SEP);
	}

	/** 尾随站位。 */
	public static AcmVec trailPoint(AcmVec leaderPos, AcmVec leaderNose) {
		AcmVec h = leaderNose.horizontal().norm(AcmVec.NORTH);
		return leaderPos.addScaled(h, -TRAIL_BEHIND).addScaled(AcmVec.UP, TRAIL_ABOVE);
	}

	/** 掩护位：交战点侧方（垂直于搭档→目标连线，按本机分侧）、上方。 */
	public static AcmVec supportPoint(AcmVec partnerPos, AcmVec targetPos, int side) {
		AcmVec mid = partnerPos.add(targetPos).scale(0.5);
		AcmVec axis = targetPos.sub(partnerPos).horizontal().norm(AcmVec.NORTH);
		AcmVec r = new AcmVec(-axis.z, 0.0, axis.x);
		return mid.addScaled(r, side * SUPPORT_LATERAL).addScaled(AcmVec.UP, SUPPORT_ABOVE);
	}

	/**
	 * 保持站位：朝"站位点 + 参考速度提前 2 秒"飞，速度按实际站位前后误差加减（±8）。
	 * 只有实际落后/侧向偏离超过600格时才全速追位；提前量不能当成落后距离，超前不能全速越飞越远。
	 */
	public static AcmSteer station(AcmVec own, AcmVec nose, AcmVec point, AcmVec refVel, double refSpeed,
								   AcmEnergy en, String label) {
		AcmVec aim = point.addScaled(refVel, 2.0);
		AcmVec to = aim.sub(own);
		double dist = to.length();
		AcmVec refDir = refVel.norm(nose);
		AcmVec dir;
		if (dist < 40.0) {
			dir = refDir;
		} else {
			dir = to.norm(nose);
		}
		AcmVec stationError = point.sub(own);
		double along = stationError.dot(refDir);
		double adj = along * 0.05;
		if (adj > 8.0) {
			adj = 8.0;
		}
		if (adj < -8.0) {
			adj = -8.0;
		}
		double spd = (refSpeed > 0.0 ? refSpeed : en.vCorner) + adj;
		if (stationError.length() > 600.0 && along >= 0.0) {
			spd = en.vMax;
		}
		if (spd > en.vMax) {
			spd = en.vMax;
		}
		if (spd < en.vStall + 10.0) {
			spd = en.vStall + 10.0;
		}
		return new AcmSteer(dir, spd, label);
	}

	/** 掩护位走线：离站位点远就飞过去，近了绕站位点盘旋（按分侧方向）。 */
	public static AcmSteer support(AcmVec own, AcmVec nose, AcmVec partnerPos, AcmVec targetPos, int side,
								   AcmEnergy en) {
		AcmVec p = supportPoint(partnerPos, targetPos, side);
		AcmVec to = p.sub(own);
		double d = to.length();
		AcmVec dir;
		if (d > 150.0) {
			dir = to.norm(nose);
		} else {
			AcmVec radial = to.horizontal().norm(nose.horizontal().norm(AcmVec.NORTH));
			AcmVec tangent = new AcmVec(-radial.z * side, 0.0, radial.x * side);
			dir = tangent.addScaled(radial, 0.3).addScaled(AcmVec.UP, (p.y - own.y) * 0.01).norm(nose);
		}
		return new AcmSteer(dir, en.vCorner + 6.0, "flight:support");
	}

	/** 敌机是否咬着搭档（在搭档后半球、机头指搭档、距离内）：掩护机应转去打它。 */
	public static boolean threatensPartner(AcmVec partnerPos, AcmVec partnerNose, AcmVec banditPos,
										   AcmVec banditHeading) {
		if (banditHeading == null) {
			return false;
		}
		double r = partnerPos.distance(banditPos);
		if (r > COVER_RANGE) {
			return false;
		}
		double partnerAta = AcmGeometry.ataDeg(partnerPos, partnerNose, banditPos);
		double banditAta = AcmGeometry.ataDeg(banditPos, banditHeading, partnerPos);
		return partnerAta > 100.0 && banditAta < 45.0;
	}
}
