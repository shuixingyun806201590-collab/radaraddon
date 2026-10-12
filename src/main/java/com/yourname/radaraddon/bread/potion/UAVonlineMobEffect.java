
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.procedures.UAVofflineProcedure;
import com.yourname.radaraddon.bread.procedures.UAVcallwork2Procedure;

public class UAVonlineMobEffect extends MobEffect {
	public UAVonlineMobEffect() {
		super(MobEffectCategory.NEUTRAL, -13369396);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		UAVcallwork2Procedure.execute(entity.level(), entity.getX(), entity.getY(), entity.getZ(), entity);
	}

	@Override
	public void removeAttributeModifiers(LivingEntity entity, AttributeMap attributeMap, int amplifier) {
		super.removeAttributeModifiers(entity, attributeMap, amplifier);
		UAVofflineProcedure.execute(entity.level(), entity.getX(), entity.getY(), entity.getZ(), entity);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
