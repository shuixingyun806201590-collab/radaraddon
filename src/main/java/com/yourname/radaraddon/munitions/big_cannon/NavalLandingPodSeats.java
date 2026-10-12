package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import rbasamoyai.createbigcannons.utils.CBCUtils;

/**
 * 登陆仓座椅：模型像素 → 世界坐标，和 CBC / 方块 blockstate 同一套朝向。顶层类。
 */
public final class NavalLandingPodSeats {

	public static final float SIT_EYE = 0.78f;
	public static final double HIP = 0.50;

	private static final double[] SEAT_MX = {2.45, 13.55, 2.45, 13.55};
	private static final double[] SEAT_MY = {5.35, 5.35, 5.35, 5.35};
	private static final double[] SEAT_MZ = {2.45, 2.45, 13.55, 13.55};

	private NavalLandingPodSeats() {
	}

	private static final double[] CRADLE_X = {0.38, 0.62, 0.38, 0.62};
	private static final double[] CRADLE_Z = {0.38, 0.38, 0.62, 0.62};
	private static final double CRADLE_Y = 0.34;

	public static Vec3 worldCushion(NavalLandingPodProjectile pod, int seat) {
		int i = Math.floorMod(seat, SEAT_MX.length);
		if (pod.isCradled()) {
			return cradledInner(pod, i);
		}
		return modelToWorld(pod, SEAT_MX[i], SEAT_MY[i], SEAT_MZ[i]);
	}

	/**
	 * 方块态座位必须缩在 1 格内，0.6 宽的玩家 AABB 才不会伸进邻格炮管被挤下车。
	 * 跟实体当前位置，不能钉进膛前的 {@code blockAnchor}，否则装载器一推人就留在托盘上。
	 */
	private static Vec3 cradledInner(NavalLandingPodProjectile pod, int seat) {
		Vec3 p = pod.position();
		return new Vec3(p.x - 0.5 + CRADLE_X[seat], p.y - 0.5 + CRADLE_Y, p.z - 0.5 + CRADLE_Z[seat]);
	}

	public static Vec3 modelToWorld(NavalLandingPodProjectile pod, double mx, double my, double mz) {
		double x = mx / 16.0;
		double y = my / 16.0;
		double z = mz / 16.0;
		if (pod.isCradled()) {
			return cradled(pod, x, y, z);
		}
		return flying(pod, x, y, z);
	}

	private static Vec3 cradled(NavalLandingPodProjectile pod, double x, double y, double z) {
		BlockPos pos = pod.blockPosition();
		Direction facing = Direction.UP;
		if (pod.level() != null) {
			BlockState state = pod.level().getBlockState(pos);
			if (state != null && state.getBlock() instanceof NavalLandingPodBlock
					&& state.hasProperty(BlockStateProperties.FACING)) {
				facing = state.getValue(BlockStateProperties.FACING);
			}
		}
		Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1.0f);
		facingMatrix(facing).transform(v);
		return new Vec3(pos.getX() + v.x, pos.getY() + v.y, pos.getZ() + v.z);
	}

	private static Vec3 flying(NavalLandingPodProjectile pod, double x, double y, double z) {
		double bx = x;
		double by = z;
		double bz = -y;
		Vector4f v = new Vector4f((float) (bx - 0.5), (float) (by - 0.5), (float) (bz - 0.5), 1.0f);
		cbcFacing(pod.poseDir()).transform(v);
		Vec3 p = pod.position();
		return new Vec3(p.x + v.x, p.y + v.y, p.z + v.z);
	}

	public static Matrix4f facingMatrix(Direction facing) {
		Matrix4f m = new Matrix4f().identity();
		if (facing == null) {
			return m;
		}
		switch (facing) {
			case DOWN -> m.rotateX((float) Math.toRadians(180.0));
			case NORTH -> m.rotateX((float) Math.toRadians(90.0));
			case SOUTH -> {
				m.rotateX((float) Math.toRadians(90.0));
				m.rotateY((float) Math.toRadians(180.0));
			}
			case WEST -> {
				m.rotateX((float) Math.toRadians(90.0));
				m.rotateY((float) Math.toRadians(270.0));
			}
			case EAST -> {
				m.rotateX((float) Math.toRadians(90.0));
				m.rotateY((float) Math.toRadians(90.0));
			}
			default -> {
			}
		}
		return m;
	}

	public static Matrix4f cbcFacing(Vec3 vel) {
		Vec3 n = vel == null || vel.lengthSqr() < 1.0e-8 ? new Vec3(0.0, -1.0, 0.0) : vel.normalize();
		if (n.horizontalDistanceSqr() > 1.0e-4 && Math.abs(n.y) > 0.01) {
			Vec3 horizontal = new Vec3(n.x, 0.0, n.z).normalize();
			Matrix4f a = CBCUtils.mat4x4fFacing(n.scale(-1.0), horizontal);
			a.mul(CBCUtils.mat4x4fFacing(horizontal));
			return a;
		}
		return CBCUtils.mat4x4fFacing(n);
	}
}
