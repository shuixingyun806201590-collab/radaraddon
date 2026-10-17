package com.yourname.radaraddon.ai.acm;

/**
 * 模块 1+3：水平速度对威胁方位保持 80–100°，并行请求合一干扰物（TYPE_BOTH）。
 * 不改导引头、不强制失锁。顶层类，勿写内部类型。
 */
public final class AcmBeamHold {

	public static final int PHASE_IDLE = 0;
	public static final int PHASE_TURN = 1;
	public static final int PHASE_HOLD = 2;

	private int phase = PHASE_IDLE;
	private long cycleStart = Long.MIN_VALUE;
	private long sideLockUntil = Long.MIN_VALUE;
	private int sideSign;
	private long lastAimTick = Long.MIN_VALUE;
	private double aimX = 1.0;
	private double aimZ = 0.0;
	private double cycleY = Double.NaN;
	private int holdTicks;
	private boolean wasWide;
	private boolean burstLive;
	private int burstReleased;
	private long burstStart = Long.MIN_VALUE;
	private long roundCoolUntil = Long.MIN_VALUE;
	private long lastReleased = Long.MIN_VALUE;
	private boolean pendingRelease;
	private int burstMax = 4;
	private long roundCool = 80L;
	private int lastLoggedPhase = -1;

	public void reset() {
		phase = PHASE_IDLE;
		cycleStart = Long.MIN_VALUE;
		sideLockUntil = Long.MIN_VALUE;
		sideSign = 0;
		lastAimTick = Long.MIN_VALUE;
		aimX = 1.0;
		aimZ = 0.0;
		cycleY = Double.NaN;
		holdTicks = 0;
		wasWide = false;
		burstLive = false;
		burstReleased = 0;
		burstStart = Long.MIN_VALUE;
		roundCoolUntil = Long.MIN_VALUE;
		lastReleased = Long.MIN_VALUE;
		pendingRelease = false;
		burstMax = 4;
		roundCool = 80L;
		lastLoggedPhase = -1;
	}

	public int phase() {
		return phase;
	}

	public int holdTicks() {
		return holdTicks;
	}

	public int sideSign() {
		return sideSign;
	}

	public int burstReleased() {
		return burstReleased;
	}

	public boolean burstLive() {
		return burstLive;
	}

	public boolean phaseChanged() {
		return lastLoggedPhase != phase;
	}

	public void markLogged() {
		lastLoggedPhase = phase;
	}

	public static String phaseName(int p) {
		if (p == PHASE_HOLD) {
			return "hold";
		}
		if (p == PHASE_TURN) {
			return "turn";
		}
		return "idle";
	}

	/**
	 * 脑在命令真正带出 decoy 后调用。间隔未到或预算拒绝时不要调，失败请求不算已释放。
	 */
	public void markReleased(long now) {
		if (!pendingRelease) {
			return;
		}
		pendingRelease = false;
		lastReleased = now;
		burstReleased++;
		if (burstReleased >= burstMax) {
			burstLive = false;
			roundCoolUntil = now + roundCool;
		}
	}

	public static boolean canEnter(AcmThreatView v, AcmBeamHoldParams p) {
		if (v == null || !v.present) {
			return false;
		}
		if (p == null) {
			p = new AcmBeamHoldParams();
		}
		if (!Double.isFinite(v.range)) {
			return true;
		}
		if (v.range <= p.enterRange) {
			return true;
		}
		return Double.isFinite(v.timeToGo) && v.timeToGo <= p.enterTtgTicks;
	}

	public static double velThreatDeg(AcmSelf self, double bx, double bz) {
		double[] v = horizVel(self);
		double[] t = AcmGeo.horiz(bx, bz);
		double dot = AcmGeo.clamp(v[0] * t[0] + v[2] * t[2], -1.0, 1.0);
		return Math.toDegrees(Math.acos(dot));
	}

	public AcmDefenseChoice step(AcmSelf self, AcmThreatView v, int missileKind, int decoyPolicy,
			AcmBeamHoldParams p) {
		if (p == null) {
			p = new AcmBeamHoldParams();
		}
		if (self == null || v == null || !v.present) {
			reset();
			double nx = self == null ? 1.0 : self.nx;
			double ny = self == null ? 0.0 : self.ny;
			double nz = self == null ? 0.0 : self.nz;
			return new AcmDefenseChoice(AcmDefense.M39, nx, ny, nz, AcmDefense.SPEED_MAX, AcmCommand.DECOY_NONE);
		}
		pendingRelease = false;
		burstMax = p.decoyBurst;
		roundCool = p.decoyRoundCool;
		double bx;
		double bz;
		if (v.hasBearing()) {
			bx = v.bearingX;
			bz = v.bearingZ;
		} else {
			bx = self.nx;
			bz = self.nz;
		}
		if (Math.hypot(bx, bz) < 1.0e-6) {
			bx = self.nx;
			bz = self.nz;
		}
		if (!canEnter(v, p)) {
			phase = PHASE_IDLE;
			double[] h = horizVel(self);
			return leveled(self, h[0], h[2], p, AcmCommand.DECOY_NONE);
		}
		long now = self.tick;
		if (cycleStart == Long.MIN_VALUE) {
			beginCycle(self, bx, bz, p, now);
		}
		long age = now - cycleStart;
		if (age >= p.cycleTicks || (phase == PHASE_HOLD && holdTicks >= p.holdTicks)) {
			beginCycle(self, bx, bz, p, now);
			age = 0L;
		}
		lockSide(self, bx, bz, p, now);
		updateBeamAim(self, bx, bz, p, now);
		double ang = velThreatDeg(self, bx, bz);
		boolean inWin = ang >= p.windowMinDeg && ang <= p.windowMaxDeg;
		boolean inWide = ang >= p.wideMinDeg && ang <= p.wideMaxDeg;
		boolean floor = (self.y - self.groundY) < p.floorAgl || self.speed < p.vStallPerTick;
		if (floor) {
			phase = PHASE_TURN;
		} else if (inWin) {
			phase = PHASE_HOLD;
			holdTicks++;
		} else {
			phase = PHASE_TURN;
		}
		boolean allow = decoyPolicy != AcmCommand.DECOY_NONE && missileKind != AcmKinds.IR;
		int decoy = nextDecoy(now, age, inWide, inWin, allow, p);
		wasWide = inWide;
		return leveled(self, aimX, aimZ, p, decoy);
	}

