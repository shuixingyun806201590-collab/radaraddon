package com.radarprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

/**
 * Optional lookups by reflection: VS ship id of a block / point, TAOV "is AI" and HP bar. Each part resolves once; a
 * missing mod or a changed signature only turns that field into null in the probe file (the reason is logged once).
 */
public final class ProbeReflect {
	private ProbeReflect() {}

	// ---- Valkyrien Skies -------------------------------------------------------------------------------------------
	private static boolean vsTried;
	private static Method vsShipManagingPos;
	private static Method vsShipObjectWorld;
	private static Method vsShipsIntersecting;
	private static Method shipGetId;

	private static synchronized void vs() {
		if (vsTried) return;
		vsTried = true;
		if (!ModList.get().isLoaded("valkyrienskies")) return;
		try {
			Class<?> utils = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt");
			for (Method m : utils.getMethods()) {
				Class<?>[] p = m.getParameterTypes();
				if (m.getName().equals("getShipManagingPos") && p.length == 2 && p[0] == Level.class && p[1] == BlockPos.class) {
					vsShipManagingPos = m;
				}
				if (m.getName().equals("getShipObjectWorld") && p.length == 1 && p[0] == ServerLevel.class) {
					vsShipObjectWorld = m;
				}
				if (m.getName().equals("getShipsIntersecting") && p.length == 2 && p[0] == Level.class
						&& p[1] == net.minecraft.world.phys.AABB.class) {
					vsShipsIntersecting = m;
				}
			}
			shipGetId = Class.forName("org.valkyrienskies.core.api.ships.Ship").getMethod("getId");
		} catch (Throwable t) {
			RadarProbe.LOGGER.warn("[radarprobe] VS lookups unavailable: {}", t.toString());
		}
	}

	/** VS ship id managing this block (shipyard coordinates), 0 = none / unknown. */
	public static long shipAt(Level level, BlockPos pos) {
		vs();
		if (vsShipManagingPos == null || shipGetId == null || level == null || pos == null) return 0L;
		try {
			Object ship = vsShipManagingPos.invoke(null, level, pos);
			return ship == null ? 0L : idOf(ship);
		} catch (Throwable t) {
			return 0L;
		}
	}

	private static long idOf(Object ship) throws Exception {
		Object id = shipGetId.invoke(ship);
		return id instanceof Number n ? n.longValue() : 0L;
	}

	/** Ids of VS ships whose world box meets {@code box} (at most {@code max}). */
	public static long[] shipsIntersecting(Level level, net.minecraft.world.phys.AABB box, int max) {
		long[] found = vsShipsIntersecting(level, box, max);
		// 1.1.4: on the 11-03 server the VS call returned nothing for every blast (shipsNear always [], so no taov_hp at all,
		// even for a P-800 inside ship 1609's box); Early Warning's own ship list + world boxes is the fallback.
		return found.length > 0 ? found : ewShipsIntersecting(level, box, max);
	}

	private static boolean ewTried;
	private static Method ewAllShips, ewWorldBounds, ewShipId;

