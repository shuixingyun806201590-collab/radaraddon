package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.foundation.utility.AngleHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * 被一级转台吃进去的二级 {@code ordinance_tel} 伺服。不是方块实体。
 */
public final class OrdinanceTelNestControl implements IControlContraption {

	private final BlockPos controllerPos;
	private final boolean yawAxis;
	private float target;
	private float angle;
	private float slew = OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS;
	private float min = -180.0F;
	private float max = 180.0F;
	private boolean driven;
	private ControlledContraptionEntity entity;

	public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt) {
		this.controllerPos = controllerPos == null ? BlockPos.ZERO : controllerPos.immutable();
		this.yawAxis = yawAxis;
		if (nbt != null) {
			if (nbt.contains("TelSlew")) {
				slew = Mth.clamp(nbt.getFloat("TelSlew"), OrdinanceTelBlockEntity.MIN_SLEW_DPS,
						OrdinanceTelBlockEntity.MAX_SLEW_DPS);
			}
			if (nbt.contains("TelMin") || nbt.contains("TelMax")) {
				min = nbt.contains("TelMin") ? nbt.getFloat("TelMin") : -180.0F;
				max = nbt.contains("TelMax") ? nbt.getFloat("TelMax") : 180.0F;
			}
			if (nbt.contains("Angle")) {
				angle = nbt.getFloat("Angle");
				target = angle;
			}
		}
	}

	public boolean yawAxis() {
		return yawAxis;
	}

	public float angle() {
		return angle;
	}

	public boolean driven() {
		return driven;
	}

	public float target() {
		return target;
	}

	public float slew() {
		return slew;
	}

	public float min() {
		return min;
	}

	public float max() {
		return max;
	}

	public void setSlew(float dps) {
		this.slew = Mth.clamp(dps, OrdinanceTelBlockEntity.MIN_SLEW_DPS, OrdinanceTelBlockEntity.MAX_SLEW_DPS);
	}

	public void setLimits(float minDeg, float maxDeg) {
		this.min = Mth.clamp(minDeg, -180.0F, 180.0F);
		this.max = Mth.clamp(maxDeg, -180.0F, 180.0F);
		if (this.max < this.min) {
			float t = this.min;
			this.min = this.max;
			this.max = t;
		}
		this.target = clamp(this.target);
		this.angle = clamp(this.angle);
	}

	public void setTarget(float deg) {
		this.target = clamp(deg);
		this.driven = true;
	}

	public void snapTo(float deg) {
		this.angle = clamp(deg);
		this.target = this.angle;
	}

	public void holdFrozen() {
		if (entity != null && entity.isAlive()) {
			entity.setAngle(angle);
		}
	}

	public void tickServo() {
		float dest = clamp(target);
		float diff;
		if ((max - min) < 359.0F) {
			diff = dest - angle;
		} else {
			diff = AngleHelper.getShortestAngleDiff(angle, dest);
		}
		float step = slew / 20.0F;
		angle += Mth.clamp(diff, -step, step);
		if ((max - min) < 359.0F) {
			angle = Mth.clamp(angle, min, max);
		} else {
			angle = Mth.wrapDegrees(angle);
		}
		if (entity != null && entity.isAlive()) {
			entity.setAngle(angle);
		}
	}

	private float clamp(float deg) {
		if ((max - min) < 359.0F) {
			return Mth.clamp(deg, min, max);
		}
		return Mth.wrapDegrees(deg);
	}

	@Override
	public boolean isAttachedTo(AbstractContraptionEntity contraption) {
		return entity == contraption;
	}

	@Override
	public void attach(ControlledContraptionEntity contraption) {
		this.entity = contraption;
	}

	@Override
	public void onStall() {
	}

	@Override
	public boolean isValid() {
		return entity != null && entity.isAlive();
	}

	@Override
	public BlockPos getBlockPosition() {
		return controllerPos;
	}
}
