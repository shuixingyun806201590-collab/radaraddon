package com.yourname.radaraddon.wingman;

import com.jozufozu.flywheel.util.box.GridAlignedBB;
import com.jozufozu.flywheel.util.box.ImmutableBox;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.NonStationaryLighter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/**
 * 僚机用世界光照体积。基类 Contraption.makeLighter 是 EmptyLighter（1×1×1），
 * 虚拟世界天空光灌不进顶面，机翼上表面会发黑。
 * <p>
 * 体积必须跟 {@code entity.blockPosition()} 走，且小于 Create
 * {@code maxContraptionLightVolume}（默认 16384）。以前用世界坐标大球 r=18
 * （约 40³）超上限后 {@code tickLightListener} 直接 return，光盒钉在起飞点，
 * 飞出去机体全黑；光电吊舱走 BER 的 packed light，所以还亮。
 * 顶层类，禁止内部 record。
 */
public final class WingmanContraptionLighter extends NonStationaryLighter<LoyalWingmanContraption> {

	/** grow(2) 之后须低于 16384：20×16×20 → 24×20×24 = 11520。 */
	private static final double MAX_LOCAL_VOLUME = 8000.0;
	private static final double MAX_SIDE = 20.0;

	private static Field lightDataField;
	private static Method markDirtyMethod;
	private static boolean reflectTried;

	public WingmanContraptionLighter(LoyalWingmanContraption contraption) {
		super(contraption);
		fillOutdoorIfUnloaded();
	}

	@Override
	public GridAlignedBB getContraptionBounds() {
		AABB local = this.contraption.bounds;
		AbstractContraptionEntity entity = this.contraption.entity;
		if (local == null || entity == null) {
			return super.getContraptionBounds();
		}
		AABB padded = clampLocal(local.inflate(3.0));
		GridAlignedBB bb = GridAlignedBB.from(padded);
		bb.translate((Vec3i) entity.blockPosition());
		return bb;
	}

	@Override
	public boolean tickLightListener() {
		GridAlignedBB next = this.getContraptionBounds();
		if (next == null) return false;
		if (this.bounds.sameAs((ImmutableBox) next, 2)) {
			return false;
		}
		this.bounds.assign((ImmutableBox) next);
		growBoundsForEdgeData(this.bounds);
		this.lightVolume.move((ImmutableBox) this.bounds);
		fillOutdoorIfUnloaded();
		return true;
	}

	private static AABB clampLocal(AABB box) {
		if (box == null) {
			return new AABB(-10, -8, -10, 10, 8, 10);
		}
		double vol = box.getXsize() * box.getYsize() * box.getZsize();
		if (vol <= MAX_LOCAL_VOLUME
				&& box.getXsize() <= MAX_SIDE
				&& box.getYsize() <= MAX_SIDE
				&& box.getZsize() <= MAX_SIDE) {
			return box;
		}
		double cx = (box.minX + box.maxX) * 0.5;
		double cy = (box.minY + box.maxY) * 0.5;
		double cz = (box.minZ + box.maxZ) * 0.5;
		return new AABB(cx - 10.0, cy - 8.0, cz - 10.0, cx + 10.0, cy + 8.0, cz + 10.0);
	}

	/**
	 * 人在船上、机体飞出客户端已加载块时，世界光采样是 0；光电吊舱走实体 packed light 15 所以还亮。
	 * 未加载才灌天空光 15，机库里仍跟世界光。
	 */
	private void fillOutdoorIfUnloaded() {
		AbstractContraptionEntity entity = this.contraption.entity;
		if (entity == null) return;
		Level level = entity.level();
		if (level == null) return;
		BlockPos p = entity.blockPosition();
		if (level.isLoaded(p)) return;
		fillOutdoorSky();
	}

	private void fillOutdoorSky() {
		try {
			ensureReflect();
			if (lightDataField == null || markDirtyMethod == null) return;
			ByteBuffer data = (ByteBuffer) lightDataField.get(this.lightVolume);
			if (data == null) return;
			int cap = data.capacity();
			for (int i = 0; i + 1 < cap; i += 2) {
				data.put(i, (byte) 0);
				data.put(i + 1, (byte) 0xF0);
			}
			markDirtyMethod.invoke(this.lightVolume);
		} catch (Throwable ignored) {
		}
	}

	private static void ensureReflect() {
		if (reflectTried) return;
		reflectTried = true;
		try {
			Class<?> c = com.jozufozu.flywheel.light.LightVolume.class;
			Field f = c.getDeclaredField("lightData");
			f.setAccessible(true);
			lightDataField = f;
			Method m = com.jozufozu.flywheel.light.GPULightVolume.class.getDeclaredMethod("markDirty");
			m.setAccessible(true);
			markDirtyMethod = m;
		} catch (Throwable ignored) {
		}
	}
}
