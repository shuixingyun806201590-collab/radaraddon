package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 面包 2.6 凝固汽油弹 / 毒气航弹：爆心放一圈火或毒雾，半径每 2 tick 加一，扫到木板、泥土、树叶。
 * 不发 /particle 命令。每圈改方块有上限，粒子只发给附近玩家。
 */
public final class BreadSpreadFields {

	private static final int MAX_EACH = 4;
	private static final int ANGLES = 24;
	private static final int NAPALM_SAMPLES = 72;
	private static final int MAX_MUTATIONS = 64;
	private static final int NAPALM_MUTATIONS = 640;
	private static final int MAX_HURT = 24;
	private static final double SEE = 128.0;
	private static final int FLAGS = 3;
	private static final TagKey<EntityType<?>> NO_EFFECT = TagKey.create(Registries.ENTITY_TYPE,
			new ResourceLocation("radaraddon", "no_effect_by_everything"));
	private static final TagKey<net.minecraft.world.level.block.Block> PLANTS = BlockTags.create(
			new ResourceLocation("minecraft", "plants"));

	private static final List<BreadSpreadSnap> FIELDS = new ArrayList<>();
	/** 正在铺开的那一圈属于米露"不破坏"弹（服务器线程，tick 内设置/复位）。 */
	private static boolean paintingNoGrief;

	private BreadSpreadFields() {}

	public static void igniteSphere(ServerLevel sl, double x, double y, double z) { igniteSphere(sl, x, y, z, 1.0); }

    public static void igniteSphere(ServerLevel sl, double x, double y, double z, double scale) {
		if (sl == null || farCoord(x, z)) {
			return;
		}
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		RandomSource rng = sl.random;
		boolean noGrief = com.yourname.radaraddon.radionet.MiluNoGrief.taggedNear(sl, new net.minecraft.world.phys.Vec3(x, y, z));
		int fires = 0;
		// Bread 2.6 emits every point in the radius-five sphere (515 samples).
		for (int i = -5; i <= 5; i++) {
			for (int xi = -5; xi <= 5; xi++) {
				for (int zi = -5; zi <= 5; zi++) {
					double dist = (xi * xi) / 25.0 + (i * i) / 25.0 + (zi * zi) / 25.0;
					if (dist > 1.0) {
						continue;
					}
					BlockPos pos = BlockPos.containing(x + xi * scale, y + i * scale, z + zi * scale);
					if (!FireSpreadHandler.chunkReady(sl, pos)) {
						continue;
					}
					{
						double jx = Mth.nextDouble(rng, -1.0, 1.0);
						double jy = Mth.nextDouble(rng, -1.0, 1.0);
						double jz = Mth.nextDouble(rng, -1.0, 1.0);
						puff(sl, large, x + (xi + rng.nextInt(3) - 1) * scale, y + (i + rng.nextInt(3) - 1) * scale, z + (zi + rng.nextInt(3) - 1) * scale,
								(xi + jx) * 2.25, (i + jy) * 2.25, (zi + jz) * 2.25, 0.1f, 0);
					}
					BlockState st = sl.getBlockState(pos);
					if (!noGrief && st.isAir() && com.yourname.radaraddon.destruction.WeaponDestructionService.mayAlterSurface(sl,pos) && Blocks.FIRE.defaultBlockState().canSurvive(sl, pos)) {
						sl.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
						fires++;
					}
				}
			}
		}
	}

	public static void gasBurst(ServerLevel sl, double x, double y, double z) {
		if (sl == null || farCoord(x, z)) {
			return;
		}
		SimpleParticleType gas = MianbaosModernwarfareModParticleTypes.GASSMOKE_1.get();
		RandomSource rng = sl.random;
		int puffs = 0;
		for (int i = -3; i <= 3 && puffs < 64; i++) {
			for (int xi = -3; xi <= 3 && puffs < 64; xi++) {
				for (int zi = -3; zi <= 3 && puffs < 64; zi++) {
					double dist = (xi * xi) / 9.0 + (i * i) / 9.0 + (zi * zi) / 9.0;
					if (dist > 1.0) {
						continue;
					}
					double jx = Mth.nextDouble(rng, -1.0, 1.0);
					double jy = Mth.nextDouble(rng, -1.0, 1.0);
					double jz = Mth.nextDouble(rng, -1.0, 1.0);
					puff(sl, gas, x + xi, y + i, z + zi,
							(xi + jx) * 4.0, (i + jy) * 4.0, (zi + jz) * 4.0, 0.25f, 0);
					puffs++;
				}
			}
		}
		gasLiving(sl, x, y, z, 8.0, 2.0, 6.0);
		blindShips(sl, x, y, z, 10.0, true);
	}

