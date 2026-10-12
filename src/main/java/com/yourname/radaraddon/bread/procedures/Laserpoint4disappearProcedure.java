package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.api.distmarker.Dist;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Minecraft;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public class Laserpoint4disappearProcedure {
	@SubscribeEvent
	public static void updateWorldTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.START)
			return;
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		Entity entity = minecraft.gameRenderer.getMainCamera().getEntity();
		if (level != null && entity != null) {
			Vec3 pos = entity.getPosition(minecraft.getPartialTick());
			execute(event, entity);
		}
	}

	public static void execute(Entity entity) {
		execute(null, entity);
	}

	private static void execute(@Nullable Event event, Entity entity) {
		if (entity == null)
			return;
		// 吊舱服务端光斑：禁止误删
		if (entity.getPersistentData().getBoolean("radaraddon_server_spot")) {
			entity.invulnerableTime = 20;
			return;
		}
		if (!entity.level().isClientSide())
			entity.discard();
		entity.invulnerableTime = 20;
	}
}
