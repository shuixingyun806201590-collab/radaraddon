package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;

import com.yourname.radaraddon.bread.entity.SmokelauncherammoentityEntity;

public class SmokelauncherammoentityworkProcedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		if (entity instanceof SmokelauncherammoentityEntity _datEntSetI)
			_datEntSetI.getEntityData().set(SmokelauncherammoentityEntity.DATA_time, (int) ((entity instanceof SmokelauncherammoentityEntity _datEntI ? _datEntI.getEntityData().get(SmokelauncherammoentityEntity.DATA_time) : 0) + 1));
		int time = entity instanceof SmokelauncherammoentityEntity _datEntI ? _datEntI.getEntityData().get(SmokelauncherammoentityEntity.DATA_time) : 0;
		time = com.yourname.radaraddon.eo.OpticalObscurants.age(entity, time);
		if (entity instanceof SmokelauncherammoentityEntity smoke)
			smoke.getEntityData().set(SmokelauncherammoentityEntity.DATA_time, time);
		if (time % 8 == 0) {
			com.yourname.radaraddon.eo.OpticalObscurants.smoke(entity, time);
			SmokegrenadeexplodeProcedure.puffCloud(entity.level(), entity, time);
		}
		if (time >= 320) {
			if (!entity.level().isClientSide())
				entity.discard();
		}
	}
}