	public static void waterBurst(ServerLevel sl, double x, double y, double z) {
		if (sl == null) {
			return;
		}
		if (MianbaosModernwarfareModSounds.WATER_EXPLOSION.get() != null) {
			sl.playSound(null, x, y, z, MianbaosModernwarfareModSounds.WATER_EXPLOSION.get(),
					SoundSource.NEUTRAL, 10.0f, 0.9f);
		}
		puff(sl, ParticleTypes.SPLASH, x, y + 0.5, z, 1.2, 0.4, 1.2, 0.2f, 40);
		puff(sl, ParticleTypes.CLOUD, x, y + 1.0, z, 2.0, 0.6, 2.0, 0.05f, 16);
	}

	public static void startNapalm(ServerLevel sl, double x, double y, double z) {
		add(sl, x, y, z, true);
	}

    public static void startNapalm(ServerLevel sl, double x, double y, double z, double scale) {
        add(sl, x, y, z, true, scale);
    }

	public static void startGas(ServerLevel sl, double x, double y, double z) {
		add(sl, x, y, z, false);
	}

	public static void tick(ServerLevel sl) {
		if (sl == null || FIELDS.isEmpty()) {
			return;
		}
		Iterator<BreadSpreadSnap> it = FIELDS.iterator();
		while (it.hasNext()) {
			BreadSpreadSnap c = it.next();
			if (!c.dim.equals(sl.dimension())) {
				continue;
			}
			if (c.wait > 0) {
				c.wait--;
				continue;
			}
			c.wait = 1;
			if (c.step > c.lastStep) {
				it.remove();
				continue;
			}
			double radius = c.step;
			paintingNoGrief = c.noGrief;
			try {
				if (c.napalm) {
					ringNapalm(sl, c.x, c.y, c.z, radius);
				} else {
					ringGas(sl, c.x, c.y, c.z, radius);
				}
			} finally {
				paintingNoGrief = false;
			}
			c.step++;
		}
	}

	private static void add(ServerLevel sl, double x, double y, double z, boolean napalm) { add(sl, x, y, z, napalm, 1.0); }

    private static void add(ServerLevel sl, double x, double y, double z, boolean napalm, double scale) {
		if (sl == null || farCoord(x, z)) {
			return;
		}
		int count = 0;
		for (BreadSpreadSnap c : FIELDS) {
			if (c.napalm == napalm) {
				count++;
			}
		}
		if (count >= MAX_EACH) {
			for (int i = 0; i < FIELDS.size(); i++) {
				if (FIELDS.get(i).napalm == napalm) {
					FIELDS.remove(i);
					break;
				}
			}
		}
		int last = Math.max(1, (int) Math.round((15 + sl.random.nextInt(2)) * scale));
		BreadSpreadSnap snap = new BreadSpreadSnap(sl.dimension(), x, y, z, napalm, last);
		snap.noGrief = com.yourname.radaraddon.radionet.MiluNoGrief.taggedNear(sl, new net.minecraft.world.phys.Vec3(x, y, z));
		FIELDS.add(snap);
	}

	private static void ringNapalm(ServerLevel sl, double x, double y, double z, double radius) {
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		RandomSource rng = sl.random;
		sl.playSound(null, x, y, z, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 3.0f,
				0.85f + rng.nextFloat() * 0.15f);
		scorchNapalm(sl, x, y, z, radius);
		for (int a = 0; a < NAPALM_SAMPLES; a += 2) {
			double ang = a * (Math.PI * 2.0 / NAPALM_SAMPLES);
			double fx = x + Math.cos(ang) * radius * 2.0;
			double fy = y + 1 + rng.nextInt(3);
			double fz = z + Math.sin(ang) * radius * 2.0;
			puff(sl, large, fx, fy, fz, 2.0, 2.0, 2.0, 0.5f, 2);
		}
		hurtFire(sl, x, y, z, radius * 2.0);
	}

