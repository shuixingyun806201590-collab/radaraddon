
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.Jamed_workProcedure;

public class JamedMobEffect extends MobEffect {
	public JamedMobEffect() {
		super(MobEffectCategory.BENEFICIAL, -6684673);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		Jamed_workProcedure.execute(entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
