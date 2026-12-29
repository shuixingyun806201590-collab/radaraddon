package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * The stronghold's ace (user 10-25 "做一个王牌机，会做特别帅的机动和攻击，学习皇牌空战"; chose: final-wave boss, all four figure sets,
 * twice the hit points): one named FV-80 comes in at the start of the final wave, outside the slots, with twice a fighter's hit points
 * and three times its bounty. Normal flying stays with the fighter AI; the figures are AcePilot's. Top-level class.
 */
public final class CampaignAce {
	private CampaignAce() {}

	/** The user's ace blueprint (default-FV-80.nbt, bundled; checked 10-25: fuselage along Z, nose +Z, gun linked to its magazine). */
	static final String BLUEPRINT = "default:" + AcePilot.BLUEPRINT_NAME;
	static final String CALLSIGN = "赤蝎";
	static final int HP_MULT = 2, REWARD_MULT = 3;

	/** Final wave of a stronghold: send the ace once (CampaignFront.siege). */
	static void site(ServerLevel l, CampaignSavedData d, CampaignSite s, List<ServerPlayer> in) {
		if (in.isEmpty() || s.wave < CampaignSiege.WAVES || s.aceWave == s.wave) return;
		CampaignNode from = CampaignFront.owner(d, s);
		if (from == null || CampaignRuntime.room(d, CampaignKind.FIGHTER) <= 0
				|| !d.air.fighterPermitted(l, d, null, in.get(0))) return;
		CampaignUnit u = CampaignRuntime.newUnit(d, from, CampaignKind.FIGHTER, CampaignFront.entry(l, s).add(0, 220, 0));
		u.blueprint = BLUEPRINT;
		u.ace = true;
		u.hp = CampaignKind.FIGHTER.hp * HP_MULT;
		u.skill = 1;
		CampaignFront.aim(d, u, s, in.get(0).getUUID(), "REINFORCE");
		s.aceWave = s.wave;
		d.setDirty();
		// CZ-3: no bearing until the hull is real (CampaignHerald announces it from there; a correction if it never comes).
		CampaignHerald.expect(l, d, s, u, CampaignHerald.ACE, "§4[战役] 警报：敌方王牌「" + CALLSIGN + "」正在接近据点 #" + s.id
				+ " 空域，出现后报告方位。击落它可获得 " + REWARD_MULT + " 倍奖励。");
		RadarAddonMod.LOGGER.info("Campaign ace {} sent to site {} ({})", u.id, s.id, u.blueprint);
	}

	/** Shot down: one line for everyone (CampaignRewards.destroyed). */
	static void downed(ServerLevel l, CampaignUnit u) {
		if (l != null) l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§6[战役] 王牌「" + CALLSIGN + "」被击落！"), false);
	}

	/** Every tick for a live campaign ace hull (CampaignBodies.update): AcePilot flies the figures; the unit follows the posed hull. */
	static void tick(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
		boolean mayFly = u.alive() && !u.shell && !CampaignWreck.falling(u);
		Object foe = mayFly ? VsPhysics.shipById(l, CampaignBodies.focus(l, u.shipId)) : null;
		if (foe == null && mayFly && u.air == null) foe = AcePilot.nearestFoe(l, u.pos, u.shipId); // no ship in focus: a player on foot or in an entity vehicle
		AceManeuver m = AcePilot.tick(l, u.shipId, ship, foe, mayFly);
		if (m != null) {
			u.pos = m.pos;
			u.vel = m.vel;
		}
	}
}
