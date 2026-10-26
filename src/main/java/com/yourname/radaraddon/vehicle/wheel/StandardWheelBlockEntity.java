package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.GunnerSeatOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 标准车轮方块实体（主线程）。顶层类。不存任何 NBT（无存档字段）。
 * <p>
 * 每 tick：找到所在 VS 船 → 向该船的 {@link VsWheelInducer} 登记本轮（挂点、车头、地形条带、红石驻车）；
 * 每船每 tick 由一只轮子收集驾驶输入（座椅上玩家 WASD &gt; 程序/AI 输入 &gt; 空档）并按需唤醒。
 * 力只在物理线程算，这里不改速度。
 * <p>
 * 静止省电：车速 &lt;0.05 m/s 且没有输入时，地形条带每 10 tick 才重采一次。
 */
public class StandardWheelBlockEntity extends BlockEntity {
	private static final int IDLE_RESAMPLE_TICKS = 10;

	@Nullable
	private VsWheelInducer bound;
	private long boundShip;
	@Nullable
	private WheelGround ground;
	private int idleTicks;

	public StandardWheelBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.STANDARD_WHEEL_BE.get(), pos, state);
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, StandardWheelBlockEntity be) {
		if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(level)) return;
		Object ship = VsPhysics.shipAt(level, pos);
		long id = VsPhysics.shipId(ship);
		if (ship == null || id <= 0) {
			be.unbind();
			return;
		}
		if (id != be.boundShip) be.unbind();
		VsWheelInducer ind = VsPhysics.wheelController(ship);
		if (ind == null) return;
		be.bound = ind;
		be.boundShip = id;
		long gameTime = level.getGameTime();
		if (gameTime % 20 == 0 || ind.lastState() == null) ind.setMassHint(VsPhysics.mass(ship));

		Direction facing = state.getValue(StandardWheelBlock.FACING);
		WheelVec forward = new WheelVec(facing.getStepX(), 0, facing.getStepZ());
		WheelVec anchorShip = new WheelVec(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);

		WheelBodyState pose = ind.lastState();
		WheelVec anchor, heading;
		double speedAlong = 0;
		if (pose != null) {
			anchor = pose.toWorld(anchorShip);
			heading = pose.rot().apply(forward);
			speedAlong = pose.pointVelocity(anchor).dot(heading);
		} else {
			Vec3 a = VsPhysics.pointToWorld(ship, new Vec3(anchorShip.x, anchorShip.y, anchorShip.z), false);
			Vec3 h = VsPhysics.directionToWorld(ship, new Vec3(forward.x, 0, forward.z), false);
			if (a == null || h == null) return;
			anchor = new WheelVec(a.x, a.y, a.z);
			heading = new WheelVec(h.x, h.y, h.z);
		}

		if (ind.claimInputTick(gameTime)) {
			WheelInput in = resolveInput(sl, id, gameTime);
			ind.setInput(in);
			if (in.active() || Math.abs(speedAlong) > 0.1) VsPhysics.wake(ship);
		}

		boolean idle = Math.abs(speedAlong) < 0.05 && !ind.input().active();
		if (be.ground == null || !idle || ++be.idleTicks >= IDLE_RESAMPLE_TICKS) {
			be.ground = WheelGround.sample(new WheelLevelProbe(level), anchor, heading, speedAlong,
					WheelTuning.STD_RADIUS, WheelTuning.STD_TRAVEL, System.nanoTime());
			be.idleTicks = 0;
		}
		ind.putWheel(new WheelSpec(pos.asLong(), anchorShip, forward, WheelTuning.STD_RADIUS, WheelTuning.STD_TRAVEL,
				true, be.ground, level.hasNeighborSignal(pos), System.nanoTime()));
	}

	/** 座椅上的玩家（不含炮手座）优先；多人同船取 UUID 最小者，结果稳定。 */
	static WheelInput resolveInput(ServerLevel level, long shipId, long gameTime) {
		ServerPlayer driver = null;
		for (ServerPlayer p : level.players()) {
			Entity seat = p.getVehicle();
			if (seat == null || GunnerSeatOps.isGunnerVehicle(seat)) continue;
			if (VsPhysics.shipId(VsPhysics.shipAt(level, seat.blockPosition())) != shipId) continue;
			if (driver == null || p.getUUID().compareTo(driver.getUUID()) < 0) driver = p;
		}
		if (driver != null) {
			// 服务端由 ServerboundPlayerInputPacket 写入：zza 前进为正，xxa 向左为正
			return new WheelInput(driver.zza, -driver.xxa, 0, false, "driver");
		}
		WheelInput program = WheelDriveInputs.program(shipId, gameTime);
		return program != null ? program : WheelInput.NEUTRAL;
	}

	private void unbind() {
		if (bound != null) bound.removeWheel(worldPosition.asLong());
		bound = null;
		boundShip = 0;
	}

	@Override
	public void setRemoved() {
		unbind();
		super.setRemoved();
	}

	@Override
	public void onChunkUnloaded() {
		unbind();
		super.onChunkUnloaded();
	}
}
