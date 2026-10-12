package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;

public class Jamed_workProcedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		if (entity instanceof LivingEntity _livEnt0 && _livEnt0.hasEffect(MianbaosModernwarfareModMobEffects.TARGETPOINTERLOCKED.get())
				|| entity instanceof LivingEntity _livEnt1 && _livEnt1.hasEffect(MianbaosModernwarfareModMobEffects.RADAR_LOCKON.get())
				|| entity instanceof LivingEntity _livEnt2 && _livEnt2.hasEffect(MianbaosModernwarfareModMobEffects.RADARSCAN.get()) || entity instanceof LivingEntity _livEnt3 && _livEnt3.hasEffect(MobEffects.GLOWING)) {
			if (entity instanceof LivingEntity _entity)
				_entity.removeEffect(MianbaosModernwarfareModMobEffects.TARGETPOINTERLOCKED.get());
			if (entity instanceof LivingEntity _entity)
				_entity.removeEffect(MianbaosModernwarfareModMobEffects.RADAR_LOCKON.get());
			if (entity instanceof LivingEntity _entity)
				_entity.removeEffect(MianbaosModernwarfareModMobEffects.RADARSCAN.get());
			if (entity instanceof LivingEntity _entity)
				_entity.removeEffect(MobEffects.GLOWING);
		}
	}
}