	private static void ringGas(ServerLevel sl, double x, double y, double z, double radius) {
		SimpleParticleType gas = MianbaosModernwarfareModParticleTypes.GASSMOKE_1.get();
		RandomSource rng = sl.random;
		sl.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 2.0f,
				0.85f + rng.nextFloat() * 0.15f);
		int mutations = 0;
		for (int a = 0; a < ANGLES; a++) {
			double ang = a * (Math.PI * 2.0 / ANGLES);
			double fx = x + Math.cos(ang) * radius * 2.0;
			double fy = y + 1 + rng.nextInt(3);
			double fz = z + Math.sin(ang) * radius * 2.0;
			puff(sl, gas, fx, fy, fz, 2.0, 2.0, 2.0, 0.5f, 2);
			mutations = scorchBox(sl, fx, fy, fz, false, mutations);
		}
		gasLiving(sl, x, y, z, Math.max(8.0, radius * 2.0), 3.0, 6.0);
		if (((int) radius) % 5 == 0) {
			blindShips(sl, x, y, z, Math.max(8.0, radius * 2.0), true);
		}
	}

	/** 面包火圈：近处把整盘烧满，远处沿半径扫一圈，宽度约 6 格。 */
	private static void scorchNapalm(ServerLevel sl, double x, double y, double z, double radius) {
		int mutations = 0;
		if (radius <= 3.0) {
			int limit = (int) (radius * 2.0) + 3;
			int limit2 = limit * limit;
			for (int xi = -limit; xi <= limit && mutations < NAPALM_MUTATIONS; xi++) {
				for (int zi = -limit; zi <= limit && mutations < NAPALM_MUTATIONS; zi++) {
					if (xi * xi + zi * zi > limit2) {
						continue;
					}
					for (int oy = -1; oy <= 2 && mutations < NAPALM_MUTATIONS; oy++) {
						if (paintAt(sl, x + xi, y + oy, z + zi, true)) {
							mutations++;
						}
					}
				}
			}
			return;
		}
		int start = ((int) radius * 17) % NAPALM_SAMPLES;
		for (int i = 0; i < NAPALM_SAMPLES && mutations < NAPALM_MUTATIONS; i++) {
			double ang = (start + i) * (Math.PI * 2.0 / NAPALM_SAMPLES);
			double cos = Math.cos(ang);
			double sin = Math.sin(ang);
			int painted = 0;
			for (int rad = -3; rad <= 2 && painted < 16 && mutations < NAPALM_MUTATIONS; rad++) {
				double dist = radius * 2.0 + rad;
				if (dist < 0.0) {
					continue;
				}
				double fx = x + cos * dist;
				double fz = z + sin * dist;
				for (int oy = -1; oy <= 2 && painted < 16 && mutations < NAPALM_MUTATIONS; oy++) {
					if (paintAt(sl, fx, y + oy, fz, true)) {
						painted++;
						mutations++;
					}
				}
			}
		}
	}

	private static boolean paintAt(ServerLevel sl, double x, double y, double z, boolean napalm) {
		BlockPos pos = BlockPos.containing(x, y, z);
		if (!FireSpreadHandler.chunkReady(sl, pos)) {
			return false;
		}
		return paint(sl, pos, napalm);
	}

	private static int scorchBox(ServerLevel sl, double x, double y, double z, boolean napalm, int mutations) {
		if (mutations >= MAX_MUTATIONS) {
			return mutations;
		}
		for (int ox = -2; ox <= 2; ox += 2) {
			for (int oy = -1; oy <= 2; oy++) {
				for (int oz = -2; oz <= 2; oz += 2) {
					if (mutations >= MAX_MUTATIONS) {
						return mutations;
					}
					BlockPos pos = BlockPos.containing(x + ox, y + oy, z + oz);
					if (!FireSpreadHandler.chunkReady(sl, pos)) {
						continue;
					}
					if (paint(sl, pos, napalm)) {
						mutations++;
					}
				}
			}
		}
		return mutations;
	}

	private static boolean paint(ServerLevel sl, BlockPos pos, boolean napalm) {
        if (paintingNoGrief || !com.yourname.radaraddon.destruction.WeaponDestructionService.mayAlterSurface(sl,pos)) return false;
		BlockState block = sl.getBlockState(pos);
		if (block.isAir()) {
			if (napalm && !sl.getBlockState(pos.below()).isAir()
					&& Blocks.FIRE.defaultBlockState().canSurvive(sl, pos)
					&& sl.random.nextFloat() < 0.25f) {
				sl.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
				return true;
			}
			return false;
		}
        if (napalm) {
            // Heat may accumulate through CBC, but cannot replace intact wood/stone with weaker material.
            return com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(sl,pos,4,false);
        }

		if (block.is(BlockTags.LEAVES)) {
			sl.setBlock(pos, MianbaosModernwarfareModBlocks.POISONED_LEAVES.get().defaultBlockState(), FLAGS);
			return true;
		}
		if (block.is(BlockTags.LOGS)) {
			sl.setBlock(pos, withAxis(block, MianbaosModernwarfareModBlocks.POISONED_LOG.get().defaultBlockState()), FLAGS);
			return true;
		}
		if (block.is(PLANTS)) {
			com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(sl,pos,2,false);
			return true;
		}
		return false;
	}

	private static BlockState withAxis(BlockState from, BlockState to) {
		if (from.hasProperty(BlockStateProperties.AXIS) && to.hasProperty(BlockStateProperties.AXIS)) {
			return to.setValue(BlockStateProperties.AXIS, from.getValue(BlockStateProperties.AXIS));
		}
		return to;
	}

	private static void hurtFire(ServerLevel sl, double x, double y, double z, double ring) {
		AABB box = new AABB(x - ring - 4, y - 4, z - ring - 4, x + ring + 4, y + 6, z + ring + 4);
		for (LivingEntity living : sl.getEntitiesOfClass(LivingEntity.class, box, e -> true)) {
			if (living.isInWater() || !living.isAlive()) {
				continue;
			}
			int hits = 0;
			double lx = living.getX();
			double ly = living.getY();
			double lz = living.getZ();
			for (int a = 0; a < NAPALM_SAMPLES; a++) {
				double ang = a * (Math.PI * 2.0 / NAPALM_SAMPLES);
				double fx = x + Math.cos(ang) * ring;
				double fz = z + Math.sin(ang) * ring;
				double dx = lx - fx;
				double dy = ly - (y + 2.0);
				double dz = lz - fz;
				if (dx * dx <= 16.0 && dz * dz <= 16.0 && dy >= -4.0 && dy <= 2.0) {
					hits++;
				}
			}
			if (hits <= 0) {
				continue;
			}
			living.hurt(sl.damageSources().inFire(), 5.0f);
			living.setSecondsOnFire(60);
		}
	}

	private static void gasLiving(ServerLevel sl, double x, double y, double z, double rx, double ry, double rz) {
		AABB box = new AABB(x - rx, y - ry, z - rz, x + rx, y + rz, z + rx);
		if (MianbaosModernwarfareModMobEffects.GAS.get() == null) {
			return;
		}
		int n = 0;
		for (Entity entity : sl.getEntities(null, box)) {
			if (n >= MAX_HURT) {
				break;
			}
			if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
				continue;
			}
			if (living instanceof Player player && (player.isCreative() || player.isSpectator())) {
				continue;
			}
			if (masked(living) || living.getType().is(NO_EFFECT)) {
				continue;
			}
			living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.GAS.get(), 400, 2, false, false));
			n++;
		}
	}

	private static boolean masked(LivingEntity living) {
		ItemStack hat = living.getItemBySlot(EquipmentSlot.HEAD);
		if (hat.isEmpty() || hat.getItem() == null) {
			return false;
		}
		ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(hat.getItem());
		if (id == null) {
			return false;
		}
		String path = id.getPath();
		return path.contains("gasmask") || path.contains("gas_mask");
	}

	private static void blindShips(ServerLevel sl, double x, double y, double z, double radius, boolean drain) {
		Vec3 center = new Vec3(x, y, z);
		long now = sl.getGameTime();
		for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, center, radius + 48.0, Double.NEGATIVE_INFINITY)) {
			if (ship == null || ship.id() <= 0L || ship.pos() == null) {
				continue;
			}
			double dx = ship.pos().x - x;
			double dz = ship.pos().z - z;
			double reach = radius + Math.max(ship.dx(), ship.dz()) * 0.5;
			if (dx * dx + dz * dz > reach * reach) {
				continue;
			}
			AiGasBlind.mark(ship.id(), now);
			if (drain) {
				AiCombatMass.drainGas(sl, ship.id(), null, center);
			}
		}
	}

	private static void puff(ServerLevel sl, SimpleParticleType type, double x, double y, double z,
			double vx, double vy, double vz, float speed, int count) {
		if (type == null) {
			return;
		}
		// Original /particle ... force reaches 512 blocks; do not hide napalm behind the former 128-block cutoff.
        double see = type == MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get() ? 512.0 : SEE;
        double see2 = see * see;
		Vec3 at = new Vec3(x, y, z);
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(at) > see2) {
				continue;
			}
			sl.sendParticles(player, type, true, x, y, z, count, vx, vy, vz, speed);
		}
	}

	private static boolean farCoord(double x, double z) {
		return Math.abs(x) > 8.0e6 || Math.abs(z) > 8.0e6;
	}
}
