package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmContact;
import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.ai.acm.AcmManeuverHook;
import com.yourname.radaraddon.ai.acm.AcmManeuvers;
import com.yourname.radaraddon.ai.acm.AcmSelf;
import com.yourname.radaraddon.ai.acm.AcmThreatView;
import com.yourname.radaraddon.ai.acm.AcmUnits;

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
 * 开火决定原样透传 proposed（A2 负责）。内部单位：位置格、速度格/秒、转弯率度/拍、时间拍。
 *
 * <p><b>单位边界（PL-008 集成）</b>：契约类型 AcmSelf/AcmContact/AcmCommand 的速度一律是格/拍
 * （{@link AcmUnits}）。本类在 {@link #maneuver} 与 {@link #account} 的入口把契约速度换成格/秒、出口换回格/拍，
 * 包内其它类只见格/秒；这是机动层唯一的换算点。契约接触的位置已外推到当前拍，这里不再按 lastSeenTick 二次外推。
 * 只在服务端线程调用。顶层类，勿写内部类型、匿名类与 lambda。
 */
public final class AcmManeuverBrain implements AcmManeuverHook {

	public static final int DECISION_BVR = 101;
	public static final int DECISION_SUPPORT = 200;
	public static final int DECISION_PAIR = 300;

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
	private final AcmPairDesk desk = new AcmPairDesk();
	private final AcmPairCue pairCue = new AcmPairCue();
	private long lastPurge = Long.MIN_VALUE;

	private final Map<Long, Double> turnCaps = new HashMap<Long, Double>();

	/**
	 * 安装为全局机动钩子；幂等：已装的是本类实例就原样返回（AcmPilot 每架 ACM 机首次 tick 时调用）。
	 * 关 ACM 不卸载：钩子只在 ACM 开时被 AcmBrain 询问。
	 */
	public static AcmManeuverBrain install() {
		AcmManeuverHook cur = AcmManeuvers.get();
		if (cur instanceof AcmManeuverBrain) {
			return (AcmManeuverBrain) cur;
		}
		AcmManeuverBrain b = new AcmManeuverBrain();
		AcmManeuvers.set(b);
		return b;
	}

	/** 当前已装的机动大脑，没有则 null。 */
	public static AcmManeuverBrain installed() {
		AcmManeuverHook cur = AcmManeuvers.get();
		return cur instanceof AcmManeuverBrain ? (AcmManeuverBrain) cur : null;
	}

	/** 难度档变了就丢掉缓存的性格/记忆（下拍按新档重新生成，能量账按实测速度重建）。 */
	public void setDifficultyTier(int tier) {
		int t = tier == AcmPersona.ROOKIE || tier == AcmPersona.VETERAN || tier == AcmPersona.ACE ? tier : AcmPersona.MIXED;
		if (t != difficultyTier) {
			difficultyTier = t;
			pilots.clear();
		}
	}

	/** 把能量模型峰值转弯率对齐机体 CFG_YAW_RATE（度/拍）；能量账保留。 */
	public void setMaxTurn(long shipId, double degPerTick) {
		if (!(degPerTick > 0.0) || !Double.isFinite(degPerTick)) {
			return;
		}
		Long key = Long.valueOf(shipId);
		turnCaps.put(key, Double.valueOf(degPerTick));
		AcmPilotMemory m = pilots.get(key);
		if (m != null && m.energy != null
				&& Math.abs(m.energy.rMax - AcmEnergy.boundedMaxTurn(m.energy.airframe, degPerTick)) > 1.0e-6) {
			m.energy = baseEnergy(key).withMaxTurn(degPerTick);
			if (m.state != null) {
				m.state.maxTurnDeg = m.energy.maxTurnRateDeg(m.state.speed);
			}
		}
	}

	/** 该机离开 ACM：忘掉记忆与转弯上限。 */
	public void forget(long shipId) {
		Long key = Long.valueOf(shipId);
		pilots.remove(key);
		turnCaps.remove(key);
		board.remove(shipId);
		desk.drop(shipId);
	}

	/** 该机的性格（ship id + 难度档确定性生成，或 setPersona 覆盖）。 */
	public AcmPersona persona(long shipId) {
		return memory(shipId).persona;
	}

	private AcmEnergy baseEnergy(Long key) {
		Integer af = airframes.get(key);
		return AcmEnergy.forAirframe(af == null ? AcmEnergy.FIGHTER : af.intValue());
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

	/** 该机生效的参数行（AcmGenomes：基准分配 &gt; tiers.json 难度档 &gt; null = 常量）。 */
	public AcmGenome genome(long shipId) {
		return memory(shipId).genome;
	}

	public AcmPilotMemory memory(long shipId) {
		Long key = Long.valueOf(shipId);
		AcmPilotMemory m = pilots.get(key);
		AcmGenome g = AcmGenomes.effective(shipId, difficultyTier);
		if (m != null && m.genome != g) {
			// 参数行换了（基准换边 / tiers.json 重载）：按新参数重建性格与记忆。
			pilots.remove(key);
			m = null;
		}
		if (m == null) {
			AcmPersona p = personas.get(key);
			if (p == null) {
				p = g != null ? AcmPersona.fromGenome(g, shipId, g.tier) : AcmPersona.generate(shipId, difficultyTier);
			}
			AcmEnergy en = baseEnergy(key);
			Double cap = turnCaps.get(key);
			if (en != null && cap != null) {
				en = en.withMaxTurn(cap.doubleValue());
			}
			m = new AcmPilotMemory(shipId, p, en, g);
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
		// 单位边界：契约格/拍 换成 内部格/秒。
		AcmVec vel = perSecond(self.vx, self.vy, self.vz);
		double selfSpeed = AcmUnits.toPerSecond(self.speed);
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
		syncEnergy(m, en, selfSpeed);
		double v = m.state.speed;
		AcmVec ownVel = nose.scale(v);
		double agl = self.y - self.groundY;
		AcmFlightEntry me = board.update(self.shipId, self.team, tick, pos, nose, v);
		AcmFlightRole role = board.roleOf(self.shipId, self.team, tick);
		int side = role.twoShip ? role.side : per.preferredTurnSide;
		me.weaponSolve = proposed != null && proposed.fire;
		me.inbound = threat != null && threat.present;
		pairCue.fill(self, me, role.partner, target, contacts, threat, proposed, v, agl, tick);
		AcmPairSession pair = desk.observe(pairCue, m.pairParams, en);
		boolean pairFly = pair != null && pair.flying() && (threat == null || !threat.present);

		AcmSteer steer;
		boolean pass = false;
		int bfmMode = 0;
		boolean engaged = false;
		if (threat != null && threat.present) {
			steer = fromProposed(proposed, nose, en);
			pass = true;
			AcmBfm.leaveAll(m, tick, AcmTacticExit.INBOUND);
			m.bfm.mode = 0;
		} else if (pairFly) {
			AcmBfm.leaveAll(m, tick, AcmTacticExit.TIMEOUT);
			m.bfm.mode = 0;
			m.decision = DECISION_PAIR;
			steer = desk.steer(pair, pairCue, m.pairParams, en);
			if (steer == null) {
				steer = fromProposed(proposed, nose, en);
			}
			engaged = pair.isAttacker(self.shipId);
			m.pairTicks++;
		} else if (target == null) {
			m.wvr = false;
			AcmBfm.leaveAll(m, tick, AcmTacticExit.STALE);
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
			AcmVec tVel = perSecond(target.vx, target.vy, target.vz);
			AcmVec tHead = AcmGeometry.heading(new AcmVec(target.nx, target.ny, target.nz), tVel);
			AcmVec pred = AcmBvrTactics.predict(tPos, tVel, tick, tick);
			double range = pos.distance(pred);
			double wr = AcmGenome.value(m.genome, AcmGenome.BFM_WVR_RANGE, wvrRange);
			double wx = AcmGenome.value(m.genome, AcmGenome.BFM_WVR_EXIT, wvrExitFactor);
			boolean wvr = m.wvr ? range < wr * wx : range < wr;
			m.wvr = wvr;
			AcmVec fPos = pred;
			AcmVec fVel = tVel;
			AcmVec fHead = tHead;
			long fId = target.shipId;
			long fSeen = target.lastSeenTick;
			int want;
			if (!wvr) {
				AcmBfm.leaveAll(m, tick, AcmTacticExit.TIMEOUT);
				m.bfm.mode = 0;
				want = DECISION_BVR;
			} else {
				AcmFlightEntry partner = role.partner;
				engaged = role.leader || partner == null || tick - partner.tick > AcmFlightBoard.STALE_TICKS
						|| !partner.engaged || AcmBfm.defensive(partner.bfmMode);
				if (!role.leader && partner != null && contacts != null) {
					AcmContact cover = threatToPartner(contacts, partner, tick);
					if (cover != null) {
						fVel = perSecond(cover.vx, cover.vy, cover.vz);
						fPos = AcmBvrTactics.predict(new AcmVec(cover.x, cover.y, cover.z), fVel, tick, tick);
						fHead = AcmGeometry.heading(new AcmVec(cover.nx, cover.ny, cover.nz), fVel);
						fId = cover.shipId;
						fSeen = cover.lastSeenTick;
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
					AcmTacticSense sense = senseOf(m, tick, fSeen, fId, fHead, fVel, v, agl, contacts, pos, nose,
							ownVel);
					int prevMode = m.bfm.mode;
					int desired = AcmBfm.desiredMode(rel0, v, fVel.length(), agl, en, per, m.bfm.mode,
							m.bfm.age(tick), mistake, sense, m);
					want = m.genome == null ? AcmBfm.decide(m.bfm, desired, tick)
							: AcmBfm.decide(m.bfm, desired, tick, m.genome.ticks(AcmGenome.BFM_MIN_HOLD),
									(int) m.genome.ticks(AcmGenome.BFM_CONFIRM));
					if (prevMode != m.bfm.mode && prevMode != desired) {
						AcmBfm.leaveTactic(prevMode, m, tick, AcmTacticExit.TIMEOUT);
					}
				} else {
					AcmBfm.leaveAll(m, tick, AcmTacticExit.TIMEOUT);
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
				AcmTacticSense sense = senseOf(m, tick, fSeen, fId, fHead, fVel, v, agl, contacts, pos, nose,
						ownVel);
				if (eff == AcmBfm.SCISSORS) {
					side = m.scissors.active() ? m.scissors.side : AcmScissors.pickSide(sense, pos, ownVel, fPos,
							m.scissorsParams);
					m.bfm.side = side;
				}
				steer = AcmBfm.steer(eff, pos, nose, ownVel, v, fPos, fVel, prev, rel, en, side, agl, tick, m,
						sense);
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
						tick, tick, role.side, role.twoShip, role.altOffset, self.groundY, wr, en, per);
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
		// 单位边界：内部格/秒 换回 契约格/拍。
		double speedOut = AcmUnits.toPerTick(m.state.speed);
		me.bfmMode = bfmMode;
		me.engaged = engaged;
		me.targetId = target == null ? 0L : target.shipId;
		m.label = steer.label;
		if (bfmMode == AcmBfm.HIGH_YOYO) {
			m.yoyoTicks++;
			AcmGenomes.noteTactic(self.shipId, AcmGenomes.TACTIC_YOYO);
		} else if (bfmMode == AcmBfm.LAG) {
			m.lagTicks++;
			AcmGenomes.noteTactic(self.shipId, AcmGenomes.TACTIC_LAG);
		} else if (bfmMode == AcmBfm.SCISSORS) {
			m.scissorsTicks++;
			AcmGenomes.noteTactic(self.shipId, AcmGenomes.TACTIC_SCISSORS);
		}
		boolean fire = proposed != null && proposed.fire;
		long fireTarget = proposed == null ? 0L : proposed.fireTarget;
		if (pairFly) {
			fire = desk.allowFire(pair, pairCue, proposed, m.pairParams, tick);
			if (fire && fireTarget == 0L && pair != null) {
				fireTarget = pair.targetId;
			}
		}
		int decoy = proposed == null ? 0 : proposed.decoy;
		String mode = pass && proposed != null ? proposed.mode : "acm:" + steer.label;
		return new AcmCommand(cmd.x, cmd.y, cmd.z, speedOut, fire, fireTarget, decoy, mode);
	}

	private static AcmSteer fromProposed(AcmCommand proposed, AcmVec nose, AcmEnergy en) {
		if (proposed == null) {
			return new AcmSteer(nose, en.vCorner, "hold");
		}
		AcmVec d = new AcmVec(proposed.dx, proposed.dy, proposed.dz).norm(nose);
		double ps = AcmUnits.toPerSecond(proposed.speed);
		double s = ps > 0.0 && Double.isFinite(ps) ? ps : en.vCorner;
		return new AcmSteer(d, s, proposed.mode == null ? "proposed" : proposed.mode);
	}

	/**
	 * 本拍没问钩子（防御/搜索/支援偏转/拖）时的能量记账：按 TAOV 将要转的角度（受当前转弯率上限）与爬升推进能量账，
	 * 命令速度换成能量账给出的速度。本拍钩子已经算过（lastTick == self.tick）就原样返回。
	 * 契约单位进出（格/拍），内部格/秒。
	 */
	public AcmCommand account(AcmSelf self, AcmCommand cmd) {
		if (self == null || cmd == null || !cmd.finite()) {
			return cmd;
		}
		AcmPilotMemory m = memory(self.shipId);
		AcmEnergy en = m.energy;
		if (en == null || m.lastTick == self.tick) {
			return cmd;
		}
		long tick = self.tick;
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
		AcmVec vel = perSecond(self.vx, self.vy, self.vz);
		AcmVec nose = AcmGeometry.heading(new AcmVec(self.nx, self.ny, self.nz), vel);
		if (nose == null) {
			nose = AcmVec.NORTH;
		}
		syncEnergy(m, en, AcmUnits.toPerSecond(self.speed));
		double v = m.state.speed;
		AcmVec want = new AcmVec(cmd.dx, cmd.dy, cmd.dz).norm(nose);
		AcmVec next = AcmGeometry.rotateToward(nose, en.limitPitch(want, v), en.maxTurnRateDeg(v) * dt, null);
		double turnDeg = AcmVec.angleDeg(nose, next) / dt;
		double climb = next.y * v / AcmEnergy.TICKS_PER_SECOND * dt;
		double throttle = AcmUnits.toPerSecond(cmd.speed);
		if (throttle > en.vMax) {
			throttle = en.vMax;
		}
		if (throttle < en.vStall + 6.0) {
			throttle = en.vStall + 6.0;
		}
		en.step(m.state, turnDeg, climb, dt, throttle);
		m.label = cmd.mode;
		return new AcmCommand(next.x, next.y, next.z, AcmUnits.toPerTick(m.state.speed), cmd.fire, cmd.fireTarget,
				cmd.decoy, cmd.mode);
	}

	/** 能量账初始化 / 与实测速度（格/秒）同步：偏差超过 syncTolerance 时每步拉近 syncGain。 */
	private void syncEnergy(AcmPilotMemory m, AcmEnergy en, double measured) {
		if (m.state == null) {
			m.state = new AcmEnergyState(measured >= 0.0 && Double.isFinite(measured) ? measured : 0.0);
			m.state.maxTurnDeg = en.maxTurnRateDeg(m.state.speed);
		} else if (measured >= 0.0 && Double.isFinite(measured) && Math.abs(measured - m.state.speed) > syncTolerance) {
			m.state.speed += (measured - m.state.speed) * AcmGenome.value(m.genome, AcmGenome.SYNC_GAIN, syncGain);
		}
	}

	/** 契约速度（格/拍）→ 格/秒；包内其它类（如 AcmPairCue）也只经这里换算。 */
	static AcmVec perSecond(double vx, double vy, double vz) {
		return new AcmVec(AcmUnits.toPerSecond(vx), AcmUnits.toPerSecond(vy), AcmUnits.toPerSecond(vz));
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

	private static AcmTacticSense senseOf(AcmPilotMemory m, long tick, long lastSeen, long targetId, AcmVec fHead,
										 AcmVec fVel, double ownSpeed, double agl, List<AcmContact> contacts,
										 AcmVec pos, AcmVec nose, AcmVec ownVel) {
		if (m.motion.targetId != targetId) {
			m.motion.reset(targetId);
		}
		double eHead = AcmTactics.headingDeg(fHead != null ? fHead : fVel);
		m.motion.push(tick, eHead, ownSpeed);
		long age = lastSeen == Long.MIN_VALUE ? 999L : tick - lastSeen;
		if (age < 0L) {
			age = 0L;
		}
		boolean second = secondTailing(contacts, targetId, pos, nose, ownVel, tick);
		return new AcmTacticSense(tick, age, m.motion.headingDelta(), m.motion.speedBleed(),
				AcmTactics.enemyHorizSpeed(fVel), false, second, agl, agl, m.shipId);
	}

	private static boolean secondTailing(List<AcmContact> contacts, long primaryId, AcmVec pos, AcmVec nose,
										 AcmVec ownVel, long tick) {
		if (contacts == null) {
			return false;
		}
		for (int i = 0; i < contacts.size(); i++) {
			AcmContact c = contacts.get(i);
			if (c == null || c.shipId == primaryId) {
				continue;
			}
			AcmVec cv = perSecond(c.vx, c.vy, c.vz);
			AcmVec cp = AcmBvrTactics.predict(new AcmVec(c.x, c.y, c.z), cv, tick, tick);
			AcmVec ch = AcmGeometry.heading(new AcmVec(c.nx, c.ny, c.nz), cv);
			AcmRelative rel = AcmGeometry.relative(pos, nose, ownVel, cp, cv, ch);
			if (AcmBfm.threatRear(rel) || (rel.range < 400.0 && rel.ata > 120.0 && rel.closure > 5.0)) {
				return true;
			}
		}
		return false;
	}

	private static AcmContact threatToPartner(List<AcmContact> contacts, AcmFlightEntry partner, long tick) {
		AcmContact best = null;
		double bestR = Double.MAX_VALUE;
		for (int i = 0; i < contacts.size(); i++) {
			AcmContact c = contacts.get(i);
			if (c == null) {
				continue;
			}
			AcmVec cv = perSecond(c.vx, c.vy, c.vz);
			AcmVec cp = AcmBvrTactics.predict(new AcmVec(c.x, c.y, c.z), cv, tick, tick);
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
		desk.purge(tick);
		Iterator<AcmPilotMemory> it = pilots.values().iterator();
		while (it.hasNext()) {
			AcmPilotMemory p = it.next();
			if (p.lastTick != Long.MIN_VALUE && tick - p.lastTick > AcmFlightBoard.PURGE_TICKS) {
				it.remove();
			}
		}
	}
}
