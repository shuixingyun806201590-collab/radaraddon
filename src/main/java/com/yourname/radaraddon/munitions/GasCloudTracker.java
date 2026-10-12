package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 面包毒气弹爆炸流程：持续毒雾 + 粒子，并对范围内 TAOV AI 船扣等效血。
 * 云状态在 {@link GasCloudSnap}，禁止再写内部类。
 */
public final class GasCloudTracker {

	public static final double RADIUS = 10.5;
	public static final int DURATION_TICKS = 400;
	private static final int MAX_CLOUDS = 32;
	private static final double PARTICLE_SEE = 384.0;
	private static final List<GasCloudSnap> CLOUDS = new ArrayList<>();

	private GasCloudTracker() {}

	public static void start(ServerLevel level, Vec3 center, @Nullable Entity source) {
		start(level, center, source, RADIUS);
	}

	public static void start(ServerLevel level, Vec3 center, @Nullable Entity source, double radius) {
		if (level == null || center == null) {
			return;
		}
		double r = Math.max(4.0, radius);
		if (CLOUDS.size() >= MAX_CLOUDS) {
			CLOUDS.remove(0);
		}
		CLOUDS.add(new GasCloudSnap(level.dimension(), center, r, DURATION_TICKS));
		level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRE_EXTINGUISH,
				SoundSource.BLOCKS, 2.0f, 0.85f);
		burstParticles(level, center, r, true);
		applyLiving(level, center, r);
		affectAiShips(level, true);
	}

	public static void tick(ServerLevel level) {
		if (CLOUDS.isEmpty() || level == null) {
			return;
		}
		Iterator<GasCloudSnap> it = CLOUDS.iterator();
		while (it.hasNext()) {
			GasCloudSnap c = it.next();
			if (!c.dim.equals(level.dimension())) {
				continue;
			}
			c.ticksLeft--;
			if (c.ticksLeft <= 0) {
				it.remove();
				continue;
			}
			if ((c.ticksLeft % 5) == 0) {
				applyLiving(level, c.center, c.radius);
			}
			if ((c.ticksLeft % 20) == 0) {
				burstParticles(level, c.center, c.radius, false);
				level.playSound(null, c.center.x, c.center.y, c.center.z, SoundEvents.FIRE_EXTINGUISH,
						SoundSource.BLOCKS, 1.2f, 0.75f + level.random.nextFloat() * 0.2f);
			}
		}
		affectAiShips(level, (level.getGameTime() % 10L) == 0L);
	}

	/** 多朵毒雾合成一艘船一次标记/一次扣血。 */
	private static void affectAiShips(ServerLevel level, boolean drain) {
		Set<Long> ships = new HashSet<>();
		for (GasCloudSnap c : CLOUDS) {
			if (!c.dim.equals(level.dimension())) {
				continue;
			}
			collectAiShips(level, c.center, c.radius, ships);
		}
		long now = level.getGameTime();
		for (Long id : ships) {
			if (id == null || id <= 0L) {
				continue;
			}
			AiGasBlind.mark(id, now);
			if (drain) {
				AiCombatMass.drainGas(level, id);
			}
		}
	}

	private static void collectAiShips(ServerLevel level, Vec3 center, double radius, Set<Long> out) {
		double r = Math.max(4.0, radius);
		for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, center, r + 48.0, Double.NEGATIVE_INFINITY)) {
			if (ship == null || ship.id() <= 0L) {
				continue;
			}
			double hitR = r + ship.maxDim() * 0.45;
			if (center.distanceToSqr(ship.pos()) > hitR * hitR) {
				continue;
			}
			if (!AiCombatMass.isTaovAi(ship.id())) {
				continue;
			}
			out.add(ship.id());
		}
	}

	public static boolean wearingGasMask(LivingEntity living) {
		if (living == null) {
			return false;
		}
		ItemStack helm = living.getItemBySlot(EquipmentSlot.HEAD);
		if (helm.isEmpty()) {
			return false;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(helm.getItem());
		if (id == null) {
			return false;
		}
		String path = id.getPath();
		return path.contains("gasmask") || path.contains("gas_mask");
	}

	private static void applyLiving(ServerLevel level, Vec3 center, double radius) {
		AABB box = new AABB(center, center).inflate(radius);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box, e -> true)) {
			if (living.distanceToSqr(center) > radius * radius) {
				continue;
			}
			if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
				continue;
			}
			if (wearingGasMask(living)) {
				continue;
			}
			if (MianbaosModernwarfareModMobEffects.GAS.get() != null) {
				living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.GAS.get(), 40, 1, false, false));
			}
		}
	}

	/**
	 * 对齐毒气地雷：定向 {@code gassmoke_1} + force 发包。弹头半径更大、速度更大（粒子贴图跟着放大）。
	 */
	private static void burstParticles(ServerLevel level, Vec3 center, double radius, boolean initial) {
		SimpleParticleType gas = MianbaosModernwarfareModParticleTypes.GASSMOKE_1.get();
		RandomSource rng = level.random;
		int samples = initial ? 48 : 22;
		double speed = radius >= 16.0 ? 22.0 : 10.0;
		double r2 = PARTICLE_SEE * PARTICLE_SEE;
		if (gas != null) {
			for (ServerPlayer player : level.players()) {
				if (player.distanceToSqr(center) > r2) {
					continue;
				}
				for (int i = 0; i < samples; i++) {
					double R = Mth.nextDouble(rng, 2.0, Math.max(4.0, radius * 0.55));
					double phi = rng.nextDouble() * Math.PI * 2.0;
					double theta = rng.nextDouble() * Math.PI;
					double dx = R * Math.sin(theta) * Math.cos(phi);
					double dy = R * Math.sin(theta) * Math.sin(phi);
					double dz = R * Math.cos(theta);
					double dis = Math.sqrt(dx * dx + dy * dy + dz * dz);
					if (dis < 1.0e-4) {
						continue;
					}
					level.sendParticles(player, gas, true,
							center.x + dx * 0.2, center.y + 0.4 + dy * 0.2, center.z + dz * 0.2,
							0, (dx / dis) * speed, (dy / dis) * speed, (dz / dis) * speed, 0.25);
				}
			}
			return;
		}
		level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, center.x, center.y + 0.4, center.z, samples,
				radius * 0.35, 0.8, radius * 0.35, 0.18);
	}
}
