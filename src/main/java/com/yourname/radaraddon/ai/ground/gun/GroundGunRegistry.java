package com.yourname.radaraddon.ai.ground.gun;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * GV-3: server tick for AI tank turrets. Runs at the END of the server tick (after the block-entity / entity ticks), so a
 * command reaches the TEL on its next tick (GroundGunnery.LEAD_S) and {@code fire()} uses the gun pose CBC fires with.
 * Steps tank builds ({@link GroundTankSpawner}), registers finished tanks, and ticks every gunnery. Until GV-4 drives the
 * gunnery ({@link #external}), an OP target from {@code /radar_gv3} is tracked here. Cleared on server stop.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundGunRegistry {
	/** Hull missing this long → forget the turret. */
	static final int DEAD_TICKS = 200;
	private static final Map<Long, GroundGunEntry> TANKS = new HashMap<>();

	private GroundGunRegistry() {}

	/** Puts a built tank's turret under fire control; also the entry point for GV-5 after its own spawn. */
	public static GroundGunEntry attach(ServerLevel level, long shipId, BlockPos telYard, @Nullable GroundBlueprint bp) {
		GroundGunEntry e = TANKS.get(shipId);
		if (e != null) {
			return e;
		}
		GroundGunSpec spec = GroundGunSpec.t72(bp == null ? null : bp.depression);
		GroundTurretMount mount = new GroundTurretMount(level, shipId, telYard, spec.yawSlewDps);
		e = new GroundGunEntry(level, mount, new GroundGunnery(mount, spec, shipId));
		TANKS.put(shipId, e);
		return e;
	}

	@Nullable
	public static GroundGunEntry get(long shipId) {
		return TANKS.get(shipId);
	}

	public static Collection<GroundGunEntry> all() {
		return Collections.unmodifiableCollection(TANKS.values());
	}

	/** GV-4 takes over: the registry keeps ticking the gunnery but no longer sets its target or fires. */
	public static void external(long shipId, boolean on) {
		GroundGunEntry e = TANKS.get(shipId);
		if (e != null) {
			e.external = on;
		}
	}

	/** GV-11: every registered turret (GroundTurretArmor's hit test walks them). */
	public static java.util.Collection<GroundGunEntry> entries() {
		return TANKS.values();
	}

	public static void forget(long shipId) {
		TANKS.remove(shipId);
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		GroundTankSpawner.tick();
		for (GroundTankBuild b : GroundTankSpawner.drainFinished()) {
			if (GroundTankSpawner.ok(b)) {
				// GV-12: a finished build is always a new hull, and TAOV reuses pooled ship ids — an entry under this id is the previous
				// hull's (its gun-out / ring-jam timers, external flag); attach() would hand that back (user 11-03: second tank never aimed)
				TANKS.remove(GroundTankSpawner.shipId(b));
				GroundBlueprint fbp = GroundTankSpawner.blueprintOf(b);
				// Guard cores own both native main-gun and auxiliary fire control; never attach the T72 controller too.
				if (fbp != null && com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.supports(fbp.name)) continue;
				if (fbp != null && (fbp.rcws() || fbp.unarmed() || fbp.stalker())) continue; // no CBC gunnery on IFVs or trucks
				attach(GroundTankSpawner.level(b), GroundTankSpawner.shipId(b), GroundTankSpawner.telYard(b),
						GroundTankSpawner.blueprintOf(b));
			}
		}
		for (Iterator<GroundGunEntry> it = TANKS.values().iterator(); it.hasNext(); ) {
			GroundGunEntry e = it.next();
			if (!e.mount.alive()) {
				if (++e.deadTicks > DEAD_TICKS) {
					it.remove();
				}
				continue;
			}
			e.deadTicks = 0;
			if (!e.external) {
				track(e);
			}
			e.gunnery.tick();
			if (!e.external && e.autoFire && e.gunnery.ready()) {
				e.gunnery.fire();
			}
		}
	}

	private static void track(GroundGunEntry e) {
		if (e.targetEntity != null) {
			Entity t = e.level.getEntity(e.targetEntity);
			if (t == null || !t.isAlive()) {
				e.targetEntity = null;
				e.gunnery.hold();
				return;
			}
			Vec3 p = t.position().add(0.0, t.getBbHeight() * 0.5, 0.0);
			Vec3 v = t.position().subtract(t.xo, t.yo, t.zo).scale(20.0);
			e.gunnery.aimAt(new double[] {p.x, p.y, p.z}, new double[] {v.x, v.y, v.z},
					Math.max(0.4, Math.max(t.getBbWidth(), t.getBbHeight()) * 0.5));
		} else if (e.targetPoint != null) {
			e.gunnery.aimAt(e.targetPoint, null);
		} else {
			e.gunnery.hold();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		TANKS.clear();
		GroundTankSpawner.clear();
	}
}
