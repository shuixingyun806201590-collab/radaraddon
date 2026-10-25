package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;
import org.joml.Vector3d;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * 把机体积木热写进船上的 TAOV ai_flight / ai_air / ai_manager / ai_weapon。
 * ClassLoader 反射，不硬引用 TAOV 类型。
 */
public final class DsTaovTuneApply {

	private static final String TAOV = "taov_core";
	private static final String NET = "com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork";
	private static final String FLIGHT = "com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity";
	private static final String AIR = "com.verr1.taov.blocks.ai_air.AIAirBlockEntity";
	private static final String MANAGER = "com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity";
	private static final String WEAPON = "com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity";
	private static final String WEAPON_EX = "com.verr1.taov.experimental_ai.weapon.block.ExperimentalAIWeaponBlockEntity";
	private static final String WEAPON_ENUM = "com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum";
	private static final String WEAPON_ENUM_EX = "com.verr1.taov.experimental_ai.weapon.ui.ExperimentalAirWeaponType";

	private static boolean resolved;
	private static boolean present;
	private static Method networkGet;
	private static Method forEachObject;
	private static Class<?> flightClz;
	private static Class<?> airClz;
	private static Class<?> managerClz;
	private static Class<?> weaponClz;
	private static Class<?> weaponExClz;

	private DsTaovTuneApply() {
	}

