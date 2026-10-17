package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmContact;
import com.yourname.radaraddon.ai.acm.AcmSelf;
import com.yourname.radaraddon.ai.acm.AcmThreatView;
import com.yourname.radaraddon.ai.acm.AcmUnits;

import java.util.List;

/**
 * 一拍双机协同输入：只含本队编队板与合法接触，不读敌方真值。顶层类，勿写内部类型。
 */
public final class AcmPairCue {

	public long tick;
	public long selfId;
	public long mateId;
	public AcmVec selfPos = AcmVec.ZERO;
	public AcmVec matePos = AcmVec.ZERO;
	public AcmVec selfNose = AcmVec.NORTH;
	public AcmVec mateNose = AcmVec.NORTH;
	public AcmVec selfVel = AcmVec.ZERO;
	public AcmVec mateVel = AcmVec.ZERO;
	public double selfSpeed;
	public double mateSpeed;
	public double selfAgl;
	public double mateAgl;
	public long mateTick = Long.MIN_VALUE;
	public long tgtId;
	public AcmVec tgtPos = AcmVec.ZERO;
	public AcmVec tgtVel = AcmVec.ZERO;
	public AcmVec tgtHead;
	public long tgtSeen = Long.MIN_VALUE;
	public boolean identified;
	public boolean inbound;
	public boolean mateInbound;
	public boolean second;
	public boolean selfWeapon;
	public boolean mateWeapon;

	public void fill(AcmSelf self, AcmFlightEntry me, AcmFlightEntry mate, AcmContact target,
					 List<AcmContact> contacts, AcmThreatView threat, AcmCommand proposed, double v, double agl,
					 long tick) {
		this.tick = tick;
		this.selfId = self.shipId;
		this.selfPos = new AcmVec(self.x, self.y, self.z);
		this.selfNose = me == null || me.nose == null ? AcmVec.NORTH : me.nose;
		this.selfSpeed = v;
		this.selfVel = this.selfNose.scale(v);
		this.selfAgl = agl;
		this.inbound = threat != null && threat.present;
		this.selfWeapon = proposed != null && proposed.fire;
		if (mate == null) {
			this.mateId = 0L;
			this.mateTick = Long.MIN_VALUE;
			this.mateInbound = false;
			this.mateWeapon = false;
			this.mateSpeed = 0.0;
			this.mateAgl = 0.0;
		} else {
			this.mateId = mate.shipId;
			this.matePos = mate.pos;
			this.mateNose = mate.nose == null ? AcmVec.NORTH : mate.nose;
			this.mateSpeed = mate.speed;
			this.mateVel = this.mateNose.scale(mate.speed);
			this.mateAgl = mate.pos.y - (self.y - agl);
			this.mateTick = mate.tick;
			this.mateInbound = mate.inbound;
			this.mateWeapon = mate.weaponSolve;
		}
		if (target == null) {
			this.tgtId = 0L;
			this.identified = false;
			this.tgtSeen = Long.MIN_VALUE;
			this.tgtHead = null;
		} else {
			this.tgtId = target.shipId;
			this.tgtPos = new AcmVec(target.x, target.y, target.z);
			this.tgtVel = new AcmVec(AcmUnits.toPerSecond(target.vx), AcmUnits.toPerSecond(target.vy),
					AcmUnits.toPerSecond(target.vz));
			this.tgtHead = AcmGeometry.heading(new AcmVec(target.nx, target.ny, target.nz), this.tgtVel);
			this.tgtSeen = target.lastSeenTick;
			this.identified = target.visual || target.radarTrack || target.datalink;
		}
		this.second = secondThreat(contacts, this.tgtId, this.selfPos, this.selfNose, this.selfVel, tick);
	}

	public long trackAge() {
		if (tgtSeen == Long.MIN_VALUE) {
			return 999L;
		}
		long a = tick - tgtSeen;
		return a < 0L ? 0L : a;
	}

	public long mateAge() {
		if (mateId == 0L || mateTick == Long.MIN_VALUE) {
			return 999L;
		}
		long a = tick - mateTick;
		return a < 0L ? 0L : a;
	}

	private static boolean secondThreat(List<AcmContact> contacts, long primaryId, AcmVec pos, AcmVec nose,
										AcmVec ownVel, long tick) {
		if (contacts == null) {
			return false;
		}
		for (int i = 0; i < contacts.size(); i++) {
			AcmContact c = contacts.get(i);
			if (c == null || c.shipId == primaryId) {
				continue;
			}
			AcmVec cv = new AcmVec(AcmUnits.toPerSecond(c.vx), AcmUnits.toPerSecond(c.vy),
					AcmUnits.toPerSecond(c.vz));
			AcmVec cp = new AcmVec(c.x, c.y, c.z);
			AcmVec ch = AcmGeometry.heading(new AcmVec(c.nx, c.ny, c.nz), cv);
			AcmRelative rel = AcmGeometry.relative(pos, nose, ownVel, cp, cv, ch);
			if (AcmBfm.threatRear(rel) || (rel.range < 400.0 && rel.ata > 120.0 && rel.closure > 5.0)) {
				return true;
			}
		}
		return false;
	}
}
