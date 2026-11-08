package com.yourname.radaraddon.compat.cc;

import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.cannon.TurretRadarBind;
import com.yourname.radaraddon.firecontrol.FireControlTrack;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * TAOV 视线火控 / CBC 炮座的 CC 读写。无内部类。
 */
public final class CcTurretOps {

	private CcTurretOps() {}

	@Nullable
	static LazyOptional<IPeripheral> tryGet(Level level, BlockPos pos, @Nullable BlockEntity be) {
		if (level == null || pos == null || level.isClientSide() || be == null) return null;
		if (!isTurretBe(be)) return null;
		String dim = level.dimension().location().toString();
		return LazyOptional.of(() -> new CcTurretPeripheral(pos, dim));
	}

	static boolean isTurretBe(BlockEntity be) {
		if (be instanceof OrdinanceTelBlockEntity) return true;
		if (be instanceof PlayerCannonControllerBlockEntity) return true;
		if (be instanceof CannonMountBlockEntity) return true;
		try {
			if (be instanceof rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity) {
				return true;
			}
		} catch (Throwable ignored) {
		}
		String cn = be.getClass().getName();
		return cn.contains("MountableAaLauncher")
				|| cn.contains("Antiairmissilelauncher")
				|| cn.contains("PlayerCannonController");
	}

