package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmContact;
import com.yourname.radaraddon.ai.acm.AcmManeuverHook;
import com.yourname.radaraddon.ai.acm.AcmManeuvers;
import com.yourname.radaraddon.ai.acm.AcmSelf;
import com.yourname.radaraddon.ai.acm.AcmThreatView;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * PL-008 A3+A4 机动大脑：能量账 + 超视距/近距机动 + 双机分工 + 性格/反应延迟。
 *
 * <ul>
 * <li>来袭威胁（threat.present）：导弹防御归 A1，原样采用 proposed 的方向/开火/干扰，只加能量限制（限转弯率、按能量给速度）。</li>
 * <li>无目标：僚机保持战斗展开站位，否则采用 proposed（限能量）。</li>
 * <li>有目标：预测距离 &gt; wvrRange 走 AcmBvrTactics（偏置/钳形/抢高/拖），否则 AcmBfm；
 * 双机僚机在长机主攻时去掩护位，敌机咬长机时转去打它。</li>
 * <li>所有决定经 AcmReaction 延迟 persona.reactionTicks；最终方向加性格瞄准误差，按 AcmEnergy 限制转弯率与速度。</li>
 * </ul>
 * 开火决定原样透传 proposed（A2 负责）。单位：位置格、速度格/秒、转弯率度/拍、时间拍。
 * 只在服务端线程调用。顶层类，勿写内部类型、匿名类与 lambda。
 */
public final class AcmManeuverBrain implements AcmManeuverHook {

	public static final int DECISION_BVR = 101;
	public static final int DECISION_SUPPORT = 200;

	/** 近距门限（格）：预测距离小于它进入 BFM，大于 wvrRange·wvrExitFactor 才回到 BVR。 */
	public double wvrRange = 1200.0;
	public double wvrExitFactor = 1.15;
	/** 最低离地高度（格）与前视秒数。 */
	public double minAgl = 40.0;
	public double floorLookSec = 1.5;
	/** 默认难度档（AcmPersona.MIXED/ROOKIE/VETERAN/ACE）。 */
	public int difficultyTier = AcmPersona.MIXED;
	/** 能量账与实测速度的同步：偏差超过 syncTolerance 时每次按 syncGain 拉近。 */
	public double syncGain = 0.25;
	public double syncTolerance = 6.0;
	/** 关掉性格（瞄准误差、速度偏置、反应延迟）做对照。 */
	public boolean personaEnabled = true;

	private final Map<Long, AcmPilotMemory> pilots = new HashMap<Long, AcmPilotMemory>();
	private final Map<Long, Integer> airframes = new HashMap<Long, Integer>();
	private final Map<Long, AcmPersona> personas = new HashMap<Long, AcmPersona>();
	private final AcmFlightBoard board = new AcmFlightBoard();
	private long lastPurge = Long.MIN_VALUE;

	/** 安装为全局机动钩子（由后续接线调用，游戏代码现在不调）。 */
	public static AcmManeuverBrain install() {
		AcmManeuverBrain b = new AcmManeuverBrain();
		AcmManeuvers.set(b);
		return b;
	}

	public void setAirframe(long shipId, int airframe) {
		airframes.put(Long.valueOf(shipId), Integer.valueOf(airframe));
		pilots.remove(Long.valueOf(shipId));
	}

	/** 覆盖某机性格（PL-007 进化出的参数行）。 */
	public void setPersona(long shipId, AcmPersona persona) {
		personas.put(Long.valueOf(shipId), persona);
		pilots.remove(Long.valueOf(shipId));
	}

	public AcmFlightBoard board() {
		return board;
	}

	public AcmPilotMemory memory(long shipId) {
		Long key = Long.valueOf(shipId);
		AcmPilotMemory m = pilots.get(key);
		if (m == null) {
			AcmPersona p = personas.get(key);
			if (p == null) {
				p = AcmPersona.generate(shipId, difficultyTier);
			}
			Integer af = airframes.get(key);
			AcmEnergy en = AcmEnergy.forAirframe(af == null ? AcmEnergy.FIGHTER : af.intValue());
			m = new AcmPilotMemory(shipId, p, en);
			if (!personaEnabled) {
				m.reaction.setDelay(0);
			}
			pilots.put(key, m);
		}
		return m;
	}

