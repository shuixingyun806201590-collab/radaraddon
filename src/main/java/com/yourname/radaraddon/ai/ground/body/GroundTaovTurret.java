package com.yourname.radaraddon.ai.ground.body;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * GV-9: brings up a TAOV structure turret on an AI hull the way TAOV does when its cannon controller starts, plus the one thing TAOV
 * gets wrong for a small hull:
 * <ol>
 * <li>the CBC mount ({@code taov$assemble}: CBC takes the gun from mount + 2 into a contraption; TAOV swallows the AssemblyException, so a
 * miss is explained by {@link GroundTurretProbe#mountWhy});</li>
 * <li>the {@code cannon_companion} whose left side is that mount ({@code pos.relative(leftDirection())}, the cell its own tick follows):
 * {@code assemble()} here, in the same call, rather than on its next tick;</li>
 * <li>the hull's TAOV {@code ai_manager} full-health mass ({@code initialMass}) set to the mass now. TAOV takes it at spawn, while gun and
 * turret are still blocks, and writes the ship off below {@code massDeadline} (0.75) of it ("no mass": players on it killed, discarded
 * 6 s later); both contraptions leave the VS mass: 26 of the 63 blocks of the T72 (41%). Same call = no ai_manager tick in between.
 * The mass is read as the ai_manager reads it ({@link #inertiaMass}); VS updates it in the same call as the block change (TAOV logs
 * "spawn … with mass" right after placing the schematic).</li>
 * </ol>
 * Companion and manager are TAOV classes reached by name (TAOV 0.7.2 compile jar / 0.7.21 in the pack). Server thread. Top-level class.
 */
public final class GroundTaovTurret {
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String COMPANION = "com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity";
	static final String MANAGER = "com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity";

	private GroundTaovTurret() {
	}

	/** GV-12: the mount's gun is assembled already (its blocks are in the CBC contraption, not over the mount). */
	public static boolean isAssembled(ServerLevel yard, BlockPos mount) {
		BlockEntity be = ExistingBlockEntities.get(yard, mount);
		return be instanceof ICannonAccess acc && acc.taov$isAssembled();
	}

	/** null = the gun is assembled (companion and mass steps are logged, not required); else why it is not. */
	@Nullable
	public static String bringUp(ServerLevel yard, Object ship, BlockPos mount, long shipId) {
		BlockEntity be = ExistingBlockEntities.get(yard, mount);
		if (!(be instanceof ICannonAccess acc)) {
			return GroundTurretProbe.mountWhy(be, yard, mount);
		}
		double before = inertiaMass(ship);
		if (!acc.taov$isAssembled()) {
			acc.taov$assemble();
		}
		if (!acc.taov$isAssembled() || GroundTurretProbe.mountGun(acc) == null) {
			return GroundTurretProbe.mountWhy(be, yard, mount);
		}
		String companion = companion(yard, ship, mount);
		double after = inertiaMass(ship);
		String managers = rebaseline(yard, ship, after);
		LOG.info("[GV-9] tank ship {}: mount {} assembled; companion {}; hull mass {} -> {} kg; TAOV full-health mass {}",
				shipId, mount.toShortString(), companion, Math.round(before), Math.round(after), managers);
		return null;
	}

	/**
	 * VS mass exactly as TAOV's ai_manager reads it ({@code OnShipBlockEntity.mass()} = {@code LoadedServerShip.getInertiaData().getMass()},
	 * also our MixinAIManagerCombatMass); NaN when the object is not a server ship. Not {@link VsPhysics#mass}: VS 2.3's {@code Ship} has no
	 * {@code getMass()}, so that helper answers its 100000 default (10-31 log: "hull mass 100000 -> 100000", initialMass set to 100 t and
	 * TAOV wrote the tank off 2 s later).
	 */
	public static double inertiaMass(@Nullable Object ship) {
		if (!(ship instanceof ServerShip s) || s.getInertiaData() == null) {
			return Double.NaN;
		}
		return s.getInertiaData().getMass();
	}

	/** Assembles the companion that follows {@code mount}; returns a short state for the log. */
	static String companion(ServerLevel yard, Object ship, BlockPos mount) {
		Class<?> cls = load(COMPANION);
		AABB box = VsPhysics.localBounds(ship);
		if (cls == null || box == null) {
			return cls == null ? "class missing" : "no hull box";
		}
		for (BlockPos p : cells(box)) {
			BlockEntity be = ExistingBlockEntities.get(yard, p);
			if (!cls.isInstance(be)) {
				continue;
			}
			try {
				Object left = be.getClass().getMethod("leftDirection").invoke(be);
				if (!(left instanceof Direction d) || !p.relative(d).equals(mount)) {
					continue;
				}
				Method assembled = be.getClass().getMethod("isAssembled");
				if (!Boolean.TRUE.equals(assembled.invoke(be))) {
					be.getClass().getMethod("assemble").invoke(be);
				}
				boolean ok = Boolean.TRUE.equals(assembled.invoke(be));
				return (ok ? "assembled at " : "did not assemble (TAOV logs Create's reason) at ") + p.toShortString();
			} catch (ReflectiveOperationException | RuntimeException e) {
				LOG.warn("[GV-9] companion at {} failed", p.toShortString(), e);
				return "failed at " + p.toShortString() + ": " + e;
			}
		}
		return "none beside the mount";
	}

	/** Sets {@code initialMass} of every TAOV ai_manager on the hull to {@code mass} (not when the mass is unreadable); a short state for the log. */
	public static String rebaseline(ServerLevel yard, Object ship, double mass) {
		Class<?> cls = load(MANAGER);
		AABB box = VsPhysics.localBounds(ship);
		if (cls == null || box == null || !(mass > 1.0) || !Double.isFinite(mass)) {
			LOG.warn("[GV-9] TAOV full-health mass not reset: {}", cls == null ? "ai_manager class missing" : box == null ? "no hull box" : "mass unreadable " + mass);
			return "not reset";
		}
		Field f;
		try {
			f = cls.getDeclaredField("initialMass");
			f.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("[GV-9] ai_manager initialMass not reachable: {}", e.toString());
			return "not reachable";
		}
		int n = 0;
		StringBuilder was = new StringBuilder();
		for (BlockPos p : cells(box)) {
			BlockEntity be = ExistingBlockEntities.get(yard, p);
			if (!cls.isInstance(be)) {
				continue;
			}
			try {
				was.append(was.length() == 0 ? "" : ",").append(Math.round(f.getDouble(be)));
				f.setDouble(be, mass);
				n++;
			} catch (IllegalAccessException | RuntimeException e) {
				LOG.warn("[GV-9] ai_manager at {}: initialMass not set: {}", p.toShortString(), e.toString());
			}
		}
		return n == 0 ? "not reset (no ai_manager)" : was + " -> " + Math.round(mass) + " kg on " + n + " ai_manager(s)";
	}

	private static Iterable<BlockPos> cells(AABB box) {
		return BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ));
	}

	@Nullable
	private static Class<?> load(String name) {
		try {
			return Class.forName(name);
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}
}
