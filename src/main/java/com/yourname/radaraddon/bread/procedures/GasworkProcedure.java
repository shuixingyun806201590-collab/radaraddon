package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.munitions.GasCloudTracker;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;

public class GasworkProcedure {
	public static void execute(LevelAccessor world, Entity entity) {
		if (!(entity instanceof LivingEntity living) || world == null) {
			return;
		}
		if (GasCloudTracker.wearingGasMask(living)) {
			return;
		}
		if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		if (!living.level().isClientSide()) {
			living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 1, false, false));
			living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 1, false, false));
			living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40, 2, false, false));
			double t = living.getPersistentData().getDouble("radaraddon_gas_tick") + 1;
			if (t >= 10) {
				living.getPersistentData().putDouble("radaraddon_gas_tick", 0);
				living.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
						.getHolderOrThrow(DamageTypes.MAGIC)), 1);
			} else {
				living.getPersistentData().putDouble("radaraddon_gas_tick", t);
			}
		}
	}
}
