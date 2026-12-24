package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.tac.GroundMode;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPicture;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.ai.ground.tac.GroundSightBudget;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.ai.ground.tac.GroundTactician;
import net.minecraft.server.level.ServerLevel;

/**
 * GV-4 游戏侧：一辆战役 AI 坦克的感知 + 战术 + 导航 + 火控接线（PL-007 L5/L6 的游戏侧；GV-5 按船号创建、每拍调 {@link #tick}、读档后重建）。
 * 每拍顺序：{@code GroundNavLink.feed} → 画面（本车状态、排、受损）→ {@link GroundTactician#tick}（感知 5 Hz、战术 5 Hz、火控每拍）→
 * {@link GroundTacNav#drive}（导航一拍 → 限速 / 转向 → 驾驶员）。火控：{@code GroundGunRegistry.external(船号, true)} 后由本单位瞄准开火，
 * 注册表只 tick。排：{@link GroundPlatoon} 由 GV-5 持有并在各车 tick 前 {@code update}；本单位交战时把自己标成 {@code detached}。
 * 顶层类，无 lambda，无静态状态。
 */
public final class GroundTacUnit {
	public final long shipId;
	public final GroundNavPilot pilot;
	public final GroundTactician tac;
	public final GroundTacNav nav;
	public final GroundTacGun gun;
	/** GV-15: the IFV's heavy RCWS (null = the CBC turret above); when set it is the gun the tactician lays and fires. */
	public final GroundRcwsGun rcws;
	public final GroundTacDrivable drivable;
	public final GroundPicture picture = new GroundPicture();
	/** GV-11: health / hits / smoke / track repair of this hull. */
	public final GroundTacCrew crew;
	/** Installed HMG / green station / UR77 plus automatic tank APS, beside the existing main gun and coax. */
	public final com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryWeapons secondary;
	private GroundOpticalSight smokeSight;
	private final GroundNavState navState = new GroundNavState();
    private boolean driverOnly;

    /** This layer owns navigation only. Its counters do not describe the separate vehicle controller. */
    public boolean driverOnly() {
        return driverOnly;
    }

    public static GroundTacUnit driver(long sid, int id, GroundNavPilot pilot, GroundTacRules rules, GroundNavBudget budget) {
        GroundTacUnit unit = new GroundTacUnit(sid,id,pilot,rules,null,null,budget);
        unit.driverOnly = true;
        return unit;
    }
	/**
	 * Set by GV-5 from the TR-4 track hook ({@code TrackRowWatch}: a belt broken / thrown, a sprocket shot away). GV-5: no longer inferred
	 * from a navigation that failed on stuck events — a stuck but healthy tank re-plans instead of fighting where it stands.
	 */
	public boolean immobile;
	public int zone;
	/** Platoon slot (0 = leader / alone) and the follower index in the GroundPlatoon (rank − 1). */
	public int rank;
	public long lastTick = Long.MIN_VALUE;
	/** GV-21 P4 telemetry: the campaign unit's contact id (log lines name it), and the last mode / rounds / hit the telemetry saw. */
	public String label = "";
	public com.yourname.radaraddon.ai.ground.tac.GroundMode telMode;
	public long telShots, telHit = Long.MIN_VALUE;

	/**
	 * @param gunEntry the turret of this ship ({@code GroundGunRegistry.get / attach}); null = no turret (sense + movement only)
	 */
	/** @param navBudget the server-wide GV-2 budget (firing-position candidates build their map chunk inside it) */
	public GroundTacUnit(long shipId, int tacId, GroundNavPilot pilot, GroundTacRules rules, GroundGunEntry gunEntry, GroundNavBudget navBudget) {
		this(shipId, tacId, pilot, rules, gunEntry, null, navBudget);
	}

	/** GV-15: an IFV — its heavy RCWS instead of a CBC turret. */
	public GroundTacUnit(long shipId, int tacId, GroundNavPilot pilot, GroundTacRules rules, GroundRcwsGun rcws, GroundNavBudget navBudget) {
		this(shipId, tacId, pilot, rules, null, rcws, navBudget);
	}

	private GroundTacUnit(long shipId, int tacId, GroundNavPilot pilot, GroundTacRules rules, GroundGunEntry gunEntry, GroundRcwsGun rcws,
			GroundNavBudget navBudget) {
		this.shipId = shipId;
		this.rcws = rcws;
		this.pilot = pilot;
		this.tac = new GroundTactician(tacId, rules);
		this.nav = new GroundTacNav(shipId, pilot);
		this.gun = new GroundTacGun(gunEntry == null ? null : gunEntry.gunnery(), shipId);
		this.drivable = new GroundTacDrivable(pilot.map, pilot.rules, navBudget);
		this.crew = new GroundTacCrew(shipId);
		this.secondary = new com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryWeapons(shipId);
		if (gunEntry != null) GroundGunRegistry.external(shipId, true);
	}

	public void home(double x, double z) {
		picture.homeX = x;
		picture.homeZ = z;
	}

	/** March along the road graph to (x, z); NaN = patrol round home. */
	public void march(double x, double z) {
		picture.marchX = x;
		picture.marchZ = z;
	}

