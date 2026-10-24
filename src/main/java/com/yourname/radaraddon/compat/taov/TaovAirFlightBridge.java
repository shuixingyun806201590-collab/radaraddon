package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * 接管同船 TAOV {@code ai_flight}：静音 {@code ai_air} 投弹树，写朝向/速度。
 * ClassLoader 反射，BE 不硬引用 TAOV 类型。
 */
public final class TaovAirFlightBridge {

	private static final String TAOV = "taov_core";
	private static final String NET = "com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork";
	private static final String AIR = "com.verr1.taov.blocks.ai_air.AIAirBlockEntity";
	private static final String AIR_EX = "com.verr1.taov.experimental_ai.AiAirBlockEntity";
	private static final String FLIGHT = "com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity";
	private static final String V3DC = "org.joml.Vector3dc";
	private static final String V3D = "org.joml.Vector3d";

	private static boolean resolved;
	private static boolean present;
	private static Method networkGet;
	private static Method forEachObject;
	private static Class<?> airClz;
	private static Class<?> airExClz;
	private static Class<?> flightClz;
	private static Method setShouldAITick;
	private static Method setShouldAITickEx;
	private static Method overrideDir;
	private static Method setSpeed;
	private static Method setIdealSpeed;
	private static Method setManual;
	private static Method yawManual;
	private static Method pitchManual;
	private static Method rollManual;
	private static java.lang.reflect.Constructor<?> v3dCtor;

	private TaovAirFlightBridge() {}

	public static boolean available() {
		return ensure();
	}

	/** 静音投弹树并写飞控。没有 {@code ai_flight} 时仍会静音 {@code ai_air}。 */
	public static boolean tickTakeover(ServerLevel level, Object ship, double dx, double dy, double dz, double speed) {
		if (!ensure() || level == null || ship == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return false;
		}
		if (net == null) return false;
		muteAir(net);
		return writeFlight(net, dx, dy, dz, speed);
	}

	/** 直升机零速原地偏航：manual + yawManual，不写前进速度。 */
	public static boolean tickHoverYaw(ServerLevel level, Object ship, double yawOmega) {
		if (!ensure() || level == null || ship == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return false;
		}
		if (net == null) return false;
		muteAir(net);
		return writeHoverYaw(net, yawOmega);
	}

	/**
	 * The hull's ai_flight block facing, as a ship-local unit vector: TAOV flies the hull nose-first along it. Every bundled blueprint
	 * has it facing south (+Z, the usual "nose"), but the ch53's faces east along its fuselage (10-24: steered by +Z it flew sideways).
	 * Null when the hull has no ai_flight block or TAOV is absent.
	 */
	public static net.minecraft.world.phys.Vec3 flightFacing(ServerLevel level, Object ship) {
		if (!ensure() || level == null || ship == null || flightClz == null) return null;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		final net.minecraft.world.phys.Vec3[] out = {null};
		try {
			Object net = networkGet.invoke(null, loaded);
			if (net == null) return null;
			Consumer<Object> op = be -> {
				if (out[0] != null || !(be instanceof net.minecraft.world.level.block.entity.BlockEntity e)) return;
				for (var p : e.getBlockState().getProperties()) {
					if (p instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dp && "facing".equals(dp.getName())) {
						net.minecraft.core.Direction d = e.getBlockState().getValue(dp);
						out[0] = new net.minecraft.world.phys.Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
						return;
					}
				}
			};
			forEachObject.invoke(net, flightClz, op);
		} catch (Throwable ignored) {
			return null;
		}
		return out[0];
	}

	private static void muteAir(Object net) {
		muteClass(net, airClz, setShouldAITick, Boolean.FALSE);
		muteClass(net, airExClz, setShouldAITickEx, Boolean.FALSE);
	}

