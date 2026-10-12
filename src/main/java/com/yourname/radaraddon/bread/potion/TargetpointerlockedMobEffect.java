
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.TargetpointerlockedworkProcedure;
import com.yourname.radaraddon.bread.procedures.TargetpointerlockedwarningProcedure;

public class TargetpointerlockedMobEffect extends MobEffect {
	public TargetpointerlockedMobEffect() {
		super(MobEffectCategory.NEUTRAL, -10053121);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		TargetpointerlockedwarningProcedure.execute(entity.level(), entity.getX(), entity.getY(), entity.getZ(), entity);
	}

	@Override
	public void removeAttributeModifiers(LivingEntity entity, AttributeMap attributeMap, int amplifier) {
		super.removeAttributeModifiers(entity, attributeMap, amplifier);
		TargetpointerlockedworkProcedure.execute(entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
