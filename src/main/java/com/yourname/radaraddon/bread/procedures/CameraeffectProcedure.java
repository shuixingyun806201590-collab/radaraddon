package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon")
public class CameraeffectProcedure {

	@SubscribeEvent
	public static void onEntityTick(LivingEvent.LivingTickEvent event) {
		Entity entity = event.getEntity();
		if (!(entity instanceof Player)) return;
		entity.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(cap -> {
			boolean dirty = false;
			if (cap.camera_shake && cap.camera_shake_time > 0) {
				cap.camera_shake_time -= 1;
				dirty = true;
				if (cap.camera_shake_time <= 0) {
					cap.camera_shake_time = 0;
					cap.camera_shake = false;
					cap.nuclear_camera_shake = false;
				}
			}
			if (cap.flashed) {
				cap.flash_time -= 1.2;
				dirty = true;
				if (cap.flash_time <= 0) {
					cap.flash_time = 0;
					cap.flashed = false;
				}
			}
			if (cap.nuke_fog) {
				cap.nuke_fog_time -= 0.1;
				dirty = true;
				if (cap.nuke_fog_time <= 0) {
					cap.nuke_fog_time = 0;
					cap.nuke_fog = false;
				}
			}
			if (dirty && !entity.level().isClientSide()) {
				boolean ended = !cap.flashed && !cap.camera_shake && !cap.nuke_fog;
				if (ended || entity.tickCount % 8 == 0) {
					cap.syncPlayerVariables(entity);
				}
			}
		});
	}
}