	/** 结束接管：TAOV 原生空战 AI 重新 tick（tickTakeover 静音过的），飞控不再被覆盖。 */
	public static boolean release(ServerLevel level, Object ship) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return false;
		}
		if (net == null) return false;
		muteClass(net, airClz, setShouldAITick, Boolean.TRUE);
		muteClass(net, airExClz, setShouldAITickEx, Boolean.TRUE);
		return true;
	}

	private static void muteClass(Object net, Class<?> type, Method setter, Boolean value) {
		if (net == null || type == null || setter == null || forEachObject == null) return;
		try {
			Consumer<Object> op = be -> {
				try {
					setter.invoke(be, value);
				} catch (Throwable ignored) {
				}
			};
			forEachObject.invoke(net, type, op);
		} catch (Throwable ignored) {
		}
	}

	private static boolean writeFlight(Object net, double dx, double dy, double dz, double speed) {
		if (flightClz == null || overrideDir == null) return false;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-6) {
			dx = 0;
			dy = 0;
			dz = 1;
			len = 1;
		}
		final double nx = dx / len;
		final double ny = dy / len;
		final double nz = dz / len;
		final double spd = speed;
		final boolean[] any = {false};
		try {
			Object dir = v3dCtor.newInstance(nx, ny, nz);
			Consumer<Object> op = flight -> {
				try {
					if (setManual != null) setManual.invoke(flight, Boolean.FALSE);
					if (setIdealSpeed != null) setIdealSpeed.invoke(flight, spd);
					overrideDir.invoke(flight, dir);
					if (setSpeed != null) setSpeed.invoke(flight, spd);
					any[0] = true;
				} catch (Throwable ignored) {
				}
			};
			forEachObject.invoke(net, flightClz, op);
		} catch (Throwable ignored) {
			return false;
		}
		return any[0];
	}

	private static boolean writeHoverYaw(Object net, double yawOmega) {
		if (flightClz == null || yawManual == null) return false;
		final double yaw = Double.isFinite(yawOmega) ? yawOmega : 0.0;
		final boolean[] any = {false};
		try {
			Consumer<Object> op = flight -> {
				try {
					if (setManual != null) setManual.invoke(flight, Boolean.TRUE);
					if (setIdealSpeed != null) setIdealSpeed.invoke(flight, 0.0);
					if (setSpeed != null) setSpeed.invoke(flight, 0.0);
					yawManual.invoke(flight, yaw);
					if (pitchManual != null) pitchManual.invoke(flight, 0.0);
					if (rollManual != null) rollManual.invoke(flight, 0.0);
					any[0] = true;
				} catch (Throwable ignored) {
				}
			};
			forEachObject.invoke(net, flightClz, op);
		} catch (Throwable ignored) {
			return false;
		}
		return any[0];
	}

	private static synchronized boolean ensure() {
		if (resolved) return present;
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

			airClz = Class.forName(AIR);
			setShouldAITick = findTickMute(airClz);
			try {
				airExClz = Class.forName(AIR_EX);
				setShouldAITickEx = findTickMute(airExClz);
			} catch (Throwable ignored) {
				airExClz = null;
				setShouldAITickEx = null;
			}

			flightClz = Class.forName(FLIGHT);
			Class<?> v3dc = Class.forName(V3DC);
			Class<?> v3d = Class.forName(V3D);
			v3dCtor = v3d.getConstructor(double.class, double.class, double.class);
			overrideDir = flightClz.getMethod("overrideTargetDirection", v3dc);
			try {
				setSpeed = flightClz.getMethod("setSpeed", double.class);
			} catch (Throwable ignored) {
				setSpeed = null;
			}
			try {
				setIdealSpeed = flightClz.getMethod("setIdealSpeed", double.class);
			} catch (Throwable ignored) {
				setIdealSpeed = null;
			}
			try {
				setManual = flightClz.getMethod("setManual", boolean.class);
			} catch (Throwable ignored) {
				setManual = null;
			}
			try {
				yawManual = flightClz.getMethod("yawManual", double.class);
			} catch (Throwable ignored) {
				yawManual = null;
			}
			try {
				pitchManual = flightClz.getMethod("pitchManual", double.class);
			} catch (Throwable ignored) {
				pitchManual = null;
			}
			try {
				rollManual = flightClz.getMethod("rollManual", double.class);
			} catch (Throwable ignored) {
				rollManual = null;
			}
			present = true;
		} catch (Throwable t) {
			present = false;
		}
		return present;
	}

	private static Method findTickMute(Class<?> clz) {
		Class<?> c = clz;
		while (c != null && c != Object.class) {
			try {
				return c.getMethod("setShouldAITick", boolean.class);
			} catch (NoSuchMethodException ignored) {
				c = c.getSuperclass();
			}
		}
		return null;
	}
}