	@Override
	public AcmCommand maneuver(AcmSelf self, AcmContact target, List<AcmContact> contacts, AcmThreatView threat,
							   AcmCommand proposed) {
		if (self == null) {
			return proposed;
		}
		long tick = self.tick;
		AcmPilotMemory m = memory(self.shipId);
		AcmEnergy en = m.energy;
		if (en == null) {
			return proposed;
		}
		purge(tick);
		AcmPersona per = m.persona;
		AcmVec pos = new AcmVec(self.x, self.y, self.z);
		AcmVec vel = new AcmVec(self.vx, self.vy, self.vz);
		AcmVec nose = AcmGeometry.heading(new AcmVec(self.nx, self.ny, self.nz), vel);
		if (nose == null) {
			nose = AcmVec.NORTH;
		}
		double dt = 1.0;
		if (m.lastTick != Long.MIN_VALUE) {
			dt = tick - m.lastTick;
			if (dt < 1.0) {
				dt = 1.0;
			}
			if (dt > 20.0) {
				dt = 20.0;
			}
		}
		m.lastTick = tick;
		if (m.state == null) {
			m.state = new AcmEnergyState(self.speed > 0.0 ? self.speed : en.vCorner);
		} else if (self.speed > 0.0 && Math.abs(self.speed - m.state.speed) > syncTolerance) {
			m.state.speed += (self.speed - m.state.speed) * syncGain;
		}
		double v = m.state.speed;
		AcmVec ownVel = nose.scale(v);
		double agl = self.y - self.groundY;
		AcmFlightEntry me = board.update(self.shipId, self.team, tick, pos, nose, v);
		AcmFlightRole role = board.roleOf(self.shipId, self.team, tick);
		int side = role.twoShip ? role.side : per.preferredTurnSide;

		AcmSteer steer;
		boolean pass = false;
		int bfmMode = 0;
		boolean engaged = false;
		if (threat != null && threat.present) {
			steer = fromProposed(proposed, nose, en);
			pass = true;
			m.bfm.mode = 0;
		} else if (target == null) {
			m.wvr = false;
			m.bfm.mode = 0;
			AcmFlightEntry lead = role.partner;
			if (!role.leader && lead != null) {
				AcmVec point = AcmFlight.spreadPoint(lead.pos, lead.nose, role.side);
				steer = AcmFlight.station(pos, nose, point, lead.nose.scale(lead.speed), lead.speed, en,
						"flight:spread");
			} else {
				steer = fromProposed(proposed, nose, en);
			}
		} else {
			AcmVec tPos = new AcmVec(target.x, target.y, target.z);
			AcmVec tVel = new AcmVec(target.vx, target.vy, target.vz);
			AcmVec tHead = AcmGeometry.heading(new AcmVec(target.nx, target.ny, target.nz), tVel);
			AcmVec pred = AcmBvrTactics.predict(tPos, tVel, target.lastSeenTick, tick);
			double range = pos.distance(pred);
			boolean wvr = m.wvr ? range < wvrRange * wvrExitFactor : range < wvrRange;
			m.wvr = wvr;
			AcmVec fPos = pred;
			AcmVec fVel = tVel;
			AcmVec fHead = tHead;
			long fId = target.shipId;
			int want;
			if (!wvr) {
				m.bfm.mode = 0;
				want = DECISION_BVR;
			} else {
				AcmFlightEntry partner = role.partner;
				engaged = role.leader || partner == null || tick - partner.tick > AcmFlightBoard.STALE_TICKS
						|| !partner.engaged || AcmBfm.defensive(partner.bfmMode);
				if (!role.leader && partner != null && contacts != null) {
					AcmContact cover = threatToPartner(contacts, partner, tick);
					if (cover != null) {
						fVel = new AcmVec(cover.vx, cover.vy, cover.vz);
						fPos = AcmBvrTactics.predict(new AcmVec(cover.x, cover.y, cover.z), fVel, cover.lastSeenTick, tick);
						fHead = AcmGeometry.heading(new AcmVec(cover.nx, cover.ny, cover.nz), fVel);
						fId = cover.shipId;
						engaged = true;
					}
				}
				AcmRelative rel0 = AcmGeometry.relative(pos, nose, ownVel, fPos, fVel, fHead);
				if (AcmBfm.threatRear(rel0)) {
					engaged = true;
				}
				if (!engaged && per.discipline < 0.4 && rel0.range < 400.0) {
					engaged = true;
				}
				if (engaged) {
					boolean mistake = personaEnabled && per.mistake(tick, 1);
					int desired = AcmBfm.desiredMode(rel0, v, fVel.length(), agl, en, per, m.bfm.mode,
							m.bfm.age(tick), mistake);
					want = AcmBfm.decide(m.bfm, desired, tick);
				} else {
					m.bfm.mode = 0;
					want = DECISION_SUPPORT;
				}
			}
			int eff = personaEnabled ? m.reaction.filter(tick, want) : want;
			if (!personaEnabled) {
				m.reaction.reset(want);
			}
			m.decision = eff;
			if (AcmBfm.valid(eff)) {
				AcmRelative rel = AcmGeometry.relative(pos, nose, ownVel, fPos, fVel, fHead);
				AcmVec prev = null;
				if (m.prevTargetVel != null && m.prevTargetId == fId && tick - m.prevTargetTick <= 2L) {
					prev = m.prevTargetVel;
				}
				steer = AcmBfm.steer(eff, pos, nose, ownVel, v, fPos, fVel, prev, rel, en, side, agl);
				bfmMode = eff;
				engaged = true;
				m.prevTargetVel = fVel;
				m.prevTargetId = fId;
				m.prevTargetTick = tick;
			} else if (eff == DECISION_SUPPORT && role.partner != null) {
				steer = AcmFlight.support(pos, nose, role.partner.pos, fPos, role.side, en);
			} else {
				boolean hotKnown = tHead != null && (target.radarTrack || target.datalink || target.visual);
				steer = AcmBvrTactics.steer(m.bvr, pos, nose, v, tPos, tVel, tHead, target.uncertainty, hotKnown,
						target.lastSeenTick, tick, role.side, role.twoShip, role.altOffset, self.groundY, wvrRange, en, per);
				engaged = true;
			}
		}

		AcmVec dir = steer.dir;
		if (!pass && personaEnabled) {
			dir = AcmReaction.aimError(dir, per.seed, tick, per.aimErrorDeg);
		}
		dir = en.limitPitch(floorGuard(dir, nose, agl, v, en), v);
		double maxTurn = en.maxTurnRateDeg(v);
		double cap = maxTurn;
		if (steer.turnCap == steer.turnCap && steer.turnCap < cap) {
			cap = steer.turnCap;
		}
		AcmVec sideAxis = side > 0 ? AcmVec.UP.scale(-1.0) : AcmVec.UP;
		AcmVec cmd = AcmGeometry.rotateToward(nose, dir, cap * dt, sideAxis);
		double turnDeg = AcmVec.angleDeg(nose, cmd) / dt;
		double climb = cmd.y * v / AcmEnergy.TICKS_PER_SECOND * dt;
		double throttle = steer.throttle + (pass || !personaEnabled ? 0.0 : per.speedBias);
		if (throttle > en.vMax) {
			throttle = en.vMax;
		}
		if (throttle < en.vStall + 6.0) {
			throttle = en.vStall + 6.0;
		}
		en.step(m.state, turnDeg, climb, dt, throttle);
		double speedOut = m.state.speed;
		me.bfmMode = bfmMode;
		me.engaged = engaged;
		me.targetId = target == null ? 0L : target.shipId;
		m.label = steer.label;
		boolean fire = proposed != null && proposed.fire;
		long fireTarget = proposed == null ? 0L : proposed.fireTarget;
		int decoy = proposed == null ? 0 : proposed.decoy;
		String mode = pass && proposed != null ? proposed.mode : "acm:" + steer.label;
		return new AcmCommand(cmd.x, cmd.y, cmd.z, speedOut, fire, fireTarget, decoy, mode);
	}

