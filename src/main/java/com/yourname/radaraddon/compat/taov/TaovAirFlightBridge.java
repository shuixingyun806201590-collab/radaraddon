package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * 接管同船 TAOV {@code ai_flight}：静音 {@code ai_air} 投弹树，写朝向/速度。
 * ClassLoader 反射，BE 不硬引用 TAOV 类型。
 * <p>S0（10-25，TK-006）：先写 ai_flight，写到了才静音原 AI（写不到就让 TAOV 继续飞，记"接管失败"）；
 * 每艘船只有一个持杆者（{@link TaovPilotAuthority}），首次接管记下 TAOV 原状态，交还时放回（理想速度、速度、manual、
 * 原 AI 是否在跑），方向设为当前机头，原 AI 的锁存方向也改成机头（否则它按接管前的旧方向飞）。
 * 不带 owner 的旧签名 = {@link TaovPilotOwner#LEGACY}（旧战斗机/超视距脑），不超时。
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
	private static Method getIdealSpeed;
	private static Method getSpeed;
	private static Method isManual;
	private static Method shouldAITick;
	private static Method shouldAITickEx;
	private static Method airOverrideDir;
	private static Method airExOverrideDir;
	private static java.lang.reflect.Constructor<?> v3dCtor;

	private TaovAirFlightBridge() {}

	public static boolean available() {
		return ensure();
	}

	/** 旧签名：{@link TaovPilotOwner#LEGACY}。 */
	public static boolean tickTakeover(ServerLevel level, Object ship, double dx, double dy, double dz, double speed) {
		return tickTakeover(level, ship, TaovPilotOwner.LEGACY, dx, dy, dz, speed);
	}

	/**
	 * 写飞控（方向 + 速度 m/s），写到了才静音原 AI 并记持杆。false = 没写到（无 ai_flight / 反射失败 / 网络不可用），原 AI 未静音。
	 */
	public static boolean tickTakeover(ServerLevel level, Object ship, TaovPilotOwner owner, double dx, double dy, double dz, double speed) {
		if (ship != null && com.yourname.radaraddon.testflight.craft.AiAirframes.down(VS2ReflectionHelper.getShipId(ship))) return false;
		Object net = network(level, ship, owner);
		if (net == null) return false;
		long sid = VS2ReflectionHelper.getShipId(ship);
		String world = worldKey(level);
		TaovFlightSnapshot snap = TaovPilotAuthority.held(world, sid) ? null : snapshot(net);
		if (!writeFlight(net, dx, dy, dz, speed)) {
			TaovPilotAuthority.refused(world, sid, owner, level.getGameTime(), flightClz == null || overrideDir == null ? "飞控反射缺失" : "船上没有可写的 ai_flight");
			return false;
		}
		muteAir(net);
		TaovPilotAuthority.commit(world, sid, owner, level.getGameTime(), snap, "steer");
		return true;
	}

	/** 旧签名：{@link TaovPilotOwner#LEGACY}。 */
	public static boolean tickHoverYaw(ServerLevel level, Object ship, double yawOmega) {
		return tickHoverYaw(level, ship, TaovPilotOwner.LEGACY, yawOmega);
	}

	/** 直升机零速原地偏航：manual + yawManual，不写前进速度。写到了才静音原 AI（同 tickTakeover）。 */
	public static boolean tickHoverYaw(ServerLevel level, Object ship, TaovPilotOwner owner, double yawOmega) {
		if (ship != null && com.yourname.radaraddon.testflight.craft.AiAirframes.down(VS2ReflectionHelper.getShipId(ship))) return false;
		Object net = network(level, ship, owner);
		if (net == null) return false;
		long sid = VS2ReflectionHelper.getShipId(ship);
		String world = worldKey(level);
		TaovFlightSnapshot snap = TaovPilotAuthority.held(world, sid) ? null : snapshot(net);
		if (!writeHoverYaw(net, yawOmega)) {
			TaovPilotAuthority.refused(world, sid, owner, level.getGameTime(), flightClz == null || yawManual == null ? "飞控反射缺失" : "船上没有可写的 ai_flight");
			return false;
		}
		muteAir(net);
		TaovPilotAuthority.commit(world, sid, owner, level.getGameTime(), snap, "hover");
		return true;
	}

	/** The ship's AIBlockNetwork, or null (TAOV absent, fake level, not loaded, no network: logged as a refusal). */
	private static Object network(ServerLevel level, Object ship, TaovPilotOwner owner) {
		if (!ensure() || level == null || ship == null) return null;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			net = null;
		}
		if (net == null) {
			TaovPilotAuthority.refused(worldKey(level), VS2ReflectionHelper.getShipId(ship), owner, level.getGameTime(), "船上没有 TAOV AI 网络");
		}
		return net;
	}

	public static String worldKey(ServerLevel level) {
		try {
			return level.dimension().location().toString();
		} catch (Throwable t) {
			return "?";
		}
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

	/** 旧签名：谁持杆都交还（S0 前的语义）。 */
	public static void disableFlight(ServerLevel level, Object ship) {
		long id = VS2ReflectionHelper.getShipId(ship);
		Object net = network(level, ship, TaovPilotOwner.LEGACY);
		if (net != null) {
			muteAir(net);
			writeFlight(net, 0, -1, 0, 0);
		}
		TaovPilotAuthority.forget(worldKey(level), id, level.getGameTime(), "airframe lost");
	}

	public static boolean release(ServerLevel level, Object ship) {
		return release(level, ship, null);
	}

	/**
	 * 结束接管：只有持杆者（owner，null = 任何人）能交还。交还时原 AI 恢复接管前的 tick 状态，ai_flight 放回接管前的理想速度/
	 * 速度/manual，方向（ai_flight 与原 AI 的锁存方向）设为当前机头。没有记录（如重启后）时照旧只恢复原 AI tick 并对准机头；
	 * 但 LEGACY 没有记录时什么都不做（脑块拆除/卸载时不能把从没跑过的原 AI 打开）。
	 * false = 别人持杆（拒绝）或 TAOV / 网络不可用。
	 */
	public static boolean release(ServerLevel level, Object ship, TaovPilotOwner owner) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		String world = worldKey(level);
		long sid = VS2ReflectionHelper.getShipId(ship);
		TaovPilotLease held = TaovPilotAuthority.holder(world, sid);
		if (held != null && owner != null && held.owner != owner) {
			TaovPilotAuthority.release(world, sid, owner, level.getGameTime(), "");
			return false;
		}
		// A removed / unloaded brain that never held this hull: nothing of ours to undo (and its ai_air may never have run).
		if (held == null && owner == TaovPilotOwner.LEGACY) return false;
		TaovPilotLease lease = TaovPilotAuthority.release(world, sid, owner, level.getGameTime(),
				owner == null ? "旧调用" : owner.label + " 放手");
		return restore(level, ship, lease == null ? null : lease.snapshot);
	}

	/** Gives a hull back to TAOV after its lease expired (TaovPilotTick); the lease is already out of the book. */
	public static boolean restoreExpired(ServerLevel level, Object ship, TaovPilotLease lease) {
		if (!ensure() || level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		return restore(level, ship, lease == null ? null : lease.snapshot);
	}

	private static boolean restore(ServerLevel level, Object ship, TaovFlightSnapshot snap) {
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		Object net;
		try {
			net = networkGet.invoke(null, loaded);
		} catch (Throwable t) {
			return false;
		}
		if (net == null) return false;
		Object nose = noseDirection(level, ship);
		if (flightClz != null) {
			try {
				Consumer<Object> op = flight -> {
					try {
						if (snap != null && setIdealSpeed != null && Double.isFinite(snap.idealSpeed)) setIdealSpeed.invoke(flight, snap.idealSpeed);
						if (snap != null && setManual != null && snap.manual != null) setManual.invoke(flight, snap.manual);
						if (snap != null && setSpeed != null && Double.isFinite(snap.speed)) setSpeed.invoke(flight, snap.speed);
						if (nose != null && overrideDir != null) overrideDir.invoke(flight, nose);
					} catch (Throwable ignored) {
					}
				};
				forEachObject.invoke(net, flightClz, op);
			} catch (Throwable ignored) {
			}
		}
		if (nose != null) {
			muteClass(net, airClz, airOverrideDir, nose);
			muteClass(net, airExClz, airExOverrideDir, nose);
		}
		Boolean tick = snap == null || snap.airTicking == null ? Boolean.TRUE : snap.airTicking;
		muteClass(net, airClz, setShouldAITick, tick);
		muteClass(net, airExClz, setShouldAITickEx, tick);
		return true;
	}

	/**
	 * The first ai_flight's {maxPitchOmega, maxYawOmega, maxTwistOmega, idealSpeed, speed, maxDeltaVelocity, gainVelocity} (rad/s, m/s);
	 * NaN where a getter is missing; null without TAOV / network / ai_flight. For TaovFlightEnvelope (planning) and /radar_ai pilot.
	 */
	public static net.minecraft.core.BlockPos flightBlock(ServerLevel level,Object ship){
		if(!ensure() || ship==null || flightClz==null || !VS2ReflectionHelper.isLiveMinecraftLevel(level))return null;
		Object loaded=VS2ReflectionHelper.asLoadedServerShip(ship);
		net.minecraft.core.BlockPos[] out={null};
		try {
			Object net=networkGet.invoke(null,loaded==null?ship:loaded);
			if(net==null)return null;
			Consumer<Object> op=be->{
				if(out[0]==null && be instanceof net.minecraft.world.level.block.entity.BlockEntity e)
					out[0]=e.getBlockPos().immutable();
			};
			forEachObject.invoke(net,flightClz,op);
		}catch(ReflectiveOperationException ex){
			com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("Cannot resolve transport cabin",ex);
		}
		return out[0];
	}

	public static double[] flightParams(ServerLevel level, Object ship) {
		if (!ensure() || level == null || ship == null || flightClz == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) loaded = ship;
		final double[][] out = {null};
		try {
			Object net = networkGet.invoke(null, loaded);
			if (net == null) return null;
			Consumer<Object> op = flight -> {
				if (out[0] != null) return;
				String[] names = {"maxPitchOmega", "maxYawOmega", "maxTwistOmega", "idealSpeed", "speed", "maxDeltaVelocity", "gainVelocity"};
				double[] row = new double[names.length];
				for (int i = 0; i < names.length; i++) row[i] = callDouble(optional(flightClz, names[i]), flight);
				out[0] = row;
			};
			forEachObject.invoke(net, flightClz, op);
		} catch (Throwable t) {
			return null;
		}
		return out[0];
	}

	/** The hull's nose in the world (ai_flight facing, else ship +Z), or null. */
	public static net.minecraft.world.phys.Vec3 noseWorld(ServerLevel level, Object ship) {
		try {
			net.minecraft.world.phys.Vec3 local = flightFacing(level, ship);
			if (local == null) local = new net.minecraft.world.phys.Vec3(0, 0, 1);
			net.minecraft.world.phys.Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
			return w == null || w.lengthSqr() < 1.0e-6 ? null : w.normalize();
		} catch (Throwable t) {
			return null;
		}
	}

	/** The hull's nose in the world (its ai_flight facing, else +Z), as a JOML Vector3d; else its velocity; null if neither. */
	private static Object noseDirection(ServerLevel level, Object ship) {
		try {
			net.minecraft.world.phys.Vec3 w = noseWorld(level, ship);
			if (w == null || w.lengthSqr() < 1.0e-6) w = VS2ReflectionHelper.getShipVelocity(ship);
			if (w == null || w.lengthSqr() < 1.0e-6) return null;
			w = w.normalize();
			return v3dCtor.newInstance(w.x, w.y, w.z);
		} catch (Throwable t) {
			return null;
		}
	}

	/** TAOV's flight state right now (first ai_flight; any ai_air ticking), for the lease opened by this takeover. */
	private static TaovFlightSnapshot snapshot(Object net) {
		final double[] num = {Double.NaN, Double.NaN};
		final Boolean[] manual = {null};
		final Boolean[] ticking = {null};
		final boolean[] seen = {false};
		try {
			if (flightClz != null) {
				Consumer<Object> op = flight -> {
					if (seen[0]) return;
					seen[0] = true;
					num[0] = callDouble(getIdealSpeed, flight);
					num[1] = callDouble(getSpeed, flight);
					try {
						if (isManual != null) manual[0] = (Boolean) isManual.invoke(flight);
					} catch (Throwable ignored) {
					}
				};
				forEachObject.invoke(net, flightClz, op);
			}
			Consumer<Object> air = be -> {
				Method m = airClz != null && airClz.isInstance(be) ? shouldAITick : shouldAITickEx;
				if (m == null) return;
				try {
					boolean on = Boolean.TRUE.equals(m.invoke(be));
					ticking[0] = (ticking[0] != null && ticking[0]) || on;
				} catch (Throwable ignored) {
				}
			};
			if (airClz != null && shouldAITick != null) forEachObject.invoke(net, airClz, air);
			if (airExClz != null && shouldAITickEx != null) forEachObject.invoke(net, airExClz, air);
		} catch (Throwable ignored) {
		}
		return new TaovFlightSnapshot(num[0], num[1], manual[0], ticking[0]);
	}

	private static double callDouble(Method m, Object target) {
		if (m == null) return Double.NaN;
		try {
			Object v = m.invoke(target);
			return v instanceof Number n ? n.doubleValue() : Double.NaN;
		} catch (Throwable t) {
			return Double.NaN;
		}
	}

	private static void muteClass(Object net, Class<?> type, Method setter, Object value) {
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
			getIdealSpeed = optional(flightClz, "idealSpeed");
			getSpeed = optional(flightClz, "speed");
			isManual = optional(flightClz, "isManual");
			shouldAITick = optional(airClz, "shouldAITick");
			shouldAITickEx = airExClz == null ? null : optional(airExClz, "shouldAITick");
			try {
				airOverrideDir = airClz.getMethod("overrideTargetDirection", v3dc);
			} catch (Throwable ignored) {
				airOverrideDir = null;
			}
			try {
				airExOverrideDir = airExClz == null ? null : airExClz.getMethod("overrideTargetDirection", v3dc);
			} catch (Throwable ignored) {
				airExOverrideDir = null;
			}
			present = true;
		} catch (Throwable t) {
			present = false;
		}
		return present;
	}

	private static Method optional(Class<?> clz, String name) {
		try {
			return clz == null ? null : clz.getMethod(name);
		} catch (Throwable t) {
			return null;
		}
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
