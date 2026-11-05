package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.kinetics.base.DirectionalShaftHalvesBlockEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.gearbox.GearboxBlockEntity;
import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * RIG-6: the shafts touching the crane base's faces, read the same way by the server (drive) and the client (the turning
 * half shafts). The back, left and right faces only read the speed of the shaft touching them - they are not part of its
 * Create network and take no stress (the base's one network is the bottom shaft). Rules in {@link CraneBaseFaceMath}.
 * Top-level class, common (no client classes).
 */
public final class CraneBaseFaces {

	private CraneBaseFaces() {
	}

	/** The face driving this source (CraneRigLayout ROOT / LUFF / SLIDE / HOIST) for a base with this front; null if none. */
	@Nullable
	public static Direction face(int source, Direction front) {
		int f = CraneBaseFaceMath.face(source, front.get3DDataValue());
		return f < 0 ? null : Direction.from3DDataValue(f);
	}

	/** GAN-2: the face of a gantry base travelling toward {@code travel} driving this source; null if none. */
	@Nullable
	public static Direction gantryFace(int source, Direction travel) {
		int f = CraneBaseFaceMath.gantryFace(source, travel.get3DDataValue());
		return f < 0 ? null : Direction.from3DDataValue(f);
	}

	/**
	 * The Create block entity whose shaft touches this face of the base (its block an IRotate with a shaft toward the
	 * base, as OrdinanceTelBlockEntity.kineticDrive); null when there is none or its chunk is not loaded.
	 */
	@Nullable
	public static KineticBlockEntity shaftAt(@Nullable Level level, BlockPos base, Direction face) {
		if (level == null) {
			return null;
		}
		BlockPos at = base.relative(face);
		if (!level.isLoaded(at)) {
			return null;
		}
		BlockState st = level.getBlockState(at);
		if (!(st.getBlock() instanceof IRotate r) || !r.hasShaftTowards(level, at, st, face.getOpposite())) {
			return null;
		}
		return level.getBlockEntity(at) instanceof KineticBlockEntity k ? k : null;
	}

	/**
	 * The axis speed of that shaft where it meets the base, as Create would hand it to a plain shaft there: the block
	 * entity's speed times Create's axis modifier toward the base (RotationPropagator.getAxisModifier, private there:
	 * a gearbox or a split shaft - gearshift, clutch, sequenced gearshift - turns its faces differently).
	 */
	public static float axisSpeed(KineticBlockEntity k, Direction face) {
		return k.getSpeed() * axisModifier(k, face.getOpposite());
	}

	static float axisModifier(KineticBlockEntity k, Direction toward) {
		if (!(k.hasSource() || k.isSource()) || !(k instanceof DirectionalShaftHalvesBlockEntity halves)) {
			return 1.0F;
		}
		Direction source = halves.getSourceFacing();
		if (k instanceof GearboxBlockEntity) {
			return source == null ? 1.0F : CraneBaseFaceMath.gearboxModifier(toward.get3DDataValue(), source.get3DDataValue());
		}
		if (k instanceof SplitShaftBlockEntity split) {
			return split.getRotationSpeedModifier(toward);
		}
		return 1.0F;
	}

	/** This face's speed (CraneBaseFaceMath.rpm): 0 without a shaft; an overstressed network reads 0 (Create getSpeed). */
	public static float rpm(@Nullable Level level, BlockPos base, Direction face) {
		KineticBlockEntity k = shaftAt(level, base, face);
		return k == null ? 0.0F : CraneBaseFaceMath.rpm(face.get3DDataValue(), axisSpeed(k, face));
	}
}
