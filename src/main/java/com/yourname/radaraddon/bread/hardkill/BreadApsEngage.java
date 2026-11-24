package com.yourname.radaraddon.bread.hardkill;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;

/**
 * BREAD-B2A 3.3 per-APS tick: threat table empty -> return; cooldown; own world frame (VS ship aware); up to 32
 * threats through the pure rules and the existing friend / own-ship filter; one line-of-sight clip for the nearest;
 * one roll. Kills end like a CIWS kill (index, chase chunk, discard) and never run the round's own terminal.
 */
public final class BreadApsEngage {
	public static final int MAX_SCAN = 32;
	public static final int COOLDOWN = 10;

	private BreadApsEngage() {}

	/** Vehicle APS ticker (server, powered only). */
	public static void tick(Level world, BlockPos pos, BlockState state, BreadApsBlockEntity be) {
		if (!(world instanceof ServerLevel level)) return;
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
		double speed = target.getDeltaMovement().length();
		if (level.random.nextDouble() >= BreadApsRules.rate(speed)) return;
		if (!be.spendRound()) return;
		play(level, pos, "aps_fire", 3.0F);
		be.setCooldown(COOLDOWN);
		kill(level, target);
		if (be.rounds() <= 0) {
			level.setBlock(pos, state.setValue(BreadApsLauncherBlock.POWERED, false), 3);
			play(level, pos, "aps_off", 1.0F);
		}
	}

	/** Portable APS ticker: all round, no ammunition, no roll, no cooldown; four kills and it is spent. */
	public static void tickPortable(Level world, BlockPos pos, BlockState state, BreadPortableApsBlockEntity be) {
		if (!(world instanceof ServerLevel level)) return;
		be.showRange(level, pos);
		List<Entity> threats = BreadApsThreats.live(level);
		if (threats.isEmpty() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Entity target = pick(level, pos, Vec3.ZERO, BreadApsKind.PORTABLE, threats);
		if (target == null) return;
		play(level, pos, "aps_fire", 3.0F);
		kill(level, target);
		if (be.countKill() >= BreadPortableApsBlockEntity.LIFE) {
			level.sendParticles(MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.02);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	/** Nearest engageable threat with a clear line, or null. At most MAX_SCAN looked at and one clip. */
	static Entity pick(ServerLevel level, BlockPos pos, Vec3 localFacing, BreadApsKind kind, List<Entity> threats) {
		Vec3 o = Vec3.atCenterOf(pos);
		Vec3 f = localFacing;
		long ownShipId = 0L;
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship != null) {
			Vec3 wo = VsPhysics.pointToWorld(ship, o, false);
			Vec3 wf = VsPhysics.directionToWorld(ship, f, false);
			if (wo == null || wf == null) return null;
			o = wo;
			f = wf;
			ownShipId = VsPhysics.shipId(ship);
		}
		Entity best = null;
		double bestD2 = Double.MAX_VALUE;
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
			if (!BreadApsRules.canEngage(o.x, o.y, o.z, f.x, f.y, f.z, p.x, p.y, p.z, v.x, v.y, v.z, kind)) continue;
			if (IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, o, e, 0)) continue;
			double d2 = p.distanceToSqr(o);
			if (d2 < bestD2) {
				bestD2 = d2;
				best = e;
			}
		}
		if (best == null) return null;
		Vec3 p = best.position();
		Vec3 from = o.add(p.subtract(o).normalize());
		BreadApsThreats.noteClip();
		if (level.clip(new ClipContext(from, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null)).getType() != HitResult.Type.MISS) {
			return null;
		}
		return best;
	}

	/** Hard kill: bread's smoke burst and three harmless fragments (no explosion: review r4, 3.2a item 5), then the CIWS-style end. */
	public static void kill(ServerLevel level, Entity threat) {
		Vec3 p = threat.position();
		Vec3 v = threat.getDeltaMovement();
		BlockPos at = BlockPos.containing(p);
		play(level, at, "smokeexplode", 4.0F);
		play(level, at, "explode_far_sound", 16.0F);
		level.sendParticles(MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(), p.x, p.y, p.z, 12, 0.4, 0.4, 0.4, 0.05);
		level.sendParticles(MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_2.get(), p.x, p.y, p.z, 10, 0.2, 0.2, 0.2, 0.5);
		for (int i = 0; i < 3; i++) {
			ShrapnelEntity s = new ShrapnelEntity(MianbaosModernwarfareModEntities.SHRAPNEL.get(), p.x, p.y, p.z, level);
			s.setBaseDamage(0.0);
			s.setSilent(true);
			s.setDeltaMovement(v.add(level.random.nextDouble() * 4 - 2, level.random.nextDouble() * 4 - 2, level.random.nextDouble() * 4 - 2).scale(0.25));
			level.addFreshEntity(s);
		}
		ActiveMissileIndex.remove(level, threat.getUUID());
		MissileChaseChunkSupport.notifyDestroyed(level, threat.getId());
		threat.discard();
		BreadApsThreats.noteKill();
	}

	static void play(ServerLevel level, BlockPos pos, String id, float volume) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", id));
		if (sound != null) {
			level.playSound(null, pos, sound, SoundSource.BLOCKS, volume, 0.9F + level.random.nextFloat() * 0.2F);
		}
	}
}