	private void beginCycle(AcmSelf self, double bx, double bz, AcmBeamHoldParams p, long now) {
		cycleStart = now;
		cycleY = self.y;
		holdTicks = 0;
		phase = PHASE_TURN;
		lastAimTick = Long.MIN_VALUE;
		if (now >= sideLockUntil) {
			sideSign = 0;
		}
		lockSide(self, bx, bz, p, now);
	}

	private void lockSide(AcmSelf self, double bx, double bz, AcmBeamHoldParams p, long now) {
		double[] vel = horizVel(self);
		int want = pickSide(bx, bz, vel[0], vel[2]);
		if (sideSign == 0 || now >= sideLockUntil) {
			sideSign = want;
			sideLockUntil = now + p.sideLockTicks;
		}
	}

	private static int pickSide(double bx, double bz, double hx, double hz) {
		double[] p1 = AcmGeo.horiz(-bz, bx);
		double[] p2 = AcmGeo.horiz(bz, -bx);
		double d1 = p1[0] * hx + p1[2] * hz;
		double d2 = p2[0] * hx + p2[2] * hz;
		return d1 >= d2 ? 1 : -1;
	}

	private void updateBeamAim(AcmSelf self, double bx, double bz, AcmBeamHoldParams p, long now) {
		if (lastAimTick != Long.MIN_VALUE && now - lastAimTick < p.aimUpdateTicks) {
			return;
		}
		lastAimTick = now;
		double[] side;
		if (sideSign >= 0) {
			side = AcmGeo.horiz(-bz, bx);
		} else {
			side = AcmGeo.horiz(bz, -bx);
		}
		aimX = side[0];
		aimZ = side[2];
	}

	private int nextDecoy(long now, long age, boolean inWide, boolean inWin, boolean allow,
			AcmBeamHoldParams p) {
		if (!allow) {
			return AcmCommand.DECOY_NONE;
		}
		boolean start = false;
		if (!burstLive && now >= roundCoolUntil) {
			if (inWide && !wasWide) {
				start = true;
			} else if (age >= p.decoyTurnWait && !inWin) {
				start = true;
			}
		}
		if (start) {
			burstLive = true;
			burstReleased = 0;
			burstStart = now;
			lastReleased = Long.MIN_VALUE;
		}
		if (!burstLive || burstReleased >= p.decoyBurst) {
			return AcmCommand.DECOY_NONE;
		}
		if (lastReleased != Long.MIN_VALUE && now - lastReleased < p.decoyGap) {
			return AcmCommand.DECOY_NONE;
		}
		pendingRelease = true;
		return AcmCommand.DECOY_BOTH;
	}

	private AcmDefenseChoice leveled(AcmSelf self, double hx, double hz, AcmBeamHoldParams p, int decoy) {
		double wantY = Double.isFinite(cycleY) ? cycleY : self.y;
		if (self.y > wantY + p.altBand) {
			wantY = self.y - p.altBand;
		} else if (self.y < wantY - p.altBand) {
			wantY = self.y + p.altBand;
		}
		wantY = Math.max(wantY, self.groundY + p.floorAgl);
		double tan = Math.tan(Math.toRadians(p.fpaDeg));
		double dy = AcmGeo.slopeTo(self.y, wantY, 80.0, -tan, tan);
		if ((self.y - self.groundY) < p.floorAgl) {
			dy = Math.max(dy, 0.15);
		}
		double[] d = AcmGeo.withSlope(hx, hz, dy);
		return new AcmDefenseChoice(AcmDefense.M39, d[0], d[1], d[2], AcmDefense.SPEED_MAX, decoy);
	}

	private static double[] horizVel(AcmSelf self) {
		if (Math.hypot(self.vx, self.vz) > 1.0e-6) {
			return AcmGeo.horiz(self.vx, self.vz);
		}
		return AcmGeo.horiz(self.nx, self.nz);
	}
}