	/** True while the tactical layer fights (a follower is then detached from the formation). */
	public boolean fighting() {
		GroundMode m = tac.memory.mode;
		return m == GroundMode.ENGAGE || m == GroundMode.SCOOT || m == GroundMode.FLANK || m == GroundMode.CLOSE || m == GroundMode.HOLD || m == GroundMode.SEARCH
				|| m == GroundMode.REPAIR || m == GroundMode.BREAK;
	}

	/**
	 * One server tick (main thread).
	 * @param contacts   dynamic obstacles for the nav (friends with reservations), {@code nContacts} of them
	 * @param obs        this tick's targets ({@link GroundTacSense#gather}), {@code nObs} of them
	 * @param roads      the zone's road graph (null = none)
	 * @param net        platoon share (null when alone); {@code member} = this unit's index in it
	 * @param platoon    the GV-2 platoon (null when alone / leader); the unit flags itself detached while fighting
	 * @return false when the ship has no driver state yet (nothing done this tick)
	 */
	public boolean tick(ServerLevel level, long gameTime, GroundContact[] contacts, int nContacts, GroundNavBudget navBudget, GroundSightBudget sightBudget,
			GroundTacSight sight, GroundObs[] obs, int nObs, GroundRoadGraph roads, GroundPlatoonNet net, int member, GroundPlatoon platoon, GroundTacUnit[] mates, int nMates) {
		if (lastTick == gameTime) return true;
		lastTick = gameTime;
		gun.level = level;   // GV-21: the coax fires into this level
		if (!GroundNavLink.feed(shipId, navState)) return false;
		GroundPicture p = picture;
		p.t = gameTime;
        GroundCrewHit hit = driverOnly ? null : GroundCrewHits.get(shipId);
        p.attacker = hit == null ? 0 : hit.attacker(gameTime);
		p.x = navState.x;
		p.y = navState.y;
		p.z = navState.z;
		p.heading = navState.heading;
		p.speed = navState.speed;
		p.immobile = immobile;
		p.rank = rank;
		p.mates = 0;
		p.matesEngaged = 0;
		for (int i = 0; i < nMates && p.mates < 4; i++) {
			GroundTacUnit u = mates[i];
			if (u == null || u == this) continue;
			p.mateX[p.mates] = u.picture.x;
			p.mateZ[p.mates] = u.picture.z;
			p.mates++;
			if (u.fighting()) p.matesEngaged++;
			if (u.rank == 0) {
				p.leaderX = u.picture.x;
				p.leaderZ = u.picture.z;
			}
		}
		if (rank == 0) {
			p.leaderX = p.x;
			p.leaderZ = p.z;
		}
		// GV-11: the sight sees through terrain as before and is blocked by the mod's optical smoke field; the crew reads health / hits
		if (smokeSight == null || smokeSight.base != sight) smokeSight = new GroundOpticalSight(level, sight);
		crew.update(level, sight, tac.rules, p.x, p.y, p.z, p.heading, gameTime);
		if (driverOnly) {
            tac.tick(p, obs, 0, smokeSight, sightBudget, drivable, roads, null, member, GroundTacNoGun.INSTANCE, nav, crew);
        } else if (rcws != null) {
			rcws.hullHeading = p.heading;
			tac.tick(p, obs, nObs, smokeSight, sightBudget, drivable, roads, net, member, rcws, nav, crew);
		} else if (gun.gunnery == null) {
			tac.tick(p, obs, nObs, smokeSight, sightBudget, drivable, roads, net, member, GroundTacNoGun.INSTANCE, nav, crew);
		} else {
			tac.tick(p, obs, nObs, smokeSight, sightBudget, drivable, roads, net, member, gun, nav, crew);
		}
		if (!driverOnly && rcws == null) secondary.tick(level, gameTime, tac, p, obs, nObs);
		if (platoon != null && rank > 0 && rank - 1 < platoon.detached.length) platoon.detached[rank - 1] = fighting();
		if (!nav.giveSpace(navState, contacts, nContacts, obs, nObs, navBudget, gameTime, immobile))
			nav.drive(navState, contacts, nContacts, navBudget, gameTime, tac.memory.mode == GroundMode.MARCH);
		GroundTacTelemetry.sample(this, gameTime);   // GV-21 P4
		return true;
	}

	/** One line for /radar_ai ground status (GV-5 command). */
	public String status() {
        if (driverOnly) return "船 " + shipId + " 近卫履带车 · 导航 " + pilot.mode + " " + tac.order.why;
		if (rcws != null) {
			return "船 " + shipId + " 步战车 " + tac.memory.mode.label + " " + tac.order.why + " 目标 " + tac.memory.targetId + " 机炮弹 " + rcws.ammo() + " 导弹 "
					+ rcws.missiles() + "（已发 " + tac.missiles + "）武器站 " + rcws.blockReason() + " 导航 " + pilot.mode + " " + crew.status()
					+ String.format(java.util.Locale.ROOT, " %.3f ms/拍", tac.msPerTick());
		}
		return "船 " + shipId + " " + tac.memory.mode.label + " " + tac.order.why + " 目标 " + tac.memory.targetId + " 弹 " + gun.ammo() + " 炮 " + gun.blockReason()
				+ " 导航 " + pilot.mode + " " + crew.status() + " " + secondary.status() + " " + String.format(java.util.Locale.ROOT, "%.3f ms/拍", tac.msPerTick());
	}
}
