package com.yourname.radaraddon.compat.cc;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/**
 * CC 炮塔外设。挂架装上火炮底座后 CC 仍走 inventory；本外设 type={@code radaraddon_turret}。
 * 必须顶层类。
 */
public final class CcTurretPeripheral implements IPeripheral {

	public static final String TYPE = "radaraddon_turret";

	private final BlockPos pos;
	private final String dim;

	public CcTurretPeripheral(BlockPos pos, String dim) {
		this.pos = pos.immutable();
		this.dim = dim == null ? "" : dim;
	}

	@Override
	public String getType() {
		return TYPE;
	}

	@Override
	public boolean equals(@Nullable IPeripheral other) {
		if (this == other) return true;
		if (!(other instanceof CcTurretPeripheral o)) return false;
		return Objects.equals(pos, o.pos) && Objects.equals(dim, o.dim);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getOrientation() {
		return CcTurretOps.orientation(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public double getYaw() {
		return CcTurretOps.yaw(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public double getPitch() {
		return CcTurretOps.pitch(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setYaw(double yaw) {
		return CcTurretOps.setYaw(dim, pos, yaw);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setPitch(double pitch) {
		return CcTurretOps.setPitch(dim, pos, pitch);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setOrientation(double yaw, double pitch) {
		return CcTurretOps.setOrientation(dim, pos, yaw, pitch);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getPosition() {
		return CcTurretOps.position(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public long getShipId() {
		return CcTurretOps.shipId(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> bindTracking() {
		return CcTurretOps.bindNearest(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> bindTrackingAt(int x, int y, int z) {
		return CcTurretOps.bindAt(dim, pos, x, y, z);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> unbind() {
		return CcTurretOps.unbind(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getBind() {
		return CcTurretOps.bindInfo(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getFcTarget() {
		return CcTurretOps.fcTarget(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> fire() {
		return CcTurretOps.fire(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setSpeed(double dps) {
		return CcTurretOps.setSlew(dim, pos, dps);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setLimits(double min, double max) {
		return CcTurretOps.setLimits(dim, pos, min, max);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> assemble() {
		return CcTurretOps.assemble(dim, pos, true);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> disassemble() {
		return CcTurretOps.assemble(dim, pos, false);
	}

	/** 激光测距（炮管右侧一格，与默认现代炮镜同轴）。返回 ok/range/x/y/z。 */
	@LuaFunction(mainThread = true)
	public Map<String, Object> lase() {
		return CcTurretOps.lase(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> laseAt(int side, int fwd) {
		return CcTurretOps.lase(dim, pos, side, fwd);
	}

	/** 炮管朝向，供玩家自写火控。 */
	@LuaFunction(mainThread = true)
	public Map<String, Object> getSight() {
		return CcTurretOps.sight(dim, pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getSightAt(int side, int fwd) {
		return CcTurretOps.sight(dim, pos, side, fwd);
	}

	/** 当前装药弹道参数（初速/重力/阻力 + 密位表）。 */
	@LuaFunction(mainThread = true)
	public Map<String, Object> getBallistics() {
		return CcTurretOps.ballistics(dim, pos);
	}

	/** 对世界坐标求解 CBC 弹道，返回 yaw/pitch/tof。 */
	@LuaFunction(mainThread = true)
	public Map<String, Object> solveTo(double x, double y, double z) {
		return CcTurretOps.solveTo(dim, pos, x, y, z);
	}
}
