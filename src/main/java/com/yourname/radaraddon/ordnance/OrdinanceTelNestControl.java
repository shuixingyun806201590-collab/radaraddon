package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.foundation.utility.AngleHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * 被一级转台吃进去的二级 {@code ordinance_tel} 伺服。不是方块实体。
 */
public final class OrdinanceTelNestControl implements IControlContraption {

	static final String NBT_DRIVEN = "TelNestDriven";
	/** Crane cargo level: held at a fixed angle that cancels the crane's yaw at pickup; never aimed, never driven. */
	static final String NBT_CARGO = "TelCargo";

	/** Crane linear level: default travel 0..LINEAR_MAX blocks at LINEAR_SLEW blocks/s ("angle" is the offset). */
	public static final float LINEAR_MAX = 24.0F, LINEAR_SLEW = 2.0F;

	private final BlockPos controllerPos;
	private final boolean yawAxis;
	@Nullable
	private final Direction travel;
	private final boolean cargo;
	private float target;
	private float angle;
	private float slew = OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS;
	private float min = -180.0F;
	private float max = 180.0F;
	private boolean driven;
	private ControlledContraptionEntity entity;

	public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt) {
		this(controllerPos, yawAxis, nbt, null);
	}

	/** {@code travel} non-null: a crane linear level (offset along travel, in blocks, instead of an angle). */
	public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt, @Nullable Direction travel) {
		this.controllerPos = controllerPos == null ? BlockPos.ZERO : controllerPos.immutable();
		this.travel = travel;
		this.cargo = travel == null && nbt != null && nbt.getBoolean(NBT_CARGO);
		this.yawAxis = travel == null && !cargo && yawAxis;
		if (travel != null) {
			min = 0.0F;
			max = LINEAR_MAX;
			slew = LINEAR_SLEW;
		}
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
			if (nbt.contains(NBT_DRIVEN)) {
				target = clamp(nbt.getFloat("TelTarget"));
				driven = nbt.getBoolean(NBT_DRIVEN);
			}
		}
	}

	/** Saved with the child entity (writeSeatNbt), so a reload keeps this child's own target / slew / limits. */
	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putFloat("TelTarget", target);
		t.putFloat("TelSlew", slew);
		t.putFloat("TelMin", min);
		t.putFloat("TelMax", max);
		t.putBoolean(NBT_DRIVEN, driven);
		if (cargo) {
			t.putBoolean(NBT_CARGO, true);
		}
		return t;
	}

	/** Controller of a cargo level held at {@code angle} (limits pinned there, so it survives reloads unchanged). */
	public static OrdinanceTelNestControl cargo(BlockPos controllerPos, float angle) {
		CompoundTag t = new CompoundTag();
		float a = Mth.wrapDegrees(angle);
		t.putBoolean(NBT_CARGO, true);
		t.putFloat("TelMin", a);
		t.putFloat("TelMax", a);
		t.putFloat("Angle", a);
		return new OrdinanceTelNestControl(controllerPos, false, t, null);
	}

	public boolean cargo() {
		return cargo;
	}

	public void load(CompoundTag t) {
		if (t == null) {
			return;
		}
		setSlew(t.getFloat("TelSlew"));
		setLimits(t.getFloat("TelMin"), t.getFloat("TelMax"));
		target = clamp(t.getFloat("TelTarget"));
		driven = t.getBoolean(NBT_DRIVEN);
	}

	/** Server servo state as the client sees it: target, angle, slew, min, max (OrdinanceTelBlockEntity nest sync). */
	public void applySync(float[] s, float resnap) {
		setSlew(s[2]);
		setLimits(s[3], s[4]);
		target = clamp(s[0]);
		if (Math.abs(Mth.wrapDegrees(angle - s[1])) > resnap) {
			angle = clamp(s[1]);
		}
	}

	/** Follow the entity's angle without dropping the target (restored children keep slewing to it). */
	public void adoptAngle(float deg) {
		this.angle = clamp(deg);
	}

	public boolean yawAxis() {
		return yawAxis;
	}

	@Nullable
	public Direction travel() {
		return travel;
	}

	public boolean linear() {
		return travel != null;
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
