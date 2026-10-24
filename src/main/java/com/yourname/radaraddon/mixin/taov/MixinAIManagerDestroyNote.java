package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * Notes why TAOV gives up a campaign hull (OUT_OF_RANGE / NO_MASS / TIME_OUT) so the pool log line can say it
 * (user 10-24: "轰炸机编队有时候会被TAOV刷掉", the log only said "pooled"). Observation only, never cancels.
 * Woven into TAOV: no hard reference to radaraddon (CNF), reflection through the mod's ClassLoader.
 */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerDestroyNote {

	@Unique
	private static boolean radarNote$resolved;
	@Unique
	private static Method radarNote$note;

	@Inject(method = "sendDestructionMessage", at = @At("HEAD"), remap = false, require = 0)
	private void radar$noteDestroy(AIDestroyType type, CallbackInfo ci) {
		try {
			if (!radarNote$resolved) {
				radarNote$resolved = true;
				Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
						.map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
				ClassLoader cl = inst != null ? inst.getClass().getClassLoader() : Thread.currentThread().getContextClassLoader();
				radarNote$note = Class.forName("com.yourname.radaraddon.campaign.CampaignBodies", true, cl).getMethod("noteTaovDestroy", long.class, String.class);
			}
			if (radarNote$note == null) return;
			long id = ((AIManagerBlockEntity) (Object) this).getShipOrGroundID();
			radarNote$note.invoke(null, id, String.valueOf(type));
		} catch (Throwable ignored) {
		}
	}
}
