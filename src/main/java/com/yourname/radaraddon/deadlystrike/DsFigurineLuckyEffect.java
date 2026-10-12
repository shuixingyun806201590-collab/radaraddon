package com.yourname.radaraddon.deadlystrike;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** 幸运儿。粒子由状态实例关掉，图标仍显示。 */
public final class DsFigurineLuckyEffect extends MobEffect {

	public DsFigurineLuckyEffect() {
		super(MobEffectCategory.BENEFICIAL, 0xF5D76E);
	}
}
