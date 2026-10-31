package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * User 10-31: the naval gun's firing sound is gone. The FIRE packet (flash, smoke ring, layered sound, shake) is sent from the
 * CBC fireShot redirect (MixinMountedBigCannonFire, require = 0, reflection bridge with swallowed failures), so any firing path that
 * misses it — or a bridge that never resolved — is silent with nothing in the log. A freshly fired naval shell is checked at the end
 * of its tick: when no FIRE went out near it, it is sent from the shell, and the first time that happens the log says so (the hook did
 * not run). Checking at tick end makes the order of CBC's shoot / addFreshEntity irrelevant (no double report). Recoil stays on the
 * hook (it needs the cannon). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NavalFireFxFallback {

	/** A shell older than this or loaded from disk is not a new shot (chunk reloads, far-flight tickets). */
	static final int MAX_AGE = 1;
	/** The hook's FIRE point is the shell itself; a few blocks covers shipyard-to-world rounding. */
	static final double SAME_SHOT = 12.0;
	static final int MAX_PENDING = 64;
	private static final List<NavalFireFxPending> PENDING = new ArrayList<>();
	private static boolean logged;

	private NavalFireFxFallback() {}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		Entity shell = event.getEntity();
		if (!NavalCannonIds.isNavalProjectile(shell) || shell.tickCount > MAX_AGE || PENDING.size() >= MAX_PENDING) {
			return;
		}
		PENDING.add(new NavalFireFxPending(level, shell, level.getGameTime()));
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
			return;
		}
		List<NavalFireFxPending> due = new ArrayList<>(PENDING);
		PENDING.clear();
		for (NavalFireFxPending p : due) {
			ServerLevel level = p.level();
			Entity shell = p.shell();
			Vec3 world = BlastWorldPoint.worldOrNull(level, shell.position());
			if (world == null || NavalGunFx.firedNear(level, world, SAME_SHOT)) {
				continue;
			}
			Vec3 v = shell.getDeltaMovement();
			NavalGunFx.send(level, NavalGunFxKinds.FIRE, 0, shell.position(), v, (float) v.length());
			if (!logged) {
				logged = true;
				RadarAddonMod.LOGGER.warn("[NavalFx] {} fired without the cannon fireShot hook sending FIRE; sent from the shell instead "
						+ "(once per session; recoil only comes from the hook)", shell.getType().toShortString());
			}
		}
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		PENDING.clear();
	}
}
