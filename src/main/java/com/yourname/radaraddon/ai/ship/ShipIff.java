package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The world's facts behind a player-placed core's friend-or-foe rule (SH-3, ShipIffRule): the hull's and the other's IFF codes
 * (IffRegistry), the owner's own vehicle (CampaignPlayerShip), sister cores (ShipCores.ownerOf), the campaign's units (CampaignRuntime),
 * TAOV AI hulls and their teams (AiInfoName, TaovAllyIff), and who fired on this hull (ShipAttackLog). Server thread. Top-level class.
 */
public final class ShipIff {
	/** Fire-line clearance round a protected hull (m), and how far past the aim point the line is checked (as CampaignGepardGun). */
	static final double LINE_CLEAR = 10.0, LINE_PAST = 60.0;

	private ShipIff() {
	}

	public static ShipIffVerdict judgeShip(ServerLevel l, long sid, UUID owner, boolean engageUnset, long other) {
		if (other <= 0) return ShipIffVerdict.NEUTRAL;
		ShipIffFacts f = new ShipIffFacts();
		f.self = other == sid;
		f.engageUnset = engageUnset;
		f.ownCode = IffRegistry.get(l, sid);
		f.otherCode = IffRegistry.get(l, other);
		if (owner != null) {
			ServerPlayer op = l.getServer() == null ? null : l.getServer().getPlayerList().getPlayer(owner);
			f.owner = op != null && CampaignPlayerShip.of(op) == other;
			UUID sister = ShipCores.ownerOf(l, other);
			f.sisterCore = sister != null && sister.equals(owner);
		}
		CampaignUnit u = CampaignRuntime.unit(l, other);
		f.campaignUnit = u != null && u.alive();
		Object ship = VsPhysics.shipById(l, other);
		// PL-014 R6: a player-summoned support aircraft is judged as a player's vehicle (IFF codes), not as TAOV AI.
		f.taovAi = ship != null && !AiInfoName.of(ship).isEmpty() && !com.yourname.radaraddon.radionet.AirSupportHulls.contains(other);
		f.taovAlly = f.taovAi && (TaovAllyIff.isSameTeamOrAlly(l, sid, other) || TaovAllyIff.isPlayerSideAi(l, other));
		f.attacker = ShipAttackLog.attackedBy(sid, other, l.getGameTime());
		return ShipIffRule.judge(f);
	}

	public static ShipIffVerdict judgePlayer(ServerLevel l, long sid, UUID owner, boolean engageUnset, ServerPlayer p) {
		if (p == null) return ShipIffVerdict.NEUTRAL;
		ShipIffFacts f = new ShipIffFacts();
		f.person = true;
		f.engageUnset = engageUnset;
		f.owner = owner != null && owner.equals(p.getUUID());
		f.exempt = p.isSpectator() || com.yourname.radaraddon.campaign.FilmMode.hidden(p) || !p.isAlive() || FarCoordEntityGuard.isForgeFakePlayer(p);
		f.ownCode = IffRegistry.get(l, sid);
		long aboard = CampaignPlayerShip.of(p);
		f.otherCode = aboard > 0 ? IffRegistry.get(l, aboard) : 0;
		return ShipIffRule.judge(f);
	}

	/**
	 * A hull the owner's rule does not call HOSTILE (a friend, or an unknown) sits near the line from the muzzle to the aim point (the
	 * target excepted): hold fire. Same geometry as CampaignGepardGun.friendlyInLine.
	 */
	public static boolean friendInLine(ServerLevel l, long sid, UUID owner, boolean engageUnset, Vec3 muzzle, Vec3 aim, long target) {
		Vec3 d = aim.subtract(muzzle);
		double len = d.length();
		if (len < 1.0e-3) return false;
		Vec3 u = d.scale(1.0 / len);
		for (VsShipCache.CachedShip s : VsShipCache.queryAround(l, muzzle, len + LINE_PAST, Double.NEGATIVE_INFINITY)) {
			if (s.id() == target || s.id() == sid || s.pos() == null) continue;
			Vec3 r = s.pos().subtract(muzzle);
			double along = r.dot(u);
			if (along < 2.0 || along > len + LINE_PAST) continue;
			double radius = .5 * Math.sqrt(s.dx() * s.dx() + s.dy() * s.dy() + s.dz() * s.dz()) + LINE_CLEAR;
			if (r.subtract(u.scale(along)).lengthSqr() >= radius * radius) continue;
			if (judgeShip(l, sid, owner, engageUnset, s.id()) != ShipIffVerdict.HOSTILE) return true;
		}
		return false;
	}
}
