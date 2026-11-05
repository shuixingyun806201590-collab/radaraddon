package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * IFF-1: every freshly fired munition a defender could engage (missiles / rockets / torpedoes, CIWS-trackable shells, other mods'
 * rounds included) gets the launcher hull's IFF stamp at its first join (LaunchIdentity.stampAtLaunch). LOWEST so the launch stamps of this mod and ShipAttackLog's
 * spawn hull are already on it. Reloaded entities keep the stamp they were saved with. Read-only on the round except that one key.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LaunchIffJoin {
	private LaunchIffJoin() {
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onJoin(EntityJoinLevelEvent ev) {
		if (ev.loadedFromDisk() || !(ev.getLevel() instanceof ServerLevel level)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Entity e = ev.getEntity();
		if (!worthStamping(e)) return;
		try {
			LaunchIdentity.stampAtLaunch(level, e);
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.warn("[iff] launch stamp failed for {}", e.getType(), ex);
		}
	}

	static boolean worthStamping(Entity e) {
		if (e == null || IncomingMunitionFilter.isInterceptor(e) || ApsInterceptorGuidance.isInterceptor(e)) return false;
		return RwrScan.isMunition(e) || FireControlShellTrace.isCiwsCannonShellType(e);
	}
}
