
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.RadarLockonwarningProcedure;

public class RadarLockonMobEffect extends MobEffect {
	public RadarLockonMobEffect() {
		super(MobEffectCategory.NEUTRAL, -6723841);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		RadarLockonwarningProcedure.execute(entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