	private static synchronized boolean ew() {
		if (ewTried) return ewAllShips != null;
		ewTried = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			Class<?> vs = Class.forName("com.yourname.radaraddon.vs2.VsPhysics", true, cl);
			ewWorldBounds = vs.getMethod("worldBounds", Object.class);
			ewShipId = vs.getMethod("shipId", Object.class);
			ewAllShips = vs.getMethod("allShips", Level.class);
			return true;
		} catch (Throwable t) {
			ewAllShips = null;
			RadarProbe.LOGGER.warn("[radarprobe] Early Warning ship list unavailable: {}", t.toString());
			return false;
		}
	}

	static long[] ewShipsIntersecting(Level level, net.minecraft.world.phys.AABB box, int max) {
		if (level == null || box == null || !ew()) return new long[0];
		try {
			Object all = ewAllShips.invoke(null, level);
			if (!(all instanceof Iterable<?> ships)) return new long[0];
			long[] out = new long[max];
			int n = 0;
			for (Object ship : ships) {
				if (n >= max) break;
				Object b = ewWorldBounds.invoke(null, ship);
				if (!(b instanceof net.minecraft.world.phys.AABB wb) || !wb.intersects(box)) continue;
				Object id = ewShipId.invoke(null, ship);
				if (id instanceof Number num && num.longValue() > 0L) out[n++] = num.longValue();
			}
			return java.util.Arrays.copyOf(out, n);
		} catch (Throwable t) {
			return new long[0];
		}
	}

	private static long[] vsShipsIntersecting(Level level, net.minecraft.world.phys.AABB box, int max) {
		vs();
		if (vsShipsIntersecting == null || shipGetId == null || level == null || box == null) return new long[0];
		try {
			Object it = vsShipsIntersecting.invoke(null, level, box);
			if (!(it instanceof Iterable<?> ships)) return new long[0];
			long[] out = new long[max];
			int n = 0;
			for (Object ship : ships) {
				if (n >= max) break;
				long id = idOf(ship);
				if (id > 0L) out[n++] = id;
			}
			return java.util.Arrays.copyOf(out, n);
		} catch (Throwable t) {
			return new long[0];
		}
	}

	/** Loaded VS ship object by id, or null. */
	public static Object loadedShip(ServerLevel level, long id) {
		vs();
		if (level == null || id <= 0L) return null;
		if (vsShipObjectWorld == null) return ewShipById(level, id);
		try {
			Object world = vsShipObjectWorld.invoke(null, level);
			Object loaded = world.getClass().getMethod("getLoadedShips").invoke(world);
			Object found = loaded.getClass().getMethod("getById", long.class).invoke(loaded, id);
			if (found instanceof Optional<?> o) found = o.orElse(null);
			return found != null ? found : ewShipById(level, id);
		} catch (Throwable t) {
			return ewShipById(level, id);
		}
	}

	private static Method ewShipByIdM;

	/** 1.1.7: Early Warning's VsPhysics.shipById (11-04: the VS getLoadedShips().getById path found no ship for any HP read). */
	static Object ewShipById(ServerLevel level, long id) {
		if (level == null || id <= 0L || !ew()) return null;
		try {
			if (ewShipByIdM == null) {
				ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
				ewShipByIdM = Class.forName("com.yourname.radaraddon.vs2.VsPhysics", true, cl).getMethod("shipById", Level.class, long.class);
			}
			return ewShipByIdM.invoke(null, level, id);
		} catch (Throwable t) {
			return null;
		}
	}

	// ---- TAOV ------------------------------------------------------------------------------------------------------
	private static boolean taovTried;
	private static Object aiManager;
	private static Method isAi;
	private static Method networkGet;
	private static Class<?> networkClass;
	private static Method attachedData;
	private static Method bbGet;
	private static Object aiInfoAddr;
	private static Field hpRemain;
	private static Method hpRemainGetter;
	/** 1.1.5: why the HP bar could not be read (11-04 log: 58 taov_hp lines, all before/after null). Each reason once. */
	private static final java.util.Set<String> HP_WHY_SENT = java.util.concurrent.ConcurrentHashMap.newKeySet();

	static void hpWhy(String why) {
		if (why != null && HP_WHY_SENT.size() < 32 && HP_WHY_SENT.add(why)) ProbeWriter.emit(Json.of("taov_hp_diag").s("why", why));
	}

	private static synchronized void taov() {
		if (taovTried) return;
		taovTried = true;
		if (!taovLoaded()) return;
		try {
			Class<?> server = Class.forName("com.verr1.taov.unstable.AIServer");
			aiManager = server.getField("MANAGER").get(null);
			if (aiManager != null) isAi = aiManager.getClass().getMethod("isAI", long.class);
		} catch (Throwable t) {
			hpWhy("isAI unavailable: " + t);
		}
		try {
			networkClass = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
			Class<?> bb = Class.forName("com.verr1.taov.unstable.ai.core.Blackboard");
			Class<?> addr = Class.forName("com.verr1.taov.unstable.ai.core.Address");
			Class<?> vehicle = Class.forName("com.verr1.taov.foundation.data.battles.AIVehicleBlackboard");
			try {
				networkGet = networkClass.getMethod("get", Class.forName("org.valkyrienskies.core.api.ships.ServerShip"));
			} catch (NoSuchMethodException none) {
				hpWhy("AIBlockNetwork.get(ServerShip) missing; using ship.getAttachment");
			}
			attachedData = networkClass.getMethod("getAttachedData");
			bbGet = bb.getMethod("get", addr);
			aiInfoAddr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils").getField("AI_INFO").get(null);
			try {
				hpRemain = vehicle.getField("hpRemain");
			} catch (NoSuchFieldException notPublic) {
				try {
					hpRemain = vehicle.getDeclaredField("hpRemain");
					hpRemain.setAccessible(true);
				} catch (Throwable t2) {
					hpRemainGetter = vehicle.getMethod("getHpRemain");
				}
			}
		} catch (Throwable t) {
			hpWhy("HP bar classes unavailable: " + t);
		}
	}

	/** TAOV's modid is taov_core (1.1.0 checked "taov", so the session said taov=no and no taov_hp was ever written). */
	public static boolean taovLoaded() {
		ModList m = ModList.get();
		return m != null && (m.isLoaded("taov_core") || m.isLoaded("taov"));
	}

	/** 1 = TAOV AI ship, 0 = not, -1 = unknown. */
	public static int taovAi(long shipId) {
		taov();
		if (isAi == null || shipId <= 0L) return -1;
		try {
			return Boolean.TRUE.equals(isAi.invoke(aiManager, shipId)) ? 1 : 0;
		} catch (Throwable t) {
			return -1;
		}
	}

	/** TAOV HP bar (0..1) on that ship's AI network, or NaN (the reason goes once to taov_hp_diag). */
	public static double taovHp(ServerLevel level, long shipId) {
		taov();
		if (attachedData == null || (hpRemain == null && hpRemainGetter == null)) return Double.NaN;
		Object ship = loadedShip(level, shipId);
		if (ship == null) { hpWhy("ship not loaded (VS getLoadedShips().getById)"); return Double.NaN; }
		try {
			Object net = networkGet != null ? networkGet.invoke(null, ship) : null;
			if (net == null) {
				Method att = ship.getClass().getMethod("getAttachment", Class.class);
				net = att.invoke(ship, networkClass);
			}
			if (net == null) { hpWhy("ship has no AIBlockNetwork attachment"); return Double.NaN; }
			Object info = bbGet.invoke(attachedData.invoke(net), aiInfoAddr);
			if (info == null) { hpWhy("AIBlockNetwork has no AI_INFO"); return Double.NaN; }
			Object v = hpRemain != null ? hpRemain.get(info) : hpRemainGetter.invoke(info);
			if (!(v instanceof Number n)) { hpWhy("hpRemain not a number: " + v); return Double.NaN; }
			return n.doubleValue();
		} catch (Throwable t) {
			Throwable c = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
			hpWhy("read failed: " + c);
			return Double.NaN;
		}
	}

	// ---- Early Warning combat-mass ledger ------------------------------------------------------------------------------
	private static boolean ledgerTried;
	private static Method ewEffectiveMass;
	private static Field ewHpSpan;
	static final double LEDGER_PROBE_MASS = 1.0e12;

	private static synchronized boolean ledger() {
		if (ledgerTried) return ewEffectiveMass != null;
		ledgerTried = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			Class<?> m = Class.forName("com.yourname.radaraddon.munitions.AiCombatMass", true, cl);
			ewEffectiveMass = m.getMethod("effectiveMass", long.class, double.class);
			try {
				ewHpSpan = m.getDeclaredField("HP_SPAN");
				ewHpSpan.setAccessible(true);
			} catch (Throwable noSpan) {
				ewHpSpan = null;
			}
			return true;
		} catch (Throwable t) {
			ewEffectiveMass = null;
			hpWhy("Early Warning AiCombatMass unavailable: " + t);
			return false;
		}
	}

	/** What Early Warning has booked against this ship (its own ledger, same units as the HP span); NaN = unknown. */
	public static double ewDebit(long shipId) {
		if (shipId <= 0L || !ledger()) return Double.NaN;
		try {
			Object v = ewEffectiveMass.invoke(null, shipId, LEDGER_PROBE_MASS);
			return v instanceof Number n ? Math.max(0.0, LEDGER_PROBE_MASS - n.doubleValue()) : Double.NaN;
		} catch (Throwable t) {
			return Double.NaN;
		}
	}

	/** The HP span TAOV reported to Early Warning for this ship (bar total), NaN = not reported. */
	public static double ewSpan(long shipId) {
		if (shipId <= 0L || !ledger() || ewHpSpan == null) return Double.NaN;
		try {
			Object map = ewHpSpan.get(null);
			Object v = map instanceof java.util.Map<?, ?> m ? m.get(shipId) : null;
			return v instanceof Number n ? n.doubleValue() : Double.NaN;
		} catch (Throwable t) {
			return Double.NaN;
		}
	}

	// ---- Early Warning (radaraddon) ---------------------------------------------------------------------------------
	/** The build line Early Warning prints is copied by the log tap; here only whether it is loaded and its version. */
	public static String radaraddonVersion() {
		try {
			return ModList.get().getModContainerById("radaraddon").map(c -> c.getModInfo().getVersion().toString()).orElse("absent");
		} catch (Throwable t) {
			return "unknown";
		}
	}
}