	private static AcmSteer fromProposed(AcmCommand proposed, AcmVec nose, AcmEnergy en) {
		if (proposed == null) {
			return new AcmSteer(nose, en.vCorner, "hold");
		}
		AcmVec d = new AcmVec(proposed.dx, proposed.dy, proposed.dz).norm(nose);
		double s = proposed.speed > 0.0 && Double.isFinite(proposed.speed) ? proposed.speed : en.vCorner;
		return new AcmSteer(d, s, proposed.mode == null ? "proposed" : proposed.mode);
	}

	/**
	 * 地面保护：按当前机头与期望方向中更低者前视 floorLookSec 秒，再加上把机头拉平所需时间内的下沉，
	 * 低于 minAgl 就强制抬头。
	 */
	private AcmVec floorGuard(AcmVec dir, AcmVec nose, double agl, double v, AcmEnergy en) {
		double low = dir.y < nose.y ? dir.y : nose.y;
		double sink = 0.0;
		if (nose.y < 0.0) {
			double pitchDeg = Math.toDegrees(Math.asin(-nose.y < 1.0 ? -nose.y : 1.0));
			double recoverTicks = pitchDeg / Math.max(0.5, en.maxTurnRateDeg(v));
			sink = -nose.y * 0.5 * v / AcmEnergy.TICKS_PER_SECOND * recoverTicks;
		}
		double ahead = agl + (low < 0.0 ? low : 0.0) * v * floorLookSec - sink;
		if (ahead >= minAgl && agl >= minAgl) {
			return dir;
		}
		double need = (minAgl - agl) * 0.02 + 0.1;
		if (need < 0.1) {
			need = 0.1;
		}
		if (need > 0.6) {
			need = 0.6;
		}
		AcmVec h = dir.horizontal();
		double hl = h.length();
		if (hl < 1.0e-6) {
			return new AcmVec(0.0, 1.0, 0.0);
		}
		double y = dir.y > need ? dir.y : need;
		return new AcmVec(h.x / hl, y, h.z / hl).norm(dir);
	}