	public static void apply(ServerLevel level, long shipId, DsGraphProgram program) {
		if (!ensure() || level == null || shipId <= 0L || program == null || program.isEmpty()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(level, shipId);
		}
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) {
			loaded = ship;
		}
		if (loaded == null) {
			return;
		}
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return;
		}
		if (net == null) {
			return;
		}
		for (DsGraphNode node : program.copyNodes()) {
			if (node == null || node.kind == null || !node.kind.tune()) {
				continue;
			}
			node.ensureTune();
			float[] t = node.tune;
			if (t == null) {
				continue;
			}
			if (node.kind == DsNodeKind.CFG_FLIGHT) {
				each(net, flightClz, be -> writeFlight(be, t));
			} else if (node.kind == DsNodeKind.CFG_AIR) {
				each(net, airClz, be -> writeAir(be, t));
			} else if (node.kind == DsNodeKind.CFG_SURVIVE) {
				each(net, managerClz, be -> writeSurvive(be, t));
			} else if (node.kind == DsNodeKind.CFG_WEAPON) {
				int kind = DsTuneSheet.clampWeapon(node.arg0);
				if (kind == 7 || kind == 8 || kind == 11) {
					continue;
				}
				each(net, weaponClz, be -> writeWeapon(be, kind, t, false));
				each(net, weaponExClz, be -> writeWeapon(be, kind, t, true));
			} else if (node.kind == DsNodeKind.CFG_LOADOUT) {
				writeLoadout(net, t);
			}
		}
		float speed = program.knob(DsNodeKind.CFG_SPEED, Float.NaN);
		if (Float.isFinite(speed) && speed > 0.0f) {
			writeSpeed(net, speed);
		}
		float ammo = program.knob(DsNodeKind.CFG_AMMO, Float.NaN);
		if (Float.isFinite(ammo)) {
			writeAmmo(net, ammo);
		}
		float wep = program.knob(DsNodeKind.CFG_WEPKIND, Float.NaN);
		if (Float.isFinite(wep)) {
			writeWepKind(net, DsTuneSheet.clampWeapon(Math.round(wep)));
		}
		if (DsGraphProgram.looksLikeAgm(program)) {
			writeAmmo(net, 0);
		}
		float yaw = program.knob(DsNodeKind.CFG_YAW_RATE, Float.NaN);
		if (Float.isFinite(yaw)) {
			float omega = com.yourname.radaraddon.compat.taov.TaovFlightEnvelope.yawOmegaOfKnob(yaw);
			each(net, flightClz, be -> {
				try {
					Method m = find(be.getClass(), "setMaxYawOmega", double.class);
					if (m != null) {
						m.invoke(be, (double) omega);
					}
				} catch (Throwable ignored) {
				}
			});
		}
		float pitch = program.knob(DsNodeKind.CFG_PITCH_RATE, Float.NaN);
		// 0 = "关"（节点面板如此显示）：不写，留蓝图值。TAOV 偏航/横滚上限 = 偏航·wm/俯仰、twist·wm/俯仰，
		// 旧写法 0.05 让二者 ×20 / ×160（TK-006，10-25 反编译）。
		float pitchOmega = Float.isFinite(pitch) ? com.yourname.radaraddon.compat.taov.TaovFlightEnvelope.pitchOmegaOfKnob(pitch) : Float.NaN;
		if (Float.isFinite(pitchOmega)) {
			float omega = pitchOmega;
			each(net, flightClz, be -> {
				try {
					Method m = find(be.getClass(), "setMaxPitchOmega", double.class);
					if (m != null) {
						m.invoke(be, (double) omega);
					}
				} catch (Throwable ignored) {
				}
			});
		}
	}

	/**
	 * PL-008 ACM energy binding: write ai_flight max yaw/pitch omega (same setters as the CFG_YAW_RATE /
	 * CFG_PITCH_RATE knobs above; values already in TAOV omega units, see AcmTurnLimit). Non-finite values skipped.
	 */
	public static void writeTurnOmega(ServerLevel level, long shipId, double yawOmega, double pitchOmega) {
		Object net = flightNetwork(level, shipId);
		if (net == null) {
			return;
		}
		if (Double.isFinite(yawOmega)) {
			each(net, flightClz, be -> setDouble(be, "setMaxYawOmega", yawOmega));
		}
		if (Double.isFinite(pitchOmega)) {
			each(net, flightClz, be -> setDouble(be, "setMaxPitchOmega", pitchOmega));
		}
	}

	/**
	 * PL-008 ACM: the ship's current ai_flight {yawOmega, pitchOmega} before ACM limits it, so leaving ACM can put
	 * it back. NaN where TAOV exposes no getter (getMaxYawOmega / maxYawOmega) or the ship has no ai_flight.
	 */
	public static double[] readTurnOmega(ServerLevel level, long shipId) {
		double[] out = new double[]{Double.NaN, Double.NaN};
		Object net = flightNetwork(level, shipId);
		if (net == null) {
			return out;
		}
		each(net, flightClz, be -> {
			if (Double.isNaN(out[0])) {
				out[0] = getDouble(be, "getMaxYawOmega", "maxYawOmega");
			}
			if (Double.isNaN(out[1])) {
				out[1] = getDouble(be, "getMaxPitchOmega", "maxPitchOmega");
			}
		});
		return out;
	}

	private static Object flightNetwork(ServerLevel level, long shipId) {
		if (!ensure() || level == null || shipId <= 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(level, shipId);
		}
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) {
			loaded = ship;
		}
		if (loaded == null) {
			return null;
		}
		try {
			return networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void setDouble(Object be, String setter, double v) {
		try {
			Method m = find(be.getClass(), setter, double.class);
			if (m != null) {
				m.invoke(be, v);
			}
		} catch (Throwable ignored) {
		}
	}

	private static double getDouble(Object be, String... getters) {
		for (String g : getters) {
			try {
				Method m = be.getClass().getMethod(g);
				Object v = m.invoke(be);
				if (v instanceof Number) {
					double d = ((Number) v).doubleValue();
					if (Double.isFinite(d)) {
						return d;
					}
				}
			} catch (Throwable ignored) {
			}
		}
		return Double.NaN;
	}

	private static void writeSpeed(Object net, float speed) {
		float[] t = new float[]{speed};
		each(net, flightClz, be -> {
			d(be, "setIdealSpeed", t, 0);
			d(be, "setSpeed", t, 0);
		});
		each(net, airClz, be -> d(be, "setSpeed", t, 0));
	}

	private static void writeAmmo(Object net, float ammo) {
		float[] t = new float[]{ammo};
		each(net, weaponClz, be -> i(be, "setMaxRemains", t, 0));
		each(net, weaponExClz, be -> i(be, "setMaxRemains", t, 0));
	}

	private static void writeWepKind(Object net, int kind) {
		if (kind == 7 || kind == 8 || kind == 11) {
			return;
		}
		each(net, weaponClz, be -> writeWeaponKindOnly(be, kind, false));
		each(net, weaponExClz, be -> writeWeaponKindOnly(be, kind, true));
	}

	private static void writeFlight(Object be, float[] t) {
		d(be, "setGeneralGain", t, 0);
		d(be, "setGainYaw", t, 1);
		d(be, "setGainPitch", t, 2);
		d(be, "setGainAggressiveRoll", t, 3);
		d(be, "setGainLevelingRoll", t, 4);
		d(be, "setAngleTolerance", t, 5);
		d(be, "setMaxTwistOmega", t, 6);
		d(be, "setMaxYawOmega", t, 7);
		d(be, "setMaxPitchOmega", t, 8);
		d(be, "setIdealSpeed", t, 9);
		d(be, "setSpeed", t, 9);
		d(be, "setMaxDeltaVelocity", t, 10);
		d(be, "setGainVelocity", t, 11);
		d(be, "setW2vExtraDrag", t, 12);
		d(be, "setBasicFwdDrag", t, 13);
		b(be, "setManual", false);
	}

	private static void writeAir(Object be, float[] t) {
		d(be, "setSpeed", t, 0);
		b(be, "setDive", on(t, 1));
		d(be, "setLeaveDistance", t, 2);
		d(be, "setLeaveHeight", t, 3);
		d(be, "setCloseFlatRate", t, 4);
		d(be, "setCloseDiveRate", t, 5);
		d(be, "setCloseFlatHeight", t, 6);
		d(be, "setCloseDiveHeight", t, 7);
		d(be, "setFinalHeight", t, 8);
		d(be, "setAttackSafeHeight", t, 9);
		d(be, "setEscapeSafeHeight", t, 10);
		d(be, "setAttackAggressiveStart", t, 11);
		d(be, "setAttackPassiveStart", t, 12);
		d(be, "setEvadeOmegaMin", t, 13);
		d(be, "setEvadeOmegaMax", t, 14);
		d(be, "setEvadeChangeChance", t, 15);
		d(be, "setHeuristicDist", t, 16);
		d(be, "setClosingSoftenPower", t, 17);
		d(be, "setMinRw", t, 18);
		d(be, "setMaxRw", t, 19);
		d(be, "setPvtDegree", t, 20);
		d(be, "setChaseSafeDistance", t, 21);
		d(be, "setChaseLeaveDistance", t, 22);
		d(be, "setChaseLeaveHeight", t, 23);
	}

	private static void writeSurvive(Object be, float[] t) {
		d(be, "setMassDamageThreshold", t, 0);
		d(be, "setMassDeadline", t, 1);
		d(be, "setBuoyancyFactor", t, 2);
		d(be, "setExpireDistance", t, 3);
		i(be, "setLifetime", t, 4);
		d(be, "setExplosionResistanceNerf", t, 5);
		d(be, "setArmorResistanceNerf", t, 6);
		i(be, "setProtectionDuration", t, 7);
		b(be, "setShouldAddProtection", on(t, 8));
		b(be, "setShouldTrackStuck", on(t, 9));
		b(be, "setShouldGenerateLoot", on(t, 10));
	}

	private static void writeLoadout(Object net, float[] t) {
		if (t == null || t.length < 1) {
			return;
		}
		each(net, flightClz, be -> {
			d(be, "setIdealSpeed", t, 0);
			d(be, "setSpeed", t, 0);
		});
		each(net, airClz, be -> d(be, "setSpeed", t, 0));
		if (t.length < 3) {
			return;
		}
		int kind = DsTuneSheet.clampWeapon(Math.round(t[1]));
		if (kind == 7 || kind == 8) {
			return;
		}
		float[] weapon = new float[10];
		weapon[3] = t[2];
		each(net, weaponClz, be -> {
			writeWeaponKindOnly(be, kind, false);
			i(be, "setMaxRemains", weapon, 3);
		});
		each(net, weaponExClz, be -> {
			writeWeaponKindOnly(be, kind, true);
			i(be, "setMaxRemains", weapon, 3);
		});
	}

	private static void writeWeaponKindOnly(Object be, int kind, boolean experimental) {
		if (DsTuneSheet.ourWeapon(kind)) {
			return;
		}
		if (experimental) {
			setEnum(be, "setWeaponType", WEAPON_ENUM_EX, DsTuneSheet.taovWeaponName(kind),
					DsTuneSheet.taovWeaponId(kind));
			s(be, "setDefinitionId", DsTuneSheet.taovWeaponId(kind));
		} else {
			setEnum(be, "setCurrentWeapon", WEAPON_ENUM, DsTuneSheet.taovWeaponName(kind), "");
		}
	}

	private static void writeWeapon(Object be, int kind, float[] t, boolean experimental) {
		if (!DsTuneSheet.ourWeapon(kind)) {
			if (experimental) {
				setEnum(be, "setWeaponType", WEAPON_ENUM_EX, DsTuneSheet.taovWeaponName(kind),
						DsTuneSheet.taovWeaponId(kind));
				s(be, "setDefinitionId", DsTuneSheet.taovWeaponId(kind));
			} else {
				setEnum(be, "setCurrentWeapon", WEAPON_ENUM, DsTuneSheet.taovWeaponName(kind), "");
			}
		}
		i(be, "setLifeTime", t, 0);
		d(be, "setMuzzleVelocity", t, 1);
		d(be, "setSpread", t, 2);
		i(be, "setMaxRemains", t, 3);
		i(be, "setFireCooldown", t, 4);
		i(be, "setReloadCooldown", t, 5);
		b(be, "setAddShipVelocity", on(t, 6));
		b(be, "setAddShipAngularVelocity", on(t, 7));
		b(be, "setNoGravity", on(t, 8));
		try {
			Method m = find(be.getClass(), "setTossOffset", Vector3d.class);
			if (m != null) {
				m.invoke(be, new Vector3d(0.0, f(t, 9), 0.0));
			}
		} catch (Throwable ignored) {
		}
	}

	private static void each(Object net, Class<?> type, Consumer<Object> op) {
		if (net == null || type == null || forEachObject == null || op == null) {
			return;
		}
		try {
			forEachObject.invoke(net, type, op);
		} catch (Throwable ignored) {
		}
	}

	private static void d(Object be, String setter, float[] t, int i) {
		try {
			Method m = find(be.getClass(), setter, double.class);
			if (m != null) {
				m.invoke(be, (double) f(t, i));
			}
		} catch (Throwable ignored) {
		}
	}

	private static void i(Object be, String setter, float[] t, int i) {
		try {
			Method m = find(be.getClass(), setter, int.class);
			if (m != null) {
				m.invoke(be, Math.round(f(t, i)));
			}
		} catch (Throwable ignored) {
		}
	}

	private static void b(Object be, String setter, boolean v) {
		try {
			Method m = find(be.getClass(), setter, boolean.class);
			if (m != null) {
				m.invoke(be, v);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void s(Object be, String setter, String v) {
		if (v == null) {
			return;
		}
		try {
			Method m = find(be.getClass(), setter, String.class);
			if (m != null) {
				m.invoke(be, v);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void setEnum(Object be, String setter, String enumClz, String name, String id) {
		if (name == null || name.isEmpty()) {
			return;
		}
		try {
			Class<?> en = Class.forName(enumClz);
			Object pick = null;
			Object[] all = en.getEnumConstants();
			if (all != null) {
				for (Object c : all) {
					if (c != null && name.equals(((Enum<?>) c).name())) {
						pick = c;
						break;
					}
				}
			}
			if (pick == null && id != null && !id.isEmpty()) {
				try {
					Method from = en.getMethod("fromDefinitionId", String.class);
					pick = from.invoke(null, id);
				} catch (Throwable ignored) {
				}
			}
			if (pick == null) {
				return;
			}
			Method m = find(be.getClass(), setter, en);
			if (m != null) {
				m.invoke(be, pick);
			}
		} catch (Throwable ignored) {
		}
	}

	private static Method find(Class<?> clz, String name, Class<?> arg) {
		Class<?> c = clz;
		while (c != null && c != Object.class) {
			try {
				return c.getMethod(name, arg);
			} catch (NoSuchMethodException ignored) {
				c = c.getSuperclass();
			}
		}
		return null;
	}

	private static float f(float[] t, int i) {
		if (t == null || i < 0 || i >= t.length) {
			return 0.0f;
		}
		return Float.isFinite(t[i]) ? t[i] : 0.0f;
	}

	private static boolean on(float[] t, int i) {
		return f(t, i) >= 0.5f;
	}

	private static synchronized boolean ensure() {
		if (resolved) {
			return present;
		}
		resolved = true;
		if (!ModList.get().isLoaded(TAOV)) {
			present = false;
			return false;
		}
		try {
			Class<?> netClz = Class.forName(NET);
			Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
			networkGet = netClz.getMethod("get", serverShip);
			forEachObject = netClz.getMethod("forEachObject", Class.class, Consumer.class);
			flightClz = Class.forName(FLIGHT);
			airClz = Class.forName(AIR);
			managerClz = Class.forName(MANAGER);
			try {
				weaponClz = Class.forName(WEAPON);
			} catch (Throwable ignored) {
				weaponClz = null;
			}
			try {
				weaponExClz = Class.forName(WEAPON_EX);
			} catch (Throwable ignored) {
				weaponExClz = null;
			}
			present = true;
		} catch (Throwable t) {
			present = false;
		}
		return present;
	}
}
