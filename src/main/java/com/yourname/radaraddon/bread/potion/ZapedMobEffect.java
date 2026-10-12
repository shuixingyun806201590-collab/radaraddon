
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.Zaped_timeProcedure;

public class ZapedMobEffect extends MobEffect {
	public ZapedMobEffect() {
		super(MobEffectCategory.HARMFUL, -10969880);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		Zaped_timeProcedure.execute(entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
