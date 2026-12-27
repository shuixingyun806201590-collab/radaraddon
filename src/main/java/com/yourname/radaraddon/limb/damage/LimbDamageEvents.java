package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.director.NativeBreaks;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbDamage;
import com.yourname.radaraddon.limb.LimbWalk;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * LIMB-4 (§3.1): what happens to a leg. Server: {@link #hit} (points off, sparks; a broken part and every part after it fall off
 * as {@link LimbDebrisEntity} and leave the leg: saved first, synced, then {@link LimbWalk#legLost}), {@link #repairUse} (a
 * Create wrench held on the base for {@link LimbDamageCore#REPAIR_TICKS}: the saved parts come back, all points full) and
 * {@link #restoreParts} (before the leg is taken apart). Client: smoke and sparks on damaged parts. Top-level class.
 */
public final class LimbDamageEvents {
	private LimbDamageEvents() {}

	/** Every tick of the base (LimbDamage#tick): part count, the hit registry (server), the damaged look (client). */
	public static void tick(LimbBaseBlockEntity be, LimbDamage d) {
		Level level = be.getLevel();
		if (level == null) {
			return;
		}
		if (be.assembled()) {
			d.core().size(be.jointCount());
		}
		if (!level.isClientSide()) {
			if (be.assembled()) {
				LimbArmor.register(be);
			}
			return;
		}
		if (be.assembled() && d.core().damaged()) {
			damagedLook(level, be, d.core());
		}
	}

	/** Server: one round of {@code round} on part {@code part} at {@code at} (world), travelling {@code dir}. */
	static void hit(ServerLevel sl, LimbBaseBlockEntity be, int part, int round, boolean fast, Vec3 at, Vec3 dir, String what, Entity projectile) {
		LimbDamage d = be.damage();
		LimbDamageCore c = d.core();
		c.size(be.jointCount());
		int before = c.broken() < 0 ? c.size() : c.broken();
		List<CranePartEntity> bound = be.boundParts();
		BlockState joint = jointState(part < bound.size() ? bound.get(part) : null);
		int brokeAt = c.hit(part, round, fast);
		// the hit: sparks and chips of the joint (its own texture, as a block being mined)
		impact(sl, at, joint, brokeAt >= 0, null);
		sl.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3.0F, 0.8F);
		if (brokeAt >= 0) {
			// it gives way: a burst of sparks and embers, a puff, a crack and the iron tearing
			burst(sl, at, null);
			sl.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_DESTROY, SoundSource.HOSTILE, 2.5F, 0.7F);
			sl.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.2F, 1.6F);
		}
		RadarAddonMod.LOGGER.info("[LIMB-4] leg {} part {} hit by {} ({}): {} points left{}", be.getBlockPos().toShortString(), part, what,
				round == LimbDamageCore.BIG_AP ? "big AP" : round == LimbDamageCore.AUTO_AP ? "autocannon AP" : "HEAT", Math.round(c.hp(part)),
				brokeAt >= 0 ? ", broken there" : "");
		if (brokeAt >= 0) {
			long id = VsPhysics.shipId(VsPhysics.shipAt(sl, be.getBlockPos()));
			if (NativeBreaks.accepting(sl)) {
				CranePartEntity source = part < bound.size() ? bound.get(part) : null;
				NativeBreaks.note(sl, "PART_BREAK", id, at.x, at.y, at.z,
						"base=" + be.getBlockPos().asLong() + ";part=" + part + ";hp=" + c.hp(part) + ";round=" + round
								+ (projectile == null ? "" : ";projectile=" + projectile.getUUID()),
						source == null ? null : source.getUUID());
				NativeBreaks.note(sl, "NATIVE_FX_CUE", id, at.x, at.y, at.z, "limb_break;state=" + (joint == null ? -1 : Block.getId(joint)),
						source == null ? null : source.getUUID());
			}
			breakOff(sl, be, d, brokeAt, before, dir);
			if (before == c.size())
				com.yourname.radaraddon.campaign.DispatchLoss.severed(sl, id, be.getBlockPos(), at, projectile);
		}
		be.setChanged();
		be.sendData();
		if (brokeAt >= 0) {
			String walk = LimbWalk.legLost(sl, be.getBlockPos());
			RadarAddonMod.LOGGER.info("[LIMB-4] leg {} lost from part {}: {}", be.getBlockPos().toShortString(), brokeAt, walk);
		}
	}

	/** Only the visual part of a recorded break. The live damage and sound paths are deliberately unreachable. */
	public static void replay(Level world, String category, double x, double y, double z,
			Consumer<ClientboundLevelParticlesPacket> sink) {
		String prefix = "limb_break;state=";
		if (world == null || !world.isClientSide() || sink == null || category == null || !category.startsWith(prefix)
				|| !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		int id;
		try { id = Integer.parseInt(category, prefix.length(), category.length(), 10); }
		catch (NumberFormatException invalid) { return; }
		Vec3 at = new Vec3(x, y, z);
		impact(world, at, id < 0 ? null : Block.stateById(id), true, sink);
		burst(world, at, sink);
	}

	private static void impact(Level level, Vec3 at, BlockState joint, boolean broken, Consumer<ClientboundLevelParticlesPacket> sink) {
		spray(level, at, sink, ParticleTypes.CRIT, 16, 0.2, 0.5);
		spray(level, at, sink, ParticleTypes.ELECTRIC_SPARK, 14, 0.2, 0.35);
		if (joint != null) spray(level, at, sink, new BlockParticleOption(ParticleTypes.BLOCK, joint), broken ? 60 : 18, 0.3, 0.25);
	}

	private static void burst(Level level, Vec3 at, Consumer<ClientboundLevelParticlesPacket> sink) {
		spray(level, at, sink, ParticleTypes.ELECTRIC_SPARK, 40, 0.35, 0.5);
		spray(level, at, sink, ParticleTypes.LAVA, 6, 0.2, 0);
		spray(level, at, sink, ParticleTypes.POOF, 12, 0.3, 0.05);
	}

	private static void spray(Level level, Vec3 at, Consumer<ClientboundLevelParticlesPacket> sink, ParticleOptions type,
			int count, double spread, double speed) {
		if (level instanceof ServerLevel sl) {
			sl.sendParticles(type, at.x, at.y, at.z, count, spread, spread, spread, speed);
		} else if (sink != null) {
			float s = (float) spread;
			sink.accept(new ClientboundLevelParticlesPacket(type, false, at.x, at.y, at.z, s, s, s, (float) speed, count));
		}
	}

	/** Parts {@code from} .. {@code to − 1} fall off: saved (in front of the ones already lost), debris thrown, entity gone. */
	static void breakOff(ServerLevel sl, LimbBaseBlockEntity be, LimbDamage d, int from, int to, Vec3 dir) {
		List<CranePartEntity> parts = be.boundParts();
		Object ship = VsPhysics.shipAt(sl, be.getBlockPos());
		List<CompoundTag> saved = new ArrayList<>();
		Vec3 kick = dir.lengthSqr() < 1.0e-9 ? Vec3.ZERO : new Vec3(dir.x, 0.0, dir.z).normalize().scale(0.3);   // knocked over the way it was hit
		for (int j = from; j < to; j++) {
			CranePartEntity part = j < parts.size() ? parts.get(j) : null;
			CompoundTag t = new CompoundTag();
			if (part == null || part.isRemoved() || !part.saveAsPassenger(t)) {
				// not bound here (its chunk not loaded): nothing to take off; a repair cannot bring it back either
				RadarAddonMod.LOGGER.warn("[LIMB-4] leg {} part {} broke off while not loaded: it is lost", be.getBlockPos().toShortString(), j);
				saved.add(new CompoundTag());
				continue;
			}
			saved.add(t);
			LimbDebrisEntity debris = LimbDebrisEntity.spawn(sl, part, ship, kick);
			part.discard();
			if (debris != null && NativeBreaks.accepting(sl)) {
				NativeBreaks.note(sl, "PART_DETACH", VsPhysics.shipId(ship), debris.getX(), debris.getY(), debris.getZ(),
						"base=" + be.getBlockPos().asLong() + ";part=" + j + ";source=" + part.getUUID(), debris.getUUID());
			}
		}
		d.lost().addAll(0, saved);
		sl.playSound(null, be.getBlockPos(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 3.0F, 0.5F);
	}

	/** Server: the saved parts back into the level and onto the base (repair, or before the leg is taken apart). */
	public static void restoreParts(LimbBaseBlockEntity be, LimbDamage d) {
		if (!(be.getLevel() instanceof ServerLevel sl) || d.lost().isEmpty()) {
			return;
		}
		for (CompoundTag t : d.lost()) {
			if (t.isEmpty()) {
				continue;
			}
			Entity e = EntityType.loadEntityRecursive(t, sl, x -> x);
			if (!(e instanceof CranePartEntity p)) {
				RadarAddonMod.LOGGER.warn("[LIMB-4] leg {}: a saved part did not load back ({})", be.getBlockPos().toShortString(), e);
				continue;
			}
			if (!sl.addFreshEntity(p)) {
				RadarAddonMod.LOGGER.warn("[LIMB-4] leg {}: part {} could not be put back (still in the level?)", be.getBlockPos().toShortString(), p.getUUID());
				continue;
			}
			be.bindPart(p);
		}
		d.lost().clear();
	}

	/** Server: one wrench use (the game repeats it every 4 ticks while the button is held) on the leg's base. */
	public static void repairUse(LimbBaseBlockEntity be, Player player) {
		if (!(be.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		LimbDamage d = be.damage();
		LimbDamageCore c = d.core();
		if (!c.damaged()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repair_whole"), true);
			return;
		}
		if (player.isPassenger()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repair_riding"), true);
			return;
		}
		if (be.walking()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repair_walking"), true);
			return;
		}
		int done = c.repairStep(sl.getGameTime(), 4);
		BlockPos p = be.getBlockPos();
		Object ship = VsPhysics.shipAt(sl, p);
		Vec3 w = worldOf(repairSpot(be, c), ship);   // where the work is: the torn end, else the worst joint, else the base
		if (w == null) {
			w = ship == null ? Vec3.atCenterOf(p) : VsPhysics.pointToWorld(ship, Vec3.atCenterOf(p), false);
		}
		if (w != null) {
			sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, w.x, w.y, w.z, 6, 0.25, 0.25, 0.25, 0.25);
		}
		sl.playSound(null, p, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35F, 1.4F + 0.2F * sl.random.nextFloat());
		if (!c.repairDone()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repairing", 100 * done / LimbDamageCore.REPAIR_TICKS), true);
			return;
		}
		restoreParts(be, d);
		c.repairAll();
		be.setChanged();
		be.sendData();
		if (w != null) {
			sl.sendParticles(ParticleTypes.POOF, w.x, w.y, w.z, 16, 0.4, 0.4, 0.4, 0.04);
		}
		sl.playSound(null, p, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repaired"), true);
		RadarAddonMod.LOGGER.info("[LIMB-4] leg {} repaired by {}", p.toShortString(), player.getGameProfile().getName());
	}

	/**
	 * Client: the damaged look (11-17 real game: LARGE_SMOKE read as black specks from afar). A joint under
	 * {@link LimbDamageCore#SMOKE_BELOW}: grey wisps; under {@link LimbDamageCore#SPARK_BELOW}: a thin rising plume and sparks.
	 * The torn end of the stump (the part before the break, its block furthest from its joint): a plume, wisps, sparks
	 * falling and now and then an ember.
	 */
	static void damagedLook(Level level, LimbBaseBlockEntity be, LimbDamageCore c) {
		RandomSource r = level.random;
		List<CranePartEntity> parts = be.boundParts();
		Object ship = null;
		boolean shipLooked = false;
		for (int j = 0; j < parts.size(); j++) {
			CranePartEntity part = parts.get(j);
			double hp = c.hp(j);
			boolean stump = c.broken() >= 0 && j == c.broken() - 1;
			boolean bad = hp < LimbDamageCore.SPARK_BELOW;
			if (part == null || !c.present(j) || part.getContraption() == null || (hp >= LimbDamageCore.SMOKE_BELOW && !stump)) {
				continue;
			}
			if (r.nextInt(stump ? 2 : bad ? 3 : 6) != 0) {
				continue;
			}
			Vec3 local = stump ? tornEnd(part) : jointCentre(part);
			if (local == null) {
				continue;
			}
			Vec3 p = part.toGlobalVector(local, 1.0F);
			if (!shipLooked) {
				ship = VsPhysics.shipAt(level, be.getBlockPos());
				shipLooked = true;
			}
			if (ship != null) {
				p = VsPhysics.pointToWorld(ship, p, true);
				if (p == null) {
					continue;
				}
			}
			double jx = (r.nextDouble() - 0.5) * 0.5, jz = (r.nextDouble() - 0.5) * 0.5;
			level.addParticle(ParticleTypes.SMOKE, p.x + jx, p.y + 0.2, p.z + jz, 0.0, 0.04, 0.0);
			if ((stump && r.nextInt(5) == 0) || (bad && r.nextInt(12) == 0)) {
				// a plume that rises well above the walker (seen from afar, grey as a campfire's)
				level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, p.x + jx, p.y + 0.3, p.z + jz, 0.0, 0.05, 0.0);
			}
			if ((stump || bad) && r.nextInt(stump ? 5 : 8) == 0) {
				for (int k = 0; k < (stump ? 6 : 3); k++) {
					level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, r.nextGaussian() * 0.12, 0.05 + r.nextDouble() * 0.12, r.nextGaussian() * 0.12);
				}
			}
			if (stump && r.nextInt(30) == 0) {
				level.addParticle(ParticleTypes.LAVA, p.x, p.y, p.z, 0.0, 0.0, 0.0);
			}
		}
	}

	/** Server: the part and local point a repair works on - the stump's torn end, else the worst joint; null none. */
	static Object[] repairSpot(LimbBaseBlockEntity be, LimbDamageCore c) {
		List<CranePartEntity> parts = be.boundParts();
		int j = c.broken() > 0 ? c.broken() - 1 : -1;
		if (j < 0) {
			double worst = LimbDamageCore.FULL;
			for (int k = 0; k < parts.size(); k++) {
				if (c.present(k) && c.hp(k) < worst) {
					worst = c.hp(k);
					j = k;
				}
			}
		}
		CranePartEntity part = j >= 0 && j < parts.size() ? parts.get(j) : null;
		if (part == null || part.getContraption() == null) {
			return null;
		}
		Vec3 local = c.broken() > 0 ? tornEnd(part) : jointCentre(part);
		return local == null ? null : new Object[] {part, local};
	}

	/** World point of a {@link #repairSpot} (null: none). */
	static Vec3 worldOf(Object[] spot, Object ship) {
		if (spot == null) {
			return null;
		}
		Vec3 p = ((CranePartEntity) spot[0]).toGlobalVector((Vec3) spot[1], 1.0F);
		return ship == null ? p : VsPhysics.pointToWorld(ship, p, false);
	}

	/** The part's joint block centre (part-local); null when it has none. */
	static Vec3 jointCentre(CranePartEntity part) {
		BlockPos[] j = {null};
		part.getContraption().getBlocks().forEach((lp, info) -> {
			if (j[0] == null && LimbArmor.joint(info.state())) {
				j[0] = lp;
			}
		});
		return j[0] == null ? null : Vec3.atCenterOf(j[0]);
	}

	/** The part's block furthest from its joint (where the next part tore off; part-local); null when it has no blocks. */
	static Vec3 tornEnd(CranePartEntity part) {
		Vec3 joint = jointCentre(part);
		Vec3 best = null;
		double bd = -1.0;
		for (BlockPos lp : part.getContraption().getBlocks().keySet()) {
			Vec3 c = Vec3.atCenterOf(lp);
			double d = joint == null ? 0.0 : c.distanceToSqr(joint);
			if (d > bd) {
				bd = d;
				best = c;
			}
		}
		return best;
	}

	/** The part's joint block state (for its fragments); null when it has none. */
	static BlockState jointState(CranePartEntity part) {
		if (part == null || part.getContraption() == null) {
			return null;
		}
		for (var info : part.getContraption().getBlocks().values()) {
			if (LimbArmor.joint(info.state())) {
				return info.state();
			}
		}
		return null;
	}
}
