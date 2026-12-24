package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.OwnShipGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * TC-2 rule 1 for our own CBC shells (reflection boundary for MixinAbstractBigCannonProjectile: CBC's side never
 * references radaraddon types). A shell fired from a cannon on a VS ship is stamped with that ship at the muzzle
 * ({@link #stampLaunch}); its block contacts with that ship or the ship's airframe group pass through untouched
 * ({@link #transparent}), as a TR-4 track cell does. Shells with no stamp (cannon not on a ship) are unchanged.
 */
public final class OwnShipCbcBridge {
	public static final String NAME = "com.yourname.radaraddon.munitions.OwnShipCbcBridge";

	private OwnShipCbcBridge() {}

	/** At the muzzle: the ship carrying the cannon contraption entity (contraptions on a ship live in its shipyard). */
	public static void stampLaunch(ServerLevel level, Entity cannonEntity, Entity projectile) {
		if (level == null || cannonEntity == null || projectile == null
                || !(ours(projectile) || projectile instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile)) return;
		var tag = projectile.getPersistentData();
		if (tag.getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP) != 0L) return;
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, cannonEntity.blockPosition()));
		if (id > 0L) tag.putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, id);
	}

	/** CBC contact with {@code cell}: true = own hull, let the shell through without touching the block. */
	public static boolean transparent(Entity projectile, BlockPos cell) {
		long hit = ownHullShip(projectile, cell);
		if (hit == 0L) return false;
		com.yourname.radaraddon.destruction.TerminalDiag.declined(projectile, "cbc_own_hull_pass:" + hit, projectile.position());
		return true;
	}

	/** Same test as {@link #transparent} without the diagnostic (SFX-HIT-1: no hit sound on the own hull, TK-012). */
	public static boolean isOwnHull(Entity projectile, BlockPos cell) {
		return ownHullShip(projectile, cell) != 0L;
	}

	/** The own ship id hit at {@code cell}, or 0. */
	private static long ownHullShip(Entity projectile, BlockPos cell) {
		if (projectile == null || cell == null || !(projectile.level() instanceof ServerLevel level) || !ours(projectile)) return 0L;
		long launch = projectile.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
		if (launch == 0L) return 0L;
		long hit = VsPhysics.shipId(VsPhysics.shipAt(level, cell));
		if (!OwnShipGuard.ownHull(hit, launch, 0L, BreadMissileVsSafety.launchGroup(level, launch))) return 0L;
		return hit;
	}

	private static boolean ours(Entity e) {
		return "radaraddon".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace());
	}
}
