package com.yourname.radaraddon.bread.hardkill;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.bread.entity.ShrapnelEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.fx.BreadCombatEffects;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

/**
 * BREAD-B2A 3.3 per-APS tick: threat table empty -> return; cooldown; own world frame (VS ship aware); up to 32
 * threats through the pure rules and the existing friend / own-ship filter; one line-of-sight clip for the nearest;
 * one roll. Kills end like a CIWS kill (index, chase chunk, discard) and never run the round's own terminal.
 */
public final class BreadApsEngage {
	public static final int MAX_SCAN = 32;
	public static final int COOLDOWN = 10;


	private BreadApsEngage() {}

	/** Vehicle APS ticker (server, powered only): power standby, then the fixed (VEHICLE) or turning (ROTATING) flow. */
	public static void tick(Level world, BlockPos pos, BlockState state, BreadApsBlockEntity be) {
		if (!(world instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		boolean ai = com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.active(be, level.getGameTime());
		// An expired AI lease restores its original switch before any scan, resource draw or intercept.
		state = ContraptionWeapons.state(level, pos);
		if (!(state.getBlock() instanceof BreadApsLauncherBlock) || !state.getValue(BreadApsLauncherBlock.POWERED)) return;
		try {
			tickVehicle(level, pos, state, be, ai);
		} finally {
			if (ai) be.syncRounds();
		}
	}

	private static void tickVehicle(ServerLevel level, BlockPos pos, BlockState state, BreadApsBlockEntity be, boolean ai) {
		// A guard tank keeps its switch on, but a sealed empty launcher cannot scan or intercept another threat.
		if (be.sealedMagazine() && be.rounds() <= 0) {
			be.tickCooldown();
			be.noCandidate();
			return;
		}
		// B2A-2 3.3: 400 FE every 20 ticks while on; cannot pay -> switch off
		if (!ai && BreadApsPower.standbyTick(level.getGameTime(), pos.asLong())) {
			BreadApsShipPower.refill(level, pos, be); // 3.3a: neighbours, then the ship's batteries
			int left = BreadApsPower.afterStandby(be.energy());
			if (left < 0) {
				switchOff(level, pos, state, be);
				return;
			}
			be.setEnergy(left);
		}
		boolean rotating = state.getBlock() instanceof BreadApsLauncherBlock l && l.kind() == BreadApsKind.ROTATING;
		if (rotating) {
			tickRotating(level, pos, state, be, ai);
			return;
		}
		// the cooldown runs down whether or not anything is in flight (a second rocket a second later must meet a ready APS)
		if (be.cooldown() > 0) {
			be.tickCooldown();
			return;
		}
		List<Entity> threats = BreadApsThreats.live(level);
		if (threats.isEmpty()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Direction facing = state.getValue(BreadApsLauncherBlock.FACING);
		Entity target = pick(level, pos, new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()), BreadApsKind.VEHICLE, threats);
		if (target == null) return;
		if (!ai && !BreadApsPower.canFire(be.energy())) return;
		double speed = target.getDeltaMovement().length();
		if (level.random.nextDouble() >= BreadApsRules.rate(speed)) return;
		fire(level, pos, state, be, target, ai);
	}

	/**
	 * B2A-2 3.2 base-station flow: same pick (all round, 20), then turn the head 30 deg / tick toward the round and only
	 * roll once within 15 deg. The head keeps turning during the cooldown; with no candidate for 40 ticks it goes back to
	 * ahead. No threats in flight: one empty check plus the idle counter.
	 */
	private static void tickRotating(ServerLevel level, BlockPos pos, BlockState state, BreadApsBlockEntity be, boolean ai) {
		if (be.cooldown() > 0) be.tickCooldown();
		List<Entity> threats = BreadApsThreats.live(level);
		Entity shoot = null, follow = null;
		Direction facing = state.getValue(BreadApsLauncherBlock.FACING);
		if (!threats.isEmpty() && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			Entity[] r = scan(level, pos, new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()), BreadApsKind.ROTATING, threats);
			if (r != null) {
				shoot = r[0];
				follow = r[1];
			}
		}
		Entity aim = shoot != null ? shoot : follow;
		float want = be.targetYaw();
		if (aim == null) {
			be.noCandidate();
		} else {
			be.sawCandidate();
			Float b = bearing(level, pos, facing, aim.position());
			if (b != null) { // no frame this tick: keep turning toward the last target (review)
				want = b;
				be.aimAt(want);
			}
		}
		be.turnHead();
		if (shoot == null || be.cooldown() > 0 || !BreadApsRules.aligned(be.headYaw(), want) || !ai && !BreadApsPower.canFire(be.energy())) return;
		if (level.random.nextDouble() >= BreadApsRules.rate(shoot.getDeltaMovement().length())) return;
		fire(level, pos, state, be, shoot, ai);
	}

	private static void fire(ServerLevel level, BlockPos pos, BlockState state, BreadApsBlockEntity be, Entity target, boolean ai) {
		if (!ai || be.sealedMagazine()) {
			if (!be.spendRound()) return;
		}
		if (!ai) {
			be.setEnergy(be.energy() - BreadApsPower.SHOT_COST);
		}
		be.setCooldown(COOLDOWN);
		kill(level, target);
		play(level, pos, "aps_fire", 3.0F);
		if (!ai && be.rounds() <= 0) {
			switchOff(level, pos, ContraptionWeapons.state(level, pos), be);
		}
	}

	private static void switchOff(ServerLevel level, BlockPos pos, BlockState state, BreadApsBlockEntity be) {
		if (state.hasProperty(BreadApsLauncherBlock.POWERED)) {
			ContraptionWeapons.setState(level, pos, state.setValue(BreadApsLauncherBlock.POWERED, false), 3);
		}
		be.resetHead();
		play(level, pos, "aps_off", 1.0F);
	}

	/** Bearing of a world point from the launcher in its own frame as built (ship and turret undone), or null without a frame. */
	public static Float bearing(ServerLevel level, BlockPos pos, Direction facing, Vec3 worldPoint) {
		Vec3 o = BreadApsFrame.worldPoint(level, pos, Vec3.atCenterOf(pos));
		if (o == null) return null;
		Vec3 d = BreadApsFrame.toBuilt(level, pos, worldPoint.subtract(o));
		if (d == null) return null;
		Direction right = facing.getClockWise();
		return (float) BreadApsRules.yawTo(facing.getStepX(), facing.getStepY(), facing.getStepZ(), right.getStepX(), right.getStepY(), right.getStepZ(), d.x, d.y, d.z);
	}

	/** Portable APS ticker: all round, no ammunition, no roll, no cooldown; four kills and it is spent. */
	public static void tickPortable(Level world, BlockPos pos, BlockState state, BreadPortableApsBlockEntity be) {
		if (!(world instanceof ServerLevel level)) return;
		be.showRange(level, pos);
		List<Entity> threats = BreadApsThreats.live(level);
		if (threats.isEmpty() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Entity target = pick(level, pos, Vec3.ZERO, BreadApsKind.PORTABLE, threats);
		if (target == null) return;
		kill(level, target);
		play(level, pos, "aps_fire", 3.0F);
		if (be.countKill() >= BreadPortableApsBlockEntity.LIFE) {
			Vec3 at = BreadApsFrame.worldPoint(level, pos, Vec3.atCenterOf(pos));
			if (at != null) BreadCombatEffects.particles(level, MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(), at, 6, 0.3, 0.3, 0.3, 0.02);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	/** Nearest engageable threat with a clear line, or null. At most MAX_SCAN looked at and one clip. */
	static Entity pick(ServerLevel level, BlockPos pos, Vec3 localFacing, BreadApsKind kind, List<Entity> threats) {
		Entity[] r = scan(level, pos, localFacing, kind, threats);
		return r == null ? null : r[0];
	}

	/**
	 * One ring walk (at most MAX_SCAN from a moving start): {nearest that can be shot now (clear line, one clip), nearest
	 * worth turning toward (ROTATING only, no clip)}; null without a frame. The frame is turret (TurretFrames) → ship →
	 * world (3.4), so on a turned turret O and F are where the launcher is now; the clip starts from that O.
	 */
	static Entity[] scan(ServerLevel level, BlockPos pos, Vec3 localFacing, BreadApsKind kind, List<Entity> threats) {
		Vec3 o = BreadApsFrame.worldPoint(level, pos, Vec3.atCenterOf(pos));
		Vec3 f = localFacing.lengthSqr() > 0 ? BreadApsFrame.worldDir(level, pos, localFacing) : localFacing;
		if (o == null || f == null) return null;
		Object ship = BreadApsFrame.ship(level, pos);
		long ownShipId = ship == null ? 0L : VsPhysics.shipId(ship);
		Entity best = null, track = null;
		double bestD2 = Double.MAX_VALUE, trackD2 = Double.MAX_VALUE;
		int size = threats.size();
		int n = Math.min(MAX_SCAN, size);
		// review M1: a table longer than MAX_SCAN is walked as a ring from a start that moves every tick, so none starve
		int first = Math.floorMod(level.getGameTime() + pos.hashCode(), size);
		BreadApsThreats.noteScanned(n);
		for (int i = 0; i < n; i++) {
			Entity e = threats.get((first + i) % size);
			if (e == null || !e.isAlive() || e.isRemoved()) continue;
			Vec3 p = e.position();
			Vec3 v = e.getDeltaMovement();
			boolean engage = BreadApsRules.canEngage(o.x, o.y, o.z, f.x, f.y, f.z, p.x, p.y, p.z, v.x, v.y, v.z, kind);
			boolean follow = !engage && kind == BreadApsKind.ROTATING && BreadApsRules.canTrack(o.x, o.y, o.z, p.x, p.y, p.z, v.x, v.y, v.z);
			if (!engage && !follow) continue;
			if (IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, o, e, 0)) continue;
			double d2 = p.distanceToSqr(o);
			if (engage && d2 < bestD2) {
				bestD2 = d2;
				best = e;
			} else if (follow && d2 < trackD2) {
				trackD2 = d2;
				track = e;
			}
		}
		if (best != null) {
			Vec3 p = best.position();
			Vec3 from = o.add(p.subtract(o).normalize());
			BreadApsThreats.noteClip();
			if (level.clip(new ClipContext(from, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null)).getType() != HitResult.Type.MISS) {
				// blocked this tick: keep turning toward it, do not shoot
				if (track == null) track = best;
				best = null;
			}
		}
		return new Entity[] {best, track};
	}

	/** Hard kill: CIWS-style end, then bread's smoke burst and three harmless fragments (no explosion: review r4, 3.2a item 5). */
	public static void kill(ServerLevel level, Entity threat) {
		if (level == null || threat == null || threat.level() != level || !threat.isAlive() || threat.isRemoved()) return;
		Vec3 p = threat.position();
		Vec3 v = threat.getDeltaMovement();
		// Commit the interception before optional sound/visual work; a repeated kill cannot create another burst.
		ActiveMissileIndex.remove(level, threat.getUUID());
		MissileChaseChunkSupport.notifyDestroyed(level, threat.getId());
		threat.discard();
		BreadApsThreats.noteKill();
		playWorld(level, p, "smokeexplode", 4.0F);
		playWorld(level, p, "explode_far_sound", 16.0F);
		BreadCombatEffects.particles(level, ParticleTypes.FLASH, p, 1, 0, 0, 0, 0);
		BreadCombatEffects.particles(level, MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(), p, 12, 0.4, 0.4, 0.4, 0.05);
		BreadCombatEffects.particles(level, MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_2.get(), p, 10, 0.2, 0.2, 0.2, 0.5);
		for (int i = 0; i < 3; i++) {
			ShrapnelEntity s = new ShrapnelEntity(MianbaosModernwarfareModEntities.SHRAPNEL.get(), p.x, p.y, p.z, level);
			s.setBaseDamage(0.0);
			s.setSilent(true);
			s.setDeltaMovement(v.add(level.random.nextDouble() * 4 - 2, level.random.nextDouble() * 4 - 2, level.random.nextDouble() * 4 - 2).scale(0.25));
			level.addFreshEntity(s);
		}
	}

	static void play(ServerLevel level, BlockPos pos, String id, float volume) {
		Vec3 at = BreadApsFrame.worldPoint(level, pos, Vec3.atCenterOf(pos));
		if (at != null) playWorld(level, at, id, volume);
	}

	/** Threat effects already have a world position; never apply the launcher's moving frame twice. */
	private static void playWorld(ServerLevel level, Vec3 at, String id, float volume) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", id));
		if (sound != null) {
			BreadCombatEffects.sound(level, sound, SoundSource.BLOCKS, at, volume, 0.9F + level.random.nextFloat() * 0.2F);
		}
	}
}
