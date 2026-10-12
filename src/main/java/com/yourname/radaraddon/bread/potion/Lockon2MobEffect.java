
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.Lockon2warningProcedure;

public class Lockon2MobEffect extends MobEffect {
	public Lockon2MobEffect() {
		super(MobEffectCategory.HARMFUL, -65536);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		Lockon2warningProcedure.execute(entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
