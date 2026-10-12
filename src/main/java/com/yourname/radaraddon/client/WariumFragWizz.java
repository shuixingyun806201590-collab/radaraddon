package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WariumFragEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Warium {@code ProjectileWizzProcedure}: flyby whistle when a fragment passes within 15 blocks.
 * Top-level EventBus class — no inner types.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WariumFragWizz {

	private WariumFragWizz() {}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.START) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.gameRenderer == null) return;
		Entity cam = mc.gameRenderer.getMainCamera().getEntity();
		if (cam == null) return;
		Vec3 eye = cam.getEyePosition(mc.getPartialTick());
		AABB box = new AABB(eye, eye).inflate(15.0);
		for (WariumFragEntity frag : level.getEntitiesOfClass(WariumFragEntity.class, box)) {
			if (frag.getPersistentData().getBoolean("Passed")) continue;
			if (frag.getDeltaMovement().lengthSqr() < 0.25) continue;
			frag.getPersistentData().putBoolean("Passed", true);
			SoundEvent snd = switch (level.random.nextInt(3)) {
				case 0 -> ModSounds.WARIUM_WIZZ1.get();
				case 1 -> ModSounds.WARIUM_WIZZ2.get();
				default -> ModSounds.WARIUM_WIZZ3.get();
			};
			level.playLocalSound(frag.getX(), frag.getY(), frag.getZ(), snd, SoundSource.NEUTRAL,
					1.6F, 0.9F + level.random.nextFloat() * 0.25F, false);
		}
	}
}
