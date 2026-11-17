package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbDamage;
import com.yourname.radaraddon.limb.LimbWalk;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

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
	static void hit(ServerLevel sl, LimbBaseBlockEntity be, int part, int round, boolean fast, Vec3 at, Vec3 dir, String what) {
		LimbDamage d = be.damage();
		LimbDamageCore c = d.core();
		c.size(be.jointCount());
		int before = c.broken() < 0 ? c.size() : c.broken();
		int brokeAt = c.hit(part, round, fast);
		sl.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 20, 0.25, 0.25, 0.25, 0.6);
		sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 12, 0.2, 0.2, 0.2, 0.3);
		sl.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3.0F, 0.8F);
		RadarAddonMod.LOGGER.info("[LIMB-4] leg {} part {} hit by {} ({}): {} points left{}", be.getBlockPos().toShortString(), part, what,
				round == LimbDamageCore.BIG_AP ? "big AP" : round == LimbDamageCore.AUTO_AP ? "autocannon AP" : "HEAT", Math.round(c.hp(part)),
				brokeAt >= 0 ? ", broken there" : "");
		if (brokeAt >= 0) {
			breakOff(sl, be, d, brokeAt, before, dir);
		}
		be.setChanged();
		be.sendData();
		if (brokeAt >= 0) {
			String walk = LimbWalk.legLost(sl, be.getBlockPos());
			RadarAddonMod.LOGGER.info("[LIMB-4] leg {} lost from part {}: {}", be.getBlockPos().toShortString(), brokeAt, walk);
		}
	}

	/** Parts {@code from} .. {@code to − 1} fall off: saved (in front of the ones already lost), debris thrown, entity gone. */
	static void breakOff(ServerLevel sl, LimbBaseBlockEntity be, LimbDamage d, int from, int to, Vec3 dir) {
		List<CranePartEntity> parts = be.boundParts();
		Object ship = VsPhysics.shipAt(sl, be.getBlockPos());
		List<CompoundTag> saved = new ArrayList<>();
		Vec3 kick = dir.lengthSqr() < 1.0e-9 ? Vec3.ZERO : dir.normalize().scale(0.25);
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
			LimbDebrisEntity.spawn(sl, part, ship, kick);
			part.discard();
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
		Vec3 at = Vec3.atCenterOf(p);
		Object ship = VsPhysics.shipAt(sl, p);
		Vec3 w = ship == null ? at : VsPhysics.pointToWorld(ship, at, false);
		if (w != null) {
			sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, w.x, w.y + 0.5, w.z, 4, 0.3, 0.2, 0.3, 0.2);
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
		player.displayClientMessage(Component.translatable("message.radaraddon.limb_base.repaired"), true);
		RadarAddonMod.LOGGER.info("[LIMB-4] leg {} repaired by {}", p.toShortString(), player.getGameProfile().getName());
	}

	/** Client: smoke from damaged joints under {@link LimbDamageCore#SMOKE_BELOW}, sparks under {@link LimbDamageCore#SPARK_BELOW}. */
	static void damagedLook(Level level, LimbBaseBlockEntity be, LimbDamageCore c) {
		RandomSource r = level.random;
		List<CranePartEntity> parts = be.boundParts();
		Object ship = null;
		boolean shipLooked = false;
		for (int j = 0; j < parts.size(); j++) {
			CranePartEntity part = parts.get(j);
			double hp = c.hp(j);
			boolean stump = c.broken() >= 0 && j == c.broken() - 1;
			if (part == null || !c.present(j) || part.getContraption() == null || (hp >= LimbDamageCore.SMOKE_BELOW && !stump)) {
				continue;
			}
			if (r.nextInt(hp < LimbDamageCore.SPARK_BELOW || stump ? 3 : 7) != 0) {
				continue;
			}
			// from the part's joint (what was hit; user 11-17), its other blocks when it has none left
			List<BlockPos> blocks = new ArrayList<>();
			part.getContraption().getBlocks().forEach((lp, info) -> {
				if (LimbArmor.joint(info.state())) {
					blocks.add(lp);
				}
			});
			if (blocks.isEmpty()) {
				blocks.addAll(part.getContraption().getBlocks().keySet());
			}
			if (blocks.isEmpty()) {
				continue;
			}
			Vec3 p = part.toGlobalVector(Vec3.atCenterOf(blocks.get(r.nextInt(blocks.size()))), 1.0F);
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
			level.addParticle(stump || hp < LimbDamageCore.SPARK_BELOW ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, p.x, p.y + 0.3, p.z, 0.0, 0.05, 0.0);
			if ((hp < LimbDamageCore.SPARK_BELOW || stump) && r.nextInt(4) == 0) {
				for (int k = 0; k < 3; k++) {
					level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, r.nextGaussian() * 0.15, 0.1 + r.nextDouble() * 0.15, r.nextGaussian() * 0.15);
				}
			}
		}
	}
}
