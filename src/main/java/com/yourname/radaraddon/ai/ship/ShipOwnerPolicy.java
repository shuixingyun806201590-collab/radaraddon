package com.yourname.radaraddon.ai.ship;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A player-placed core's targets (SH-3): the owner's friend-or-foe rule (ShipIff / ShipIffRule) with the core's switches, which the pilot
 * copies from the core block entity every tick ({@link #roe}, {@link #engageUnset}); fire only as the rules of engagement allow
 * (FREE; RETURN_FIRE once fired upon, ShipAttackLog). Top-level class.
 */
public final class ShipOwnerPolicy implements ShipTargetPolicy {
	public final UUID owner;
	public ShipRoe roe = ShipRoe.FREE;
	public boolean engageUnset;

	public ShipOwnerPolicy(UUID owner) {
		this.owner = owner;
	}

	@Override
	public boolean legalShip(ServerLevel l, long sid, long target) {
		return ShipIff.judgeShip(l, sid, owner, engageUnset, target) == ShipIffVerdict.HOSTILE;
	}

	@Override
	public boolean legalPlayer(ServerLevel l, long sid, ServerPlayer p) {
		return ShipIff.judgePlayer(l, sid, owner, engageUnset, p) == ShipIffVerdict.HOSTILE;
	}

	@Override
	public boolean friendInLine(ServerLevel l, long sid, Vec3 muzzle, Vec3 aim, long target) {
		return ShipIff.friendInLine(l, sid, owner, engageUnset, muzzle, aim, target);
	}

	@Override
	public boolean mayFire(ServerLevel l, long sid) {
		return ShipIffRule.mayFire(roe, ShipAttackLog.attacked(sid, l.getGameTime()));
	}
}
