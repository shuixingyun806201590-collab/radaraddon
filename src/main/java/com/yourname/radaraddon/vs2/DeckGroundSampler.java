package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelGround;
import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import javax.annotation.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * EM-1 主线程：轮子脚下是不是另一艘船的甲板。是 → 在甲板船的<b>船坞坐标</b>里采地形条带（甲板本地 y = 甲板"上"），
 * 条带随甲板一起转弯、摇摆，20 Hz 采样在 60 Hz 物理里一直有效；顺手给甲板船挂上 {@link VsDeckInducer}。顶层类。
 */
public final class DeckGroundSampler {
	private DeckGroundSampler() {}

	/**
	 * @param ownShipId 本船（飞机）id，射线跳过自己
	 * @param anchor    轮子挂点（世界）
	 * @param heading   轮子朝向（世界）
	 * @param down      本船"下"（世界）
	 * @param ownVel    挂点处本船速度（世界）
	 * @param reach     行程 + 支柱加长（m）
	 * @return 脚下是别的船的甲板时返回条带；世界地面 / 什么都没有返回 null
	 */
	@Nullable
	public static DeckSample sample(Level level, long ownShipId, WheelVec anchor, WheelVec heading, WheelVec down,
			WheelVec ownVel, double radius, double reach, long nanos) {
		if (level == null || anchor == null || !anchor.finite()) return null;
		WheelVec d = down == null ? new WheelVec(0, -1, 0) : down.normalize(new WheelVec(0, -1, 0));
		WheelVec from = anchor.addScaled(d, -0.3), to = anchor.addScaled(d, reach + radius + 1.5);
		WorldShipRayHit hit = WorldShipRayClip.clip(level, new Vec3(from.x, from.y, from.z), new Vec3(to.x, to.y, to.z), ownShipId);
		if (hit == null || hit.kind() != WorldShipRayKind.SHIP || hit.shipId() <= 0 || hit.shipId() == ownShipId) return null;
		Object deck = VsPhysics.loadedShipById(level, hit.shipId());
		if (deck == null) return null;
		Vec3 aw = new Vec3(anchor.x, anchor.y, anchor.z);
		Vec3 al = VsPhysics.pointToLocal(deck, aw, false);
		Vec3 hl = VsPhysics.directionToLocal(deck, new Vec3(heading.x, heading.y, heading.z), false);
		Vec3 dv = VsPhysics.pointVelocity(deck, aw);
		if (al == null || hl == null) return null;
		double along = ownVel == null || dv == null ? 0.0
				: (ownVel.x - dv.x) * heading.x + (ownVel.y - dv.y) * heading.y + (ownVel.z - dv.z) * heading.z;
		WheelGround g = WheelGround.sample(new WheelLevelProbe(level), new WheelVec(al.x, al.y, al.z),
				new WheelVec(hl.x, hl.y, hl.z), along, radius, reach, nanos);
		VsDeckInducer.getOrCreate(deck);
		return new DeckSample(hit.shipId(), g);
	}
}
