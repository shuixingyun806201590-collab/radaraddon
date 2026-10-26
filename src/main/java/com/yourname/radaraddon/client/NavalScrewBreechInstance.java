package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.api.MaterialManager;
import com.jozufozu.flywheel.api.instance.DynamicInstance;
import com.jozufozu.flywheel.core.Materials;
import com.jozufozu.flywheel.core.materials.oriented.OrientedData;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.HalfShaftInstance;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.yourname.radaraddon.cannon.naval.NavalRecoilAnim;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;

/**
 * Flywheel 实例：舰炮螺锁用我们自己的 PartialModel。顶层类。
 */
public class NavalScrewBreechInstance extends HalfShaftInstance<ScrewBreechBlockEntity> implements DynamicInstance {

	private final ScrewBreechBlockEntity breech;
	private OrientedData screwLock;
	private Direction facing;

	public NavalScrewBreechInstance(MaterialManager materialManager, ScrewBreechBlockEntity blockEntity) {
		super(materialManager, blockEntity);
		this.breech = blockEntity;
	}

	@Override
	public void init() {
		super.init();
		this.facing = this.blockState.getValue(BlockStateProperties.FACING);
		this.screwLock = this.materialManager.defaultSolid()
				.material(Materials.ORIENTED)
				.getModel(RadarPartialModels.NAVAL_SCREW_LOCK, this.blockState, this.facing)
				.createInstance();
		this.transformModels();
	}

	private void transformModels() {
		if (this.screwLock == null || this.facing == null) {
			return;
		}
		// NG-D3：开闩先转（断隔螺纹解锁）再沿轴退出；关闩倒放。只动渲染，不改模型文件。
		float offset = this.breech.getRenderedBlockOffset(AnimationTickHolder.getPartialTicks());
		float nudge = (float) NavalRecoilAnim.breechWithdraw(offset);
		float angle = (float) NavalRecoilAnim.breechAngle(offset)
				* (this.facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0f : -1.0f);
		Vector3f axis = this.facing.step();
		Vector3f shift = new Vector3f(axis).mul(nudge);
		Quaternionf rot = Axis.of(axis).rotationDegrees(angle);
		this.screwLock.setPosition(this.getInstancePosition())
				.nudge(shift.x, shift.y, shift.z)
				.setRotation(rot);
	}

	@Override
	public void beginFrame() {
		this.transformModels();
	}

	@Override
	public void updateLight() {
		super.updateLight();
		if (this.screwLock != null) {
			this.relight(this.pos, this.screwLock);
		}
	}

	@Override
	public void remove() {
		super.remove();
		if (this.screwLock != null) {
			this.screwLock.delete();
		}
	}
}
