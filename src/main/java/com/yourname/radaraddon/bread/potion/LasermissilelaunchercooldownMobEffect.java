
package com.yourname.radaraddon.bread.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffect;

public class LasermissilelaunchercooldownMobEffect extends MobEffect {
	public LasermissilelaunchercooldownMobEffect() {
		super(MobEffectCategory.NEUTRAL, -52429);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
