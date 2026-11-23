package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.sfx.hit.HitSfxEvent;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitSfxProbe;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * BREAD-HMG-2 card 3.3 (tier B, server side): the bread hit sound plus the shared impact sound / visuals (SFX-HIT / VFX-HIT, by
 * material), written like {@code SoldierFire.hitSfx} / {@code flyby}. No vanilla EXPLOSION puff in tier B (it doubles the sparks).
 */
public final class BreadHmgBulletFx {
	private BreadHmgBulletFx() {}

	/** {@code world} / {@code yard}: the hit point in world space and in the frame of {@code pos} (shipyard on a ship, else the same). */
	public static void hitBlock(ServerLevel level, BlockPos pos, BlockState state, Vec3 world, Vec3 yard, Vec3 dir, double speed, Entity round) {
		hitSound(level, world);
		HitSfxMaterial m = HitSfxProbe.material(level, pos, state);
		if (m == null) return;
		HitSfxService.report(level, yard, m == HitSfxMaterial.STEEL ? HitSfxKind.NONPEN : HitSfxKind.SURFACE, m, HitSfxCaliber.SMALL,
				HitSfxEvent.ORIGIN_GENERIC, speed, round, dir, HitSfxService.faceNormal(level, yard, pos, dir));
	}

	public static void hitEntity(ServerLevel level, Vec3 at) {
		hitSound(level, at);
	}

	/** A near miss: the supersonic small-calibre crack at the round's position. */
	public static void flyby(ServerLevel level, Vec3 at) {
		HitSfxService.report(level, at, HitSfxKind.FLYBY_SUPER, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL, HitSfxEvent.ORIGIN_GENERIC, 40.0, null);
	}

	private static void hitSound(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, MianbaosModernwarfareModSounds.MACHINE_GUN_EXPLODE.get(), SoundSource.NEUTRAL, 1.0F, 1.0F);
	}
}
