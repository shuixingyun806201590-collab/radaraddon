package com.yourname.radaraddon.sfx.hit;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoType;

/**
 * SFX-HIT-1 entry points for the CBC mixins (they find this class by name through the mod's class loader and call these
 * static methods with plain Object parameters; external mixins do not link our classes). Server side only.
 * Card 3.2-1 / 3.2-3.
 */
public final class HitSfxBridge {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("radaraddon");
	private static boolean failed;

	private HitSfxBridge() {}

	/** Before the call: empties the tag slot (anything written during the call belongs to this hit). */
	public static void begin(Object projectile) {
		HitSfxCallTag.clear();
	}

	/**
	 * After CBC's (or an override's) calculateBlockPenetration returned its final result.
	 * @param outcome   {@code KinematicOutcome#name()}
	 * @param before    block state read before the call (loaded chunks only; null if not loaded)
	 */
	public static void cbcBlock(Object projectile, Object state, Object hitResult, String outcome, Object before) {
		if (failed) return;
		try {
			if (!(projectile instanceof Entity e) || !(e.level() instanceof ServerLevel level) || !(hitResult instanceof BlockHitResult hit)) {
				HitSfxCallTag.clear();
				return;
			}
			BlockState s = state instanceof BlockState bs ? bs : null;
			BlockPos pos = hit.getBlockPos();
			// tracks / wheels have their own hit sounds (TrackDamageFx); the own hull is passed silently (TK-012)
			if (com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(s) || com.yourname.radaraddon.vehicle.wheel.WheelArmor.isWheelBlock(s)
					|| com.yourname.radaraddon.munitions.OwnShipCbcBridge.isOwnHull(e, pos)) {
				HitSfxCallTag.clear();
				return;
			}
			HitSfxMaterial material = HitSfxProbe.material(s);
			HitSfxOutcome o = HitSfxOutcome.of(outcome);
			if (e instanceof AbstractAutocannonProjectile) {
				// N1: the penetration inference is for kinetic autocannon rounds only (see HitSfxRules.autocannonOutcome)
				boolean kinetic = e instanceof rbasamoyai.createbigcannons.munitions.autocannon.ap_round.APAutocannonProjectile
						|| e instanceof rbasamoyai.createbigcannons.munitions.autocannon.bullet.MachineGunProjectile;
				BlockState b = before instanceof BlockState bs ? bs : null;
				boolean nowAir = level.isLoaded(pos) && level.getBlockState(pos).isAir();
				o = HitSfxRules.autocannonOutcome(o, kinetic, b != null && !b.isAir(), nowAir);
			}
			// The face itself can lie outside the storage cell. Resolve the actual struck block before
			// reducing non-metal surfaces to a generic hit, or a thin aircraft skin loses its result.
			int domain = HitSfxRules.NONE;
			if (com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) && level.isLoaded(pos)) {
				long target = com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, pos));
				domain = HitSfxService.vehicleDomain(level, target, material);
			}
			HitSfxKind kind = HitSfxCallTag.take(o, HitSfxRules.armor(domain) ? HitSfxMaterial.STEEL : material);
			if (kind == null) return;
			// VFX-HIT-1: still the incoming velocity here (CBC applies the bounce after this call, :315-322); the face normal is
			// in the hit's own frame (shipyard on a ship) and the service turns it into a world vector
			HitSfxService.report(level, hit.getLocation(), kind, material, caliber(e), HitSfxEvent.tag(HitSfxEvent.ORIGIN_GENERIC, domain), e.getDeltaMovement().length(), e,
					e.getDeltaMovement(), Vec3.atLowerCornerOf(hit.getDirection().getNormal()));
		} catch (RuntimeException ex) {
			fail(ex);
		}
	}

	/** Water entry (onImpactFluid RETURN, server). The only water-entry sound source (card 3.2-3, M2); lava etc. -> nothing. */
	public static void cbcFluid(Object projectile, Object fluidState, Object at, boolean bounced) {
		if (failed) return;
		try {
			if (HitSfxService.LOG) LOGGER.info("[HITSFX] fluid entry {} fluid={} bounced={}", projectile, fluidState, bounced);
			if (!(projectile instanceof Entity e) || !(e.level() instanceof ServerLevel level) || !(at instanceof Vec3 p)) return;
			if (!(fluidState instanceof FluidState f) || !f.is(FluidTags.WATER)) return;
			HitSfxService.report(level, p, HitSfxKind.SURFACE, HitSfxMaterial.WATER, caliber(e), HitSfxEvent.ORIGIN_GENERIC,
					e.getDeltaMovement().length(), e, e.getDeltaMovement(), new Vec3(0, 1, 0));
		} catch (RuntimeException ex) {
			fail(ex);
		}
	}

	public static HitSfxCaliber caliber(Entity e) {
		if (e instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile) {
			return HitSfxCaliber.SMALL;   // GRP-1: the grapple hook strikes with a small thunk (user 11-18: whaling gun, quiet)
		}
		if (e instanceof AbstractAutocannonProjectile ac) {
			return HitSfxRules.cbcCaliber(false, ac.getAutocannonRoundType() == AutocannonAmmoType.MACHINE_GUN);
		}
		return HitSfxCaliber.LARGE;   // big cannon shells, our naval / nuke / pod rounds, CBCMS torpedoes and other AbstractCannonProjectile
	}

	private static void fail(RuntimeException ex) {
		failed = true;
		HitSfxCallTag.clear();
		LOGGER.warn("[HITSFX] CBC hit sound bridge failed; CBC hit sounds from radaraddon are off until restart", ex);
	}
}
