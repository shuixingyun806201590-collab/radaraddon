package com.yourname.radaraddon.compat.cc;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * CC Tweaked / 控制学外设接口：对着本船雷达、吊舱、FCR、指示器 wrap 后可读全船。
 */
public final class WsoPeripheral implements IPeripheral {

	private final WsoQuery query;
	private final String type;
	private final BlockPos pos;

	public WsoPeripheral(WsoQuery query, String type, BlockPos pos) {
		this.query = query;
		this.type = type;
		this.pos = pos.immutable();
	}

	@Override
	public String getType() {
		return type;
	}

	@Override
	public boolean equals(@Nullable IPeripheral other) {
		if (this == other) return true;
		if (!(other instanceof WsoPeripheral o)) return false;
		return Objects.equals(type, o.type) && Objects.equals(pos, o.pos);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> snapshot() {
		return query.snapshot();
	}

	@LuaFunction(mainThread = true)
	public long getOwnShipId() {
		return query.getOwnShipId();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> listSensors() {
		return query.listSensors();
	}

	@LuaFunction(mainThread = true)
	public List<Map<String, Object>> getSearchContacts() {
		return query.getSearchContacts();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getTrackStatus() {
		return query.getTrackStatus();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getLockTarget() {
		return query.getLockTarget();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getLockedPos() {
		return query.getLockedPos();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getAirborneStatus() {
		return query.getAirborneStatus();
	}

	@LuaFunction(mainThread = true)
	public List<Map<String, Object>> getStores() {
		return query.getStores();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getSelectedStore() {
		return query.getSelectedStore();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getGps() {
		return query.getGps();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> getDesignation() {
		return query.getDesignation();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> selectStore(int index) {
		return query.selectStore(index);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> lock(long shipId) {
		return query.lock(shipId);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> unlock() {
		return query.unlock();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> setGps(double x, double y, double z) {
		return query.setGps(x, y, z);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> clearGps() {
		return query.clearGps();
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> fire() {
		return query.fire(-1);
	}

	@LuaFunction(mainThread = true)
	public Map<String, Object> fireStore(int index) {
		return query.fire(index);
	}
}