	static Map<String, Object> orientation(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl != null) {
			m.put("ok", true);
			m.put("yaw", ctrl.targetYaw());
			m.put("pitch", ctrl.targetPitch());
			m.put("running", ctrl.running());
			return m;
		}
		float[] a = mountAngles(dim, pos);
		if (a != null) {
			m.put("ok", true);
			m.put("yaw", a[0]);
			m.put("pitch", a[1]);
			m.put("running", true);
			return m;
		}
		m.put("ok", false);
		m.put("err", "no turret");
		return m;
	}

	static double yaw(String dim, BlockPos pos) {
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl != null) return ctrl.targetYaw();
		float[] a = mountAngles(dim, pos);
		return a == null ? 0.0 : a[0];
	}

	static double pitch(String dim, BlockPos pos) {
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl != null) return ctrl.targetPitch();
		float[] a = mountAngles(dim, pos);
		return a == null ? 0.0 : a[1];
	}

	static Map<String, Object> setYaw(String dim, BlockPos pos, double yaw) {
		return setOrientation(dim, pos, yaw, pitch(dim, pos));
	}

	static Map<String, Object> setPitch(String dim, BlockPos pos, double pitch) {
		return setOrientation(dim, pos, yaw(dim, pos), pitch);
	}

	static Map<String, Object> setOrientation(String dim, BlockPos pos, double yaw, double pitch) {
		Map<String, Object> m = map();
		OrdinanceTelBlockEntity tel = tel(dim, pos);
		if (tel != null) {
			tel.taov$setYaw((float) yaw);
			tel.taov$setPitch((float) pitch);
			m.put("ok", true);
			m.put("yaw", tel.taov$getYaw());
			m.put("pitch", tel.taov$getPitch());
			return m;
		}
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl == null) {
			m.put("ok", false);
			m.put("err", "no controller");
			return m;
		}
		if (!ctrl.running()) {
			m.put("ok", false);
			m.put("err", "not running");
			return m;
		}
		double y = ctrl.keepYawInRange(yaw);
		ctrl.setTargetYaw(y);
		if (!ctrl.horizontalMode()) {
			ctrl.setTargetPitch(pitch);
		} else {
			ctrl.setTargetPitch(0.0);
		}
		m.put("ok", true);
		m.put("yaw", y);
		m.put("pitch", ctrl.horizontalMode() ? 0.0 : pitch);
		return m;
	}

	static Map<String, Object> position(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null) {
			m.put("ok", false);
			return m;
		}
		Vec3 w = VsShipCache.getBlockWorldPos(sl, pos);
		m.put("ok", true);
		m.put("x", w.x);
		m.put("y", w.y);
		m.put("z", w.z);
		m.put("blockX", pos.getX());
		m.put("blockY", pos.getY());
		m.put("blockZ", pos.getZ());
		m.put("shipId", shipId(dim, pos));
		return m;
	}

	static long shipId(String dim, BlockPos pos) {
		ServerLevel sl = level(dim);
		if (sl == null) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
	}

	static Map<String, Object> bindNearest(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null) {
			m.put("ok", false);
			return m;
		}
		boolean ok = TurretRadarBind.bindNearestTracking(sl, pos);
		m.put("ok", ok);
		BlockPos radar = TurretRadarBind.get(sl, pos);
		if (radar != null) {
			PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
			if (ctrl != null && !ctrl.getBlockPos().equals(pos)) {
				TurretRadarBind.bind(sl, ctrl.getBlockPos(), radar);
			}
			m.put("radarX", radar.getX());
			m.put("radarY", radar.getY());
			m.put("radarZ", radar.getZ());
		} else {
			m.put("err", "no tracking radar on ship");
		}
		return m;
	}

	static Map<String, Object> bindAt(String dim, BlockPos pos, int x, int y, int z) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null) {
			m.put("ok", false);
			return m;
		}
		BlockPos radar = new BlockPos(x, y, z);
		if (!TurretRadarBind.radarOnSameShip(sl, pos, radar)) {
			m.put("ok", false);
			m.put("err", "not a tracking radar on this ship");
			return m;
		}
		TurretRadarBind.bind(sl, pos, radar);
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl != null && !ctrl.getBlockPos().equals(pos)) {
			TurretRadarBind.bind(sl, ctrl.getBlockPos(), radar);
		}
		m.put("ok", true);
		m.put("radarX", x);
		m.put("radarY", y);
		m.put("radarZ", z);
		return m;
	}

	static Map<String, Object> unbind(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl != null) TurretRadarBind.unbind(sl, pos);
		m.put("ok", true);
		return m;
	}

	static Map<String, Object> bindInfo(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		BlockPos radar = sl == null ? null : TurretRadarBind.get(sl, pos);
		m.put("ok", radar != null);
		if (radar != null) {
			m.put("radarX", radar.getX());
			m.put("radarY", radar.getY());
			m.put("radarZ", radar.getZ());
		}
		return m;
	}

	static Map<String, Object> fcTarget(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null) {
			m.put("ok", false);
			return m;
		}
		Optional<FireControlTrack> t = TurretRadarBind.trackFor(sl, pos);
		if (t.isEmpty()) {
			m.put("ok", false);
			m.put("locked", false);
			return m;
		}
		FireControlTrack tr = t.get();
		m.put("ok", true);
		m.put("locked", true);
		m.put("shipId", tr.id());
		m.put("x", tr.pos().x);
		m.put("y", tr.pos().y);
		m.put("z", tr.pos().z);
		m.put("vx", tr.vel() == null ? 0.0 : tr.vel().x);
		m.put("vy", tr.vel() == null ? 0.0 : tr.vel().y);
		m.put("vz", tr.vel() == null ? 0.0 : tr.vel().z);
		if (tr.radarPos() != null) {
			m.put("radarX", tr.radarPos().getX());
			m.put("radarY", tr.radarPos().getY());
			m.put("radarZ", tr.radarPos().getZ());
		}
		return m;
	}

	static Map<String, Object> fire(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		OrdinanceTelBlockEntity tel = tel(dim, pos);
		if (tel != null) {
			tel.taov$fire(15, true);
			tel.taov$fire(0, true);
			m.put("ok", true);
			return m;
		}
		PlayerCannonControllerBlockEntity ctrl = controller(dim, pos);
		if (ctrl == null) {
			m.put("ok", false);
			m.put("err", "no controller");
			return m;
		}
		if (!ctrl.running()) {
			m.put("ok", false);
			m.put("err", "not running");
			return m;
		}
		ctrl.triggerFire();
		m.put("ok", true);
		return m;
	}

	@Nullable
	private static OrdinanceTelBlockEntity tel(String dim, BlockPos pos) {
		ServerLevel sl = level(dim);
		if (sl == null) return null;
		BlockEntity be = ExistingBlockEntities.get(sl, pos);
		return be instanceof OrdinanceTelBlockEntity t ? t : null;
	}

	static Map<String, Object> setSlew(String dim, BlockPos pos, double dps) {
		Map<String, Object> m = map();
		OrdinanceTelBlockEntity tel = tel(dim, pos);
		if (tel == null) {
			m.put("ok", false);
			m.put("err", "not tel");
			return m;
		}
		tel.setSlewDegPerSec((float) dps);
		m.put("ok", true);
		m.put("speed", tel.slewDegPerSec());
		return m;
	}

	static Map<String, Object> setLimits(String dim, BlockPos pos, double min, double max) {
		Map<String, Object> m = map();
		OrdinanceTelBlockEntity tel = tel(dim, pos);
		if (tel == null) {
			m.put("ok", false);
			m.put("err", "not tel");
			return m;
		}
		tel.setServo(tel.targetAngle(), tel.slewDegPerSec(), (float) min, (float) max);
		m.put("ok", true);
		m.put("min", tel.minAngle());
		m.put("max", tel.maxAngle());
		return m;
	}

	static Map<String, Object> assemble(String dim, BlockPos pos, boolean on) {
		Map<String, Object> m = map();
		OrdinanceTelBlockEntity tel = tel(dim, pos);
		if (tel == null) {
			m.put("ok", false);
			m.put("err", "not tel");
			return m;
		}
		if (on) {
			tel.taov$assemble();
		} else {
			tel.taov$disassemble();
		}
		m.put("ok", true);
		m.put("assembled", tel.taov$isAssembled());
		return m;
	}

	static Map<String, Object> lase(String dim, BlockPos pos) {
		return lase(dim, pos, 1, 0);
	}

	static Map<String, Object> lase(String dim, BlockPos pos, int side, int fwd) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null || pos == null) {
			m.put("ok", false);
			m.put("err", "no level");
			return m;
		}
		com.yourname.radaraddon.cannon.ModernCannonScopeLase r =
				com.yourname.radaraddon.cannon.ModernCannonScopeOps.laseMount(sl, pos, side, fwd);
		com.yourname.radaraddon.cannon.ModernCannonScopeOps.publishIllumination(
				sl, pos, r, com.yourname.radaraddon.cannon.ModernCannonScopeOps.turretLaseKey(pos));
		m.put("ok", r.ok);
		m.put("range", r.range);
		m.put("x", r.x);
		m.put("y", r.y);
		m.put("z", r.z);
		m.put("side", side);
		m.put("fwd", fwd);
		return m;
	}

	static Map<String, Object> sight(String dim, BlockPos pos) {
		return sight(dim, pos, 1, 0);
	}

	static Map<String, Object> sight(String dim, BlockPos pos, int side, int fwd) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null || pos == null) {
			m.put("ok", false);
			return m;
		}
		com.yourname.radaraddon.cannon.CannonScopeAimSample s =
				com.yourname.radaraddon.cannon.CannonScopeAim.sampleModern(sl, pos, 1f, side, fwd);
		if (s == null) {
			m.put("ok", false);
			m.put("err", "no mount");
			return m;
		}
		m.put("ok", true);
		m.put("yaw", s.yawDeg());
		m.put("pitch", s.pitchDeg());
		m.put("assembled", s.assembled());
		m.put("tipX", s.tip().x);
		m.put("tipY", s.tip().y);
		m.put("tipZ", s.tip().z);
		m.put("lookX", s.look().x);
		m.put("lookY", s.look().y);
		m.put("lookZ", s.look().z);
		m.put("side", side);
		m.put("fwd", fwd);
		return m;
	}

	static Map<String, Object> ballistics(String dim, BlockPos pos) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null || pos == null) {
			m.put("ok", false);
			return m;
		}
		com.yourname.radaraddon.firecontrol.MunitionLoadout load =
				com.yourname.radaraddon.firecontrol.MunitionProbe.probeMount(sl, pos);
		m.put("ok", true);
		m.put("charge", load.charge());
		m.put("gravity", load.gravity());
		m.put("drag", load.cd());
		m.put("quadratic", load.quadraticDrag());
		m.put("label", load.label() == null ? "" : load.label());
		m.put("fromCbc", load.fromCbc());
		float[] mils = com.yourname.radaraddon.cannon.CannonScopeBallistics.buildMilTable(
				load.charge(), load.gravity(), load.cd(), load.quadraticDrag());
		int[] ranges = com.yourname.radaraddon.cannon.CannonScopeBallistics.RANGE_STEPS;
		java.util.List<Map<String, Object>> table = new java.util.ArrayList<>();
		for (int i = 0; i < ranges.length && i < mils.length; i++) {
			Map<String, Object> row = map();
			row.put("range", ranges[i]);
			row.put("mil", mils[i]);
			table.add(row);
		}
		m.put("milTable", table);
		return m;
	}

	static Map<String, Object> solveTo(String dim, BlockPos pos, double x, double y, double z) {
		Map<String, Object> m = map();
		ServerLevel sl = level(dim);
		if (sl == null || pos == null) {
			m.put("ok", false);
			m.put("err", "no level");
			return m;
		}
		com.yourname.radaraddon.cannon.CannonScopeAimSample s =
				com.yourname.radaraddon.cannon.CannonScopeAim.sampleModern(sl, pos, 1f, 1, 0);
		if (s == null || s.tip() == null) {
			m.put("ok", false);
			m.put("err", "no mount");
			return m;
		}
		com.yourname.radaraddon.firecontrol.MunitionLoadout load =
				com.yourname.radaraddon.firecontrol.MunitionProbe.probeMount(sl, pos);
		com.yourname.radaraddon.firecontrol.FireControlSolution sol =
				com.yourname.radaraddon.firecontrol.FireControlSolver.solveCbc(
						s.tip(), Vec3.ZERO, new Vec3(x, y, z), Vec3.ZERO,
						load.charge(), load.gravity(), load.cd(), load.quadraticDrag());
		m.put("ok", sol.ok());
		m.put("yaw", sol.yawDeg());
		m.put("pitch", sol.pitchDeg());
		m.put("range", sol.horizontalRange());
		m.put("tof", sol.timeOfFlight());
		m.put("fail", sol.failReason() == null ? "" : sol.failReason());
		m.put("label", load.label() == null ? "" : load.label());
		return m;
	}

	@Nullable
	private static PlayerCannonControllerBlockEntity controller(String dim, BlockPos pos) {
		ServerLevel sl = level(dim);
		if (sl == null) return null;
		BlockEntity be = ExistingBlockEntities.get(sl, pos);
		if (be instanceof PlayerCannonControllerBlockEntity ctrl) return ctrl;
		if (be instanceof ICannonAccess) {
			return findControllerOwning(sl, pos);
		}
		if (be instanceof CannonMountBlockEntity) {
			return findControllerOwning(sl, pos);
		}
		return findControllerOwning(sl, pos);
	}

	@Nullable
	private static PlayerCannonControllerBlockEntity findControllerOwning(ServerLevel sl, BlockPos mount) {
		int r = 4;
		int cx0 = (mount.getX() - r * 16) >> 4;
		int cz0 = (mount.getZ() - r * 16) >> 4;
		int cx1 = (mount.getX() + r * 16) >> 4;
		int cz1 = (mount.getZ() + r * 16) >> 4;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				net.minecraft.world.level.chunk.LevelChunk loadedChunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(sl, cx, cz);
				if (loadedChunk == null) continue;
				for (BlockEntity be : loadedChunk.getBlockEntities().values()) {
					if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
					try {
						for (ICannonAccess c : ctrl.all()) {
							if (c != null && mount.equals(c.taov$getBlockPos())) return ctrl;
						}
					} catch (Throwable ignored) {
					}
					if (ctrl.getBlockPos().equals(mount)) return ctrl;
				}
			}
		}
		return null;
	}

	@Nullable
	private static float[] mountAngles(String dim, BlockPos pos) {
		ServerLevel sl = level(dim);
		if (sl == null) return null;
		return com.yourname.radaraddon.cannon.ScopeTaovBridge.readMountAngles(sl, pos, 1f);
	}

	@Nullable
	private static ServerLevel level(String dim) {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null || dim == null || dim.isEmpty()) return null;
		for (ServerLevel sl : server.getAllLevels()) {
			ResourceKey<Level> key = sl.dimension();
			if (key.location().toString().equals(dim)) return sl;
		}
		return server.overworld();
	}

	private static Map<String, Object> map() {
		return new LinkedHashMap<>();
	}
}