	private static AcmContact threatToPartner(List<AcmContact> contacts, AcmFlightEntry partner, long tick) {
		AcmContact best = null;
		double bestR = Double.MAX_VALUE;
		for (int i = 0; i < contacts.size(); i++) {
			AcmContact c = contacts.get(i);
			if (c == null) {
				continue;
			}
			AcmVec cv = new AcmVec(c.vx, c.vy, c.vz);
			AcmVec cp = AcmBvrTactics.predict(new AcmVec(c.x, c.y, c.z), cv, c.lastSeenTick, tick);
			AcmVec ch = AcmGeometry.heading(new AcmVec(c.nx, c.ny, c.nz), cv);
			if (AcmFlight.threatensPartner(partner.pos, partner.nose, cp, ch)) {
				double r = cp.distance(partner.pos);
				if (r < bestR) {
					bestR = r;
					best = c;
				}
			}
		}
		return best;
	}

	private void purge(long tick) {
		if (lastPurge != Long.MIN_VALUE && tick - lastPurge < 200L && tick >= lastPurge) {
			return;
		}
		lastPurge = tick;
		board.purge(tick);
		Iterator<AcmPilotMemory> it = pilots.values().iterator();
		while (it.hasNext()) {
			AcmPilotMemory p = it.next();
			if (p.lastTick != Long.MIN_VALUE && tick - p.lastTick > AcmFlightBoard.PURGE_TICKS) {
				it.remove();
			}
		}
	}
}
