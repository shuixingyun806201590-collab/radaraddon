package com.yourname.radaraddon.ai.acm.maneuver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 编队板：大脑每次被问到时登记本机；同队机按 ship id 升序两两成双机（偶数序号长机、奇数僚机）。
 * 只装本队自己的状态，不读敌方真值。顶层类，勿写内部类型。
 */
public final class AcmFlightBoard {

	/** 超过这么多拍没登记的机视为不在队内。 */
	public static long STALE_TICKS = 60L;
	public static long PURGE_TICKS = 1200L;

	private final Map<Long, AcmFlightEntry> entries = new HashMap<Long, AcmFlightEntry>();

	public AcmFlightEntry update(long shipId, int team, long tick, AcmVec pos, AcmVec nose, double speed) {
		Long key = Long.valueOf(shipId);
		AcmFlightEntry e = entries.get(key);
		if (e == null) {
			e = new AcmFlightEntry(shipId);
			entries.put(key, e);
		}
		e.team = team;
		e.tick = tick;
		e.pos = pos;
		e.nose = nose;
		e.speed = speed;
		return e;
	}

	public AcmFlightEntry get(long shipId) {
		return entries.get(Long.valueOf(shipId));
	}

	public int size() {
		return entries.size();
	}

	public void remove(long shipId) {
		entries.remove(Long.valueOf(shipId));
	}

	public void purge(long tick) {
		Iterator<AcmFlightEntry> it = entries.values().iterator();
		while (it.hasNext()) {
			AcmFlightEntry e = it.next();
			if (tick - e.tick > PURGE_TICKS) {
				it.remove();
			}
		}
	}

	/** 同队活跃机，按 ship id 升序。 */
	public List<AcmFlightEntry> team(int team, long tick) {
		List<AcmFlightEntry> out = new ArrayList<AcmFlightEntry>();
		for (AcmFlightEntry e : entries.values()) {
			if (e.team == team && tick - e.tick <= STALE_TICKS) {
				int i = 0;
				while (i < out.size() && out.get(i).shipId < e.shipId) {
					i++;
				}
				out.add(i, e);
			}
		}
		return out;
	}

	public AcmFlightRole roleOf(long shipId, int team, long tick) {
		List<AcmFlightEntry> mates = team(team, tick);
		int idx = -1;
		for (int i = 0; i < mates.size(); i++) {
			if (mates.get(i).shipId == shipId) {
				idx = i;
				break;
			}
		}
		if (idx < 0) {
			return new AcmFlightRole(0, true, false, null, AcmFlight.splitSide(shipId, shipId, true), 0.0);
		}
		boolean leader = (idx & 1) == 0;
		int partnerIdx = leader ? idx + 1 : idx - 1;
		AcmFlightEntry partner = partnerIdx >= 0 && partnerIdx < mates.size() ? mates.get(partnerIdx) : null;
		boolean two = partner != null;
		long leaderId = leader ? shipId : partner.shipId;
		int side = AcmFlight.splitSide(shipId, leaderId, leader || !two);
		double alt = AcmFlight.altitudeOffset(idx, leader || !two);
		return new AcmFlightRole(idx, leader || !two, two, partner, side, alt);
	}
}
