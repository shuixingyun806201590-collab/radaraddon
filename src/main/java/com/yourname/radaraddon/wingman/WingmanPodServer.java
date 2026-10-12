package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/**
 * 机上光电没有世界 ticker。用僚机姿态算 tip/look，写 aim、移光斑、按站台坐标登记照射。
 */
public final class WingmanPodServer {

	private WingmanPodServer() {}

	public static void tick(LoyalWingmanEntity wm) {
		if (wm == null || !(wm.level() instanceof ServerLevel sl) || wm.getContraption() == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		BlockPos station = !wm.stationBlock().equals(BlockPos.ZERO)
				? wm.stationBlock()
				: DroneStationIndex.stationOf(wm.getUUID());
		if (station == null) station = BlockPos.ZERO;
		long ownerId = WingmanContactRegistry.idOf(wm.getUUID());
		for (var e : wm.getContraption().presentBlockEntities.entrySet()) {
			if (!(e.getValue() instanceof LaserTargetingPodBlockEntity pod)) continue;
			if (pod.getLevel() != sl) pod.setLevel(sl);
			BlockState state = stateOf(wm, e.getKey(), pod);
			Vec3 look = lookDir(wm, pod, state);
			Vec3 mount = wm.toCameraGlobal(centerOf(e.getKey()), 1f);
			Vec3 shift = wm.applyRotation(pod.visualShiftWorld(null), 1f);
			mount = mount.add(shift);
			Vec3 worldFwd = wm.applyRotation(faceLocal(state), 1f);
			if (worldFwd.lengthSqr() > 1.0e-8) worldFwd = worldFwd.normalize();
			Vec3 tip = EoOptics.opticalTip(state, mount, look, null, worldFwd);
			Vec3 end = tip.add(look.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
			Vec3 aim = WorldShipRayClip.hitOrEnd(sl, tip, end, 0L);
			double range = tip.distanceTo(aim);
			pod.applyWingmanAim(aim, range);
			LaserIlluminationIndex.removePod(sl, pod.getBlockPos());
			BlockPos index = station.equals(BlockPos.ZERO) ? pod.bindIndexPos() : station;
			if (pod.isLasing()) {
				pod.tickLaserSpot(sl);
				pod.publishIlluminationAt(sl, index, wm.position(), ownerId, wm.stationIff);
			} else if (!index.equals(BlockPos.ZERO)) {
				LaserIlluminationIndex.removePod(sl, index);
			}
		}
	}

	private static BlockState stateOf(LoyalWingmanEntity wm, BlockPos local, BlockEntity be) {
		if (wm.getContraption().getBlocks() != null) {
			StructureBlockInfo info = wm.getContraption().getBlocks().get(local);
			if (info != null && info.state() != null) return info.state();
		}
		return be.getBlockState();
	}

	private static Vec3 centerOf(BlockPos local) {
		return new Vec3(local.getX() + 0.5, local.getY() + 0.5, local.getZ() + 0.5);
	}

	private static Vec3 faceLocal(BlockState state) {
		Direction face = Direction.NORTH;
		if (state != null && state.hasProperty(LaserTargetingPodBlock.FACING)) {
			face = state.getValue(LaserTargetingPodBlock.FACING);
		}
		return Vec3.atLowerCornerOf(face.getNormal());
	}

	private static Vec3 lookDir(LoyalWingmanEntity wm, LaserTargetingPodBlockEntity pod, BlockState state) {
		Vec3 worldLook = wm.applyRotation(faceLocal(state), 1f);
		if (worldLook.lengthSqr() < 1.0e-8) worldLook = wm.getLookHint();
		worldLook = worldLook.normalize();
		float baseYaw = (float) Math.toDegrees(Math.atan2(-worldLook.x, worldLook.z));
		float basePitch = (float) Math.toDegrees(Math.asin(Mth.clamp(-worldLook.y, -1, 1)));
		float yaw = baseYaw + pod.getYawOffset();
		float pitch = Mth.clamp(basePitch + pod.getPitchOffset(), -89.5f, 89.5f);
		float yr = yaw * ((float) Math.PI / 180f);
		float pr = pitch * ((float) Math.PI / 180f);
		float cosP = Mth.cos(pr);
		return new Vec3(-Mth.sin(yr) * cosP, -Mth.sin(pr), Mth.cos(yr) * cosP).normalize();
	}
}
